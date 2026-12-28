package com.shiguang;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 商品与收藏接口（对应旧 Node 路由 /api/products、/api/favorites）。
 * 响应字段、状态码、中文错误信息、校验规则、事务边界与文件清理均遵循
 * docs/java-backend-contract.md，并尽量与旧 Node 实现保持一致。
 */
public final class ProductRoutes {
    private ProductRoutes() {}

    private static final int MAX_PRICE = 1_000_000;
    private static final int MAX_KEYWORD_LEN = 50;
    private static final int MAX_IMAGES = 6;
    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] RANDOM_ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyz".toCharArray();

    /** 商品卡片 SELECT：字段与旧版一致（含卖家信息、分类名、封面、收藏数）。 */
    private static final String CARD_SELECT =
            "SELECT p.id, p.user_id, p.category_id, p.title, p.description, p.price, p.original_price," +
                    " p.cond, p.location, p.theme_color, p.status, p.views, p.created_at," +
                    " u.nickname AS seller_nickname, u.avatar AS seller_avatar, u.campus AS seller_campus," +
                    " c.name AS category_name," +
                    " (SELECT url FROM product_images pi WHERE pi.product_id = p.id ORDER BY pi.sort, pi.id LIMIT 1) AS cover," +
                    " (SELECT COUNT(*) FROM favorites f WHERE f.product_id = p.id) AS favorite_count" +
                    " FROM products p" +
                    " JOIN users u ON u.id = p.user_id" +
                    " JOIN categories c ON c.id = p.category_id";

    private static final Map<String, String> SORTS = Map.of(
            "new", "p.created_at DESC, p.id DESC",
            "hot", "p.views DESC, p.id DESC",
            "price_asc", "p.price ASC, p.id DESC",
            "price_desc", "p.price DESC, p.id DESC");

    public static void register(Router router) {
        router.get("/api/products", ProductRoutes::listProducts);
        router.post("/api/products", ProductRoutes::publishProduct);
        router.get("/api/products/{id}", ProductRoutes::getProduct);
        router.patch("/api/products/{id}/status", ProductRoutes::updateStatus);
        router.delete("/api/products/{id}", ProductRoutes::deleteProduct);
        router.post("/api/products/{id}/favorite", ProductRoutes::toggleFavorite);
        router.get("/api/products/{id}/messages", ProductRoutes::listMessages);
        router.post("/api/products/{id}/messages", ProductRoutes::postMessage);
        router.get("/api/products/{id}/similar", ProductRoutes::similar);
        router.get("/api/favorites", ProductRoutes::favorites);
    }

    /* ================= 商品列表 ================= */

    private static void listProducts(Req req, Res res) {
        String statusKey = req.query("status", "on_sale");
        List<String> statusList = List.of("all", "on_sale", "reserved", "sold");
        if (!statusList.contains(statusKey)) throw ApiException.badRequest("状态筛选不合法");

        Long categoryId = null;
        String category = req.query("category", "").trim();
        if (!category.isEmpty()) {
            try {
                long cid = Long.parseLong(category);
                if (cid <= 0) throw ApiException.badRequest("分类参数不合法");
                categoryId = cid;
            } catch (NumberFormatException e) {
                throw ApiException.badRequest("分类参数不合法");
            }
        }

        int pageN = parseInt(req.query("page", "1"), 1);
        int sizeN = parseInt(req.query("pageSize", "12"), 12);
        pageN = Math.max(1, pageN);
        sizeN = Math.min(50, Math.max(1, sizeN));

        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        if (!"all".equals(statusKey)) {
            where.add("p.status = ?");
            params.add(statusKey);
        }

        String seller = req.query("seller", "");
        if ("me".equals(seller)) {
            Auth.User me = req.user();
            if (me == null) throw ApiException.unauthorized("请先登录");
            where.add("p.user_id = ?");
            params.add(me.id);
        } else if (!seller.isEmpty()) {
            where.add("u.username = ?");
            params.add(seller);
        }

        if (categoryId != null) {
            where.add("p.category_id = ?");
            params.add(categoryId);
        }

        String keyword = req.query("keyword", "").trim();
        if (keyword.length() > MAX_KEYWORD_LEN) keyword = keyword.substring(0, MAX_KEYWORD_LEN);
        if (!keyword.isEmpty()) {
            where.add("(p.title LIKE ? ESCAPE '\\' OR p.description LIKE ? ESCAPE '\\')");
            String escaped = "%" + escapeLike(keyword) + "%";
            params.add(escaped);
            params.add(escaped);
        }

        String whereSql = where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where);
        String orderSql = SORTS.getOrDefault(req.query("sort", "new"), SORTS.get("new"));

        long total = Db.count("SELECT COUNT(*) AS c FROM products p JOIN users u ON u.id = p.user_id" + whereSql, params.toArray());
        List<Map<String, Object>> list = Db.query(
                CARD_SELECT + whereSql + " ORDER BY " + orderSql + " LIMIT ? OFFSET ?",
                append(params, sizeN, (pageN - 1L) * sizeN).toArray());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("list", list);
        out.put("total", total);
        out.put("page", pageN);
        out.put("pageSize", sizeN);
        out.put("totalPages", sizeN == 0 ? 0 : (int) Math.ceil((double) total / sizeN));
        res.ok(out);
    }

    /* ================= 商品详情 ================= */

    private static void getProduct(Req req, Res res) {
        long id = Req.toId(req.param("id"), "商品 ID");
        Map<String, Object> p = Db.one(CARD_SELECT + " WHERE p.id = ?", id);
        if (p == null) throw ApiException.notFound("商品不存在或已下架");

        List<Map<String, Object>> imageRows = Db.query(
                "SELECT url FROM product_images WHERE product_id = ? ORDER BY sort, id", id);
        List<String> images = new ArrayList<>();
        for (Map<String, Object> row : imageRows) images.add(String.valueOf(row.get("url")));

        Map<String, Object> seller = Db.one(
                "SELECT id, username, nickname, avatar, campus, bio, created_at FROM users WHERE id = ?",
                p.get("user_id"));

        Map<String, Object> sellerStats = Db.one(
                "SELECT COALESCE(SUM(CASE WHEN status = 'on_sale' THEN 1 ELSE 0 END), 0) AS onSale," +
                        " COALESCE(SUM(CASE WHEN status = 'sold' THEN 1 ELSE 0 END), 0) AS sold" +
                        " FROM products WHERE user_id = ?", p.get("user_id"));

        Db.update("UPDATE products SET views = views + 1 WHERE id = ?", id);

        Auth.User me = req.user();
        if (me != null) {
            Db.update("INSERT INTO browse_logs (user_id, product_id) VALUES (?, ?)", me.id, id);
        }

        boolean favorited = false;
        if (me != null) {
            Map<String, Object> f = Db.one("SELECT 1 AS x FROM favorites WHERE user_id = ? AND product_id = ?", me.id, id);
            favorited = f != null;
        }

        Object views = p.get("views");
        p.put("views", views instanceof Number n ? n.longValue() + 1 : 1L);
        p.put("images", images);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("product", p);
        out.put("seller", seller);
        out.put("sellerStats", sellerStats);
        out.put("isFavorited", favorited);
        res.ok(out);
    }

    /* ================= 发布商品（multipart） ================= */

    private static void publishProduct(Req req, Res res) throws Exception {
        Auth.User me = req.requireUser();
        Multipart.Form form = Multipart.parse(req);

        String title = form.field("title").trim();
        String description = form.field("description").trim();
        String condition = formField(form, "condition", "九成新").trim();
        String location = formField(form, "location", "").trim();
        String categoryRaw = formField(form, "category_id", "").trim();

        if (title.length() < 2 || title.length() > 40) {
            throw ApiException.badRequest("标题需为 2-40 个字");
        }
        if (description.length() > 800) {
            throw ApiException.badRequest("描述不能超过 800 个字");
        }

        double priceN;
        try {
            priceN = Double.parseDouble(formField(form, "price", "").trim());
        } catch (NumberFormatException e) {
            throw ApiException.badRequest("请输入正确的价格（0 - 1000000）");
        }
        if (!Double.isFinite(priceN) || priceN <= 0 || priceN > MAX_PRICE) {
            throw ApiException.badRequest("请输入正确的价格（0 - 1000000）");
        }

        double origN;
        try {
            origN = Double.parseDouble(formField(form, "original_price", "0").trim());
        } catch (NumberFormatException e) {
            origN = 0;
        }
        double original = (Double.isFinite(origN) && origN >= 0 && origN <= MAX_PRICE) ? origN : 0;

        long categoryId;
        try {
            categoryId = Long.parseLong(categoryRaw);
            if (categoryId <= 0) throw ApiException.badRequest("请选择分类");
        } catch (NumberFormatException e) {
            throw ApiException.badRequest("请选择分类");
        }
        Map<String, Object> cat = Db.one("SELECT id FROM categories WHERE id = ?", categoryId);
        if (cat == null) throw ApiException.badRequest("请选择分类");

        if (condition.isEmpty()) throw ApiException.badRequest("请选择成色");
        String loc = location.length() > 20 ? location.substring(0, 20) : location;
        String cond = condition.length() > 10 ? condition.substring(0, 10) : condition;

        List<Multipart.FilePart> files = form.files;
        List<Multipart.FilePart> validImages = new ArrayList<>();
        for (Multipart.FilePart f : files) {
            String ct = f.contentType == null ? "" : f.contentType.toLowerCase(Locale.ROOT);
            if (!ct.startsWith("image/")) continue;
            if (f.data == null || f.data.length == 0) continue;
            if (f.data.length > MAX_FILE_SIZE) throw ApiException.badRequest("单张图片不能超过 5MB");
            validImages.add(f);
        }
        if (validImages.size() > MAX_IMAGES) throw ApiException.badRequest("最多上传 6 张图片");
        if (validImages.isEmpty()) throw ApiException.badRequest("至少上传一张商品图片");

        // 先把文件写入上传目录；入库失败时统一回滚清理。
        List<Path> written = new ArrayList<>();
        List<String> urls = new ArrayList<>();
        try {
            Files.createDirectories(Config.UPLOAD_DIR);
            for (Multipart.FilePart f : validImages) {
                String name = uniqueFileName(f.filename);
                Path target = Config.UPLOAD_DIR.resolve(name);
                Files.write(target, f.data);
                written.add(target);
                urls.add("/uploads/" + name);
            }

            long newId = Db.tx(c -> {
                long pid = Db.insert(
                        "INSERT INTO products (user_id, category_id, title, description, price, original_price, cond, location)" +
                                " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        me.id, categoryId, title, description, priceN, original, cond, loc);
                int sort = 0;
                for (String url : urls) {
                    Db.update("INSERT INTO product_images (product_id, url, sort) VALUES (?, ?, ?)", pid, url, sort++);
                }
                return pid;
            });

            // 提取主色调失败留空，不影响发布。
            String themeColor = detectThemeColor(urls.get(0));
            if (!themeColor.isEmpty()) {
                Db.update("UPDATE products SET theme_color = ? WHERE id = ?", themeColor, newId);
            }

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", newId);
            out.put("theme_color", themeColor);
            res.json(201, out);
        } catch (Exception e) {
            cleanupFiles(written);
            throw e;
        }
    }

    /* ================= 修改商品状态 ================= */

    private static void updateStatus(Req req, Res res) {
        long id = Req.toId(req.param("id"), "商品 ID");
        JsonObject body = req.json();
        String status = Json.str(body, "status", "");
        if (!List.of("on_sale", "sold").contains(status)) {
            throw ApiException.badRequest("状态不合法");
        }
        Map<String, Object> p = Db.one("SELECT * FROM products WHERE id = ?", id);
        if (p == null) throw ApiException.notFound("商品不存在");
        if (!Long.valueOf(meId(req)).equals(((Number) p.get("user_id")).longValue())) {
            throw ApiException.forbidden("只能操作自己发布的商品");
        }
        if ("reserved".equals(String.valueOf(p.get("status")))) {
            throw ApiException.conflict("商品已被预订，无法修改状态");
        }
        Db.update("UPDATE products SET status = ? WHERE id = ?", status, id);
        res.ok(Map.of("id", id, "status", status));
    }

    /* ================= 删除商品 ================= */

    private static void deleteProduct(Req req, Res res) {
        long id = Req.toId(req.param("id"), "商品 ID");
        Map<String, Object> p = Db.one("SELECT * FROM products WHERE id = ?", id);
        if (p == null) throw ApiException.notFound("商品不存在");
        if (!Long.valueOf(meId(req)).equals(((Number) p.get("user_id")).longValue())) {
            throw ApiException.forbidden("只能删除自己发布的商品");
        }

        long orderCount = Db.count("SELECT COUNT(*) AS c FROM orders WHERE product_id = ?", id);
        if (orderCount > 0) {
            throw ApiException.conflict("该商品已有订单记录，为保留双方交易记录不能删除");
        }

        List<Map<String, Object>> imageRows = Db.query("SELECT url FROM product_images WHERE product_id = ?", id);
        List<String> images = new ArrayList<>();
        for (Map<String, Object> row : imageRows) images.add(String.valueOf(row.get("url")));

        Db.txRun(c -> {
            Db.update("DELETE FROM product_images WHERE product_id = ?", id);
            Db.update("DELETE FROM messages WHERE product_id = ?", id);
            Db.update("DELETE FROM favorites WHERE product_id = ?", id);
            Db.update("DELETE FROM browse_logs WHERE product_id = ?", id);
            Db.update("DELETE FROM products WHERE id = ?", id);
        });

        // 事务提交后再清理本地用户上传文件；seed 种子图与其它商品文件受保护。
        for (Path file : urlsToLocalPaths(images)) {
            try { Files.deleteIfExists(file); } catch (Exception ignored) { }
        }

        res.ok(Map.of("ok", true));
    }

    /* ================= 收藏切换 ================= */

    private static void toggleFavorite(Req req, Res res) {
        Auth.User me = req.requireUser();
        long id = Req.toId(req.param("id"), "商品 ID");
        Map<String, Object> p = Db.one("SELECT id FROM products WHERE id = ?", id);
        if (p == null) throw ApiException.notFound("商品不存在");

        Map<String, Object> exists = Db.one("SELECT 1 AS x FROM favorites WHERE user_id = ? AND product_id = ?", me.id, id);
        if (exists != null) {
            Db.update("DELETE FROM favorites WHERE user_id = ? AND product_id = ?", me.id, id);
            res.ok(Map.of("favorited", false));
        } else {
            Db.update("INSERT INTO favorites (user_id, product_id) VALUES (?, ?)", me.id, id);
            res.ok(Map.of("favorited", true));
        }
    }

    /* ================= 我的收藏 ================= */

    private static void favorites(Req req, Res res) {
        Auth.User me = req.requireUser();
        List<Map<String, Object>> list = Db.query(
                "SELECT p.id, p.title, p.price, p.original_price, p.cond, p.location, p.status, p.views, p.created_at," +
                        " p.theme_color, u.nickname AS seller_nickname, c.name AS category_name," +
                        " (SELECT url FROM product_images pi WHERE pi.product_id = p.id ORDER BY pi.sort, pi.id LIMIT 1) AS cover," +
                        " (SELECT COUNT(*) FROM favorites f2 WHERE f2.product_id = p.id) AS favorite_count," +
                        " f.created_at AS favorited_at" +
                        " FROM favorites f" +
                        " JOIN products p ON p.id = f.product_id" +
                        " JOIN users u ON u.id = p.user_id" +
                        " JOIN categories c ON c.id = p.category_id" +
                        " WHERE f.user_id = ?" +
                        " ORDER BY f.created_at DESC, p.id DESC", me.id);
        res.ok(Map.of("list", list, "total", list.size()));
    }

    /* ================= 留言 ================= */

    private static void listMessages(Req req, Res res) {
        long id = Req.toId(req.param("id"), "商品 ID");
        List<Map<String, Object>> list = Db.query(
                "SELECT m.id, m.content, m.created_at, u.nickname, u.avatar, u.id AS user_id" +
                        " FROM messages m JOIN users u ON u.id = m.user_id" +
                        " WHERE m.product_id = ? ORDER BY m.id ASC", id);
        res.ok(Map.of("list", list));
    }

    private static void postMessage(Req req, Res res) {
        Auth.User me = req.requireUser();
        long id = Req.toId(req.param("id"), "商品 ID");
        String content = Json.str(req.json(), "content", "").trim();
        if (content.isEmpty() || content.length() > 300) {
            throw ApiException.badRequest("留言需为 1-300 个字");
        }
        Map<String, Object> p = Db.one("SELECT id FROM products WHERE id = ?", id);
        if (p == null) throw ApiException.notFound("商品不存在");

        long msgId = Db.insert("INSERT INTO messages (product_id, user_id, content) VALUES (?, ?, ?)", id, me.id, content);
        Map<String, Object> msg = Db.one(
                "SELECT m.id, m.content, m.created_at, u.nickname, u.avatar, u.id AS user_id" +
                        " FROM messages m JOIN users u ON u.id = m.user_id WHERE m.id = ?", msgId);
        res.json(201, Map.of("message", msg));
    }

    /* ================= 相似推荐 ================= */

    private static void similar(Req req, Res res) {
        long id = Req.toId(req.param("id"), "商品 ID");
        Map<String, Object> p = Db.one("SELECT * FROM products WHERE id = ?", id);
        if (p == null) throw ApiException.notFound("商品不存在");

        List<Map<String, Object>> pythonList = fetchPythonRecommend(id, req.user());
        if (pythonList != null) {
            res.ok(Map.of("source", "python-recommend", "list", pythonList));
            return;
        }

        // Python 服务不可用 → SQL 兜底：同类目在售商品，按热度排序。
        List<Map<String, Object>> list = Db.query(
                CARD_SELECT + " WHERE p.status = 'on_sale' AND p.id <> ? AND p.category_id = ?" +
                        " ORDER BY p.views DESC LIMIT 6", id, p.get("category_id"));
        res.ok(Map.of("source", "sql-fallback", "list", list));
    }

    /* ================= 内部工具 ================= */

    private static long meId(Req req) {
        Auth.User me = req.requireUser();
        return me.id;
    }

    private static String formField(Multipart.Form form, String name, String def) {
        String v = form.field(name);
        return form.fields.containsKey(name) ? v : def;
    }

    private static int parseInt(String v, int def) {
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** LIKE 通配符转义：\ % _ 一律转义，配合 ESCAPE '\' 使用。 */
    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static List<Object> append(List<Object> params, Object... extra) {
        List<Object> out = new ArrayList<>(params);
        for (Object o : extra) out.add(o);
        return out;
    }

    private static String uniqueFileName(String filename) {
        String base = filename == null ? "" : Paths.get(filename).getFileName().toString();
        String ext = extOf(base);
        StringBuilder rand = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            rand.append(RANDOM_ALPHABET[RANDOM.nextInt(RANDOM_ALPHABET.length)]);
        }
        return System.currentTimeMillis() + "-" + rand + ext;
    }

    private static String extOf(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot <= 0) return ".jpg";
        String ext = filename.substring(dot).toLowerCase(Locale.ROOT);
        if (ext.matches("\\.(jpg|jpeg|png|gif|webp)")) return ext;
        return ".jpg";
    }

    private static void cleanupFiles(List<Path> written) {
        for (Path file : written) {
            try { Files.deleteIfExists(file); } catch (Exception ignored) { }
        }
    }

    /** 把数据库图片 url 解析为本地路径，保护 seed/ 种子图与越权路径。 */
    private static List<Path> urlsToLocalPaths(List<String> urls) {
        List<Path> out = new ArrayList<>();
        Path base = Config.UPLOAD_DIR.toAbsolutePath().normalize();
        for (String u : urls) {
            String s = String.valueOf(u == null ? "" : u);
            if (!s.startsWith("/uploads/")) continue;
            String rel = s.substring("/uploads/".length());
            if (rel.equals("seed") || rel.startsWith("seed/")) continue;
            Path full = base.resolve(rel).normalize();
            if (!full.startsWith(base)) continue;
            out.add(full);
        }
        return out;
    }

    private static String detectThemeColor(String fileUrl) {
        try {
            String rel = fileUrl == null ? "" : fileUrl.replaceAll("^/?uploads/", "");
            if (rel.isEmpty()) return "";
            String url = Config.PY_URL + "/dominant-color?file=" + URLEncoder.encode(rel, StandardCharsets.UTF_8);
            String body = httpGet(url, 2500);
            if (body == null) return "";
            JsonObject o = Json.parseObject(body);
            return Json.str(o, "hex", "");
        } catch (Exception e) {
            return "";
        }
    }

    private static List<Map<String, Object>> fetchPythonRecommend(long id, Auth.User me) {
        try {
            StringBuilder url = new StringBuilder(Config.PY_URL)
                    .append("/recommend?product_id=").append(id)
                    .append("&limit=6");
            if (me != null) url.append("&user_id=").append(me.id);
            String body = httpGet(url.toString(), 4000);
            if (body == null || body.isBlank()) return null;
            JsonArray arr = JsonParser.parseString(body).getAsJsonArray();
            List<Map<String, Object>> list = new ArrayList<>();
            for (JsonElement el : arr) {
                if (el.isJsonObject()) {
                    list.add(Json.GSON.fromJson(el, Map.class));
                }
            }
            return list;
        } catch (Exception e) {
            return null;
        }
    }

    private static String httpGet(String url, int timeoutMs) throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(timeoutMs))
                .GET()
                .build();
        HttpResponse<String> resp = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() >= 200 && resp.statusCode() < 300) return resp.body();
        return null;
    }
}
