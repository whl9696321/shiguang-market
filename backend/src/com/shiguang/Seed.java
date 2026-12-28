package com.shiguang;

import com.google.gson.JsonObject;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 种子数据：初始化分类、用户、商品（含图片）、收藏、留言、订单、浏览记录。
 * 口径与旧 Node 版 seed.js 一致：4 用户 / 14 商品 / 17 张图 / 7 收藏 / 8 留言 / 5 订单（3 完成、1 取消、1 待确认，GMV 198）。
 * 用法：java -Dfile.encoding=UTF-8 -cp "out;lib/*" com.shiguang.Seed
 */
public final class Seed {
    private Seed() {}

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int COLOR_TIMEOUT_MS = 1500;

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(COLOR_TIMEOUT_MS))
            .build();

    /** 兜底色板：Python 主色调服务不可用时按商品序号轮换，与旧版一致。 */
    private static final String[] FALLBACK_COLORS = {
            "#5b7b9a", "#2f4159", "#7a8b5a", "#c9a24b", "#b78544", "#b06a3b", "#3f7cac",
            "#8a94a6", "#4b5563", "#9aa0a6", "#c76b4a", "#8c6a4f", "#5d5f66", "#b9a48b"
    };

    /* ---------- 分类：name, icon, color, sort ---------- */
    private static final String[][] CATEGORIES = {
            {"数码 3C", "Monitor", "#4f9d69", "1"},
            {"图书教材", "Reading", "#3b82f6", "2"},
            {"运动户外", "Basketball", "#f59e0b", "3"},
            {"服饰鞋包", "ShoppingBag", "#ec4899", "4"},
            {"生活家居", "House", "#8b5cf6", "5"},
            {"乐器", "Headset", "#14b8a6", "6"},
            {"美妆个护", "MagicStick", "#f43f5e", "7"},
            {"其他好物", "MoreFilled", "#64748b", "8"}
    };

    /* ---------- 用户：username, nickname, campus, bio, daysAgo, hour ---------- */
    private static final String[][] USERS = {
            {"xiaolin", "林小满", "东校区", "大四老学长，毕业季出清，价格都好商量～", "90", "9"},
            {"xiaoyu", "余小鱼", "西校区", "爱折腾数码和乐器的大三女生", "80", "14"},
            {"xiaozhou", "周阿澈", "东校区", "骑行 / 篮球爱好者，诚心交易", "70", "20"},
            {"demo", "拾光体验官", "东校区", "这是给你准备的演示账号，密码 123456", "30", "8"}
    };

    /** 商品：seller, cat, title, desc, price, orig, cond, loc, days, views, imgs。 */
    private static final class Product {
        final String seller;
        final String cat;
        final String title;
        final String desc;
        final double price;
        final double orig;
        final String cond;
        final String loc;
        final int days;
        final int views;
        final String[] imgs;

        Product(String seller, String cat, String title, String desc, double price, double orig,
                String cond, String loc, int days, int views, String... imgs) {
            this.seller = seller;
            this.cat = cat;
            this.title = title;
            this.desc = desc;
            this.price = price;
            this.orig = orig;
            this.cond = cond;
            this.loc = loc;
            this.days = days;
            this.views = views;
            this.imgs = imgs;
        }
    }

    private static List<Product> products() {
        List<Product> list = new ArrayList<>();
        list.add(new Product("xiaolin", "数码 3C", "iPad 9 64G 深空灰 9成新 带保护壳",
                "今年 3 月买的 iPad 9，64G 深空灰。平时只用来上网课、记笔记和看 PDF，屏幕全程贴膜无划痕，电池健康 95%。附送原装充电器、磁吸保护壳和 Apple Pencil 一代（九成新）。支持当面验机，东校区图书馆门口交易。",
                1350, 2499, "九成新", "东校区·图书馆", 9, 326, "p01-a.jpg", "p01-b.jpg"));
        list.add(new Product("xiaoyu", "数码 3C", "罗技 G610 机械键盘 青轴 白光背光",
                "罗技 G610 青轴机械键盘，手感清脆，打字非常解压（宿舍慎用）。全键无冲，白色背光可调，键帽无打油，功能全部正常。换了无线键盘所以出掉，送原装手托。",
                199, 499, "九成新", "西校区·二食堂", 8, 241, "p02-a.jpg"));
        list.add(new Product("xiaozhou", "运动户外", "喜德盛 山地自行车 27速 铝合金车架",
                "喜德盛逐日 300，27 速，17 寸铝合金车架，适合 170-180cm。上个月刚做过保养（换刹车线、上油），轮胎磨损不大。带车锁和打气筒，毕业带不走，诚心出。",
                420, 1298, "八成新", "东校区·南区宿舍", 7, 198, "p03-a.jpg"));
        list.add(new Product("xiaolin", "生活家居", "护眼台灯 三档色温 可调亮度 宿舍神器",
                "宿舍用了一学期的护眼台灯，国 AA 级照度，三档色温、无级调光，带 USB 充电口，灯管无暗点。因为要搬去实习宿舍用不上，便宜出。",
                45, 129, "九成新", "东校区·图书馆", 7, 87, "p04-a.jpg"));
        list.add(new Product("xiaoyu", "乐器", "雅马哈 F310 民谣吉他 41寸 送琴包",
                "雅马哈 F310 伴奏神器，音色清亮，琴颈直、弦距舒适，买来弹了半年，指板干净无裂纹。附送原装琴包、背带、变调夹和两套新弦。",
                550, 1100, "九成新", "西校区·二食堂", 6, 265, "p05-a.jpg"));
        list.add(new Product("xiaozhou", "运动户外", "斯伯丁篮球 + 羽毛球拍一对（打包出）",
                "斯伯丁 7 号篮球（打了不到十次，气足）+ 两支羽毛球拍（已穿线，送三个球）。搬家打包甩卖，不单出。",
                88, 260, "八成新", "东校区·南区宿舍", 6, 154, "p06-a.jpg"));
        list.add(new Product("xiaolin", "图书教材", "同济《高等数学》上下册 + 同步习题册（含笔记）",
                "同济第七版高数上下册，配套习题全解，书上工整笔记和重点标注都整理好了，考研复习直接能用。无缺页无涂鸦，书脊完好。",
                35, 98, "八成新", "东校区·图书馆", 5, 189, "p07-a.jpg"));
        list.add(new Product("xiaoyu", "数码 3C", "索尼 WH-1000XM4 头戴降噪耳机 铂金银",
                "索尼 XM4 降噪耳机，降噪和音质都很能打，通勤/图书馆神器。耳罩无磨损，充一次电能用一周，箱说全，附送原装收纳盒和音频线。",
                899, 2299, "九成新", "西校区·二食堂", 4, 412, "p08-a.jpg", "p08-b.jpg"));
        list.add(new Product("xiaozhou", "数码 3C", "小米 24 寸 1080P 显示器 75Hz",
                "小米 23.8 寸显示器，1080P、75Hz、低蓝光，无坏点无亮点，配 HDMI 线和底座。升级了 2K 屏故出，可送到宿舍楼下。",
                320, 699, "九成新", "东校区·南区宿舍", 3, 176, "p09-a.jpg"));
        list.add(new Product("xiaolin", "数码 3C", "佳能 EOS 200D 单反套机（18-55 镜头）",
                "佳能 200D 白色单反，快门约 4000 次，一直贴膜使用，成色很好。套机含 18-55mm 镜头、原装电池和充电器、相机包、32G 内存卡。适合拍人像和校园风光。",
                2600, 3999, "九成新", "东校区·图书馆", 2, 287, "p10-a.jpg", "p10-b.jpg"));
        list.add(new Product("xiaoyu", "运动户外", "长板滑板 枫木 42 寸 适合新手",
                "42 寸枫木长板，板面完整无断裂，轮子顺滑，适合刷街和校园代步，上手很快。买来滑了两次就吃灰了…",
                160, 399, "九成新", "西校区·二食堂", 2, 121, "p11-a.jpg"));
        list.add(new Product("xiaozhou", "数码 3C", "复古迷你蓝牙音箱 重低音 续航 10 小时",
                "复古收音机造型的蓝牙 5.0 音箱，音质澎湃，续航 8-10 小时，已出闲置，功能一切正常。",
                75, 199, "九成新", "东校区·南区宿舍", 1, 95, "p12-a.jpg"));
        list.add(new Product("xiaolin", "服饰鞋包", "通勤双肩电脑包 15.6 寸 防水",
                "15.6 寸电脑包，防泼水面料，带海绵隔层，可装笔记本+平板+充电宝，拉链顺滑。黑色百搭，成色如图。",
                40, 109, "九成新", "东校区·图书馆", 1, 63, "p13-a.jpg"));
        list.add(new Product("xiaoyu", "服饰鞋包", "冬季白鸭绒羽绒服 全新未剪吊牌 XL码",
                "全新的白色短款羽绒服，90% 白鸭绒，买大了没穿过，吊牌还在，适合男生 175-180 穿。",
                210, 459, "全新", "西校区·二食堂", 0, 44, "p14-a.jpg"));
        return list;
    }

    /* 收藏：user, productIndex(1-based), days, hour。 */
    private static final String[][] FAVORITES = {
            {"demo", "1", "3", "12"},
            {"demo", "5", "2", "15"},
            {"demo", "10", "1", "20"},
            {"xiaolin", "2", "4", "11"},
            {"xiaolin", "8", "1", "9"},
            {"xiaoyu", "1", "5", "16"},
            {"xiaoyu", "9", "2", "10"}
    };

    /* 留言：productIndex, user, content, days, hour, minute。 */
    private static final String[][] MESSAGES = {
            {"1", "demo", "同学你好，iPad 还在吗？电池健康多少？", "2", "10", "12"},
            {"1", "xiaolin", "在的！健康 95%，可以当面验机，图书馆门口随时都行～", "2", "10", "40"},
            {"8", "demo", "降噪还正常吗？配件全不全？", "1", "21", "3"},
            {"8", "xiaoyu", "正常，箱说配件都在，欢迎来试听。", "1", "21", "30"},
            {"3", "xiaolin", "车子能骑去西校区吗？", "3", "14", "22"},
            {"3", "xiaozhou", "没问题，刚保养过，刹车很灵。", "3", "15", "5"},
            {"5", "demo", "吉他能不能小刀一点？", "1", "9", "18"},
            {"5", "xiaoyu", "诚心要的话 520 拿走，送变调夹。", "1", "9", "55"}
    };

    /* 订单：productIndex, buyer, seller, price, status, days, hour, minute, productStatus(null=保持 on_sale)。 */
    private static final Object[][] ORDERS = {
            {7, "demo", "xiaolin", 35.0, "completed", 5, 15, 18, "sold"},
            {6, "demo", "xiaozhou", 88.0, "completed", 3, 11, 16, "sold"},
            {12, "xiaoyu", "xiaozhou", 75.0, "completed", 1, 13, 15, "sold"},
            {11, "xiaolin", "xiaoyu", 160.0, "cancelled", 2, 10, 12, null},
            {9, "demo", "xiaozhou", 320.0, "pending", 0, 11, 11, "reserved"}
    };

    /* 浏览记录：user, productIndex, days；minute 按序号轮换，与旧版一致。 */
    private static final String[][] BROWSES = {
            {"demo", "1", "4"}, {"demo", "2", "4"}, {"demo", "8", "3"}, {"demo", "10", "2"},
            {"demo", "9", "1"}, {"demo", "3", "1"},
            {"xiaolin", "2", "3"}, {"xiaolin", "8", "3"}, {"xiaolin", "9", "1"},
            {"xiaoyu", "1", "4"}, {"xiaoyu", "10", "2"}, {"xiaoyu", "4", "1"},
            {"xiaozhou", "1", "2"}, {"xiaozhou", "2", "2"}, {"xiaozhou", "5", "1"}
    };

    public static void main(String[] args) throws Exception {
        Db.init();

        List<Product> products = products();
        Map<String, Long> uid = new HashMap<>();
        Map<String, Long> catId = new HashMap<>();
        List<Long> productIds = new ArrayList<>();

        Db.txRun(conn -> {
            // 1. 清空 payments 及原有 9 张表（子表先行）
            String[] tables = {"payments", "verify_logs", "browse_logs", "orders", "messages",
                    "favorites", "product_images", "products", "categories", "users"};
            for (String t : tables) {
                Db.update("DELETE FROM " + t);
            }
            Db.update("DELETE FROM sqlite_sequence WHERE name IN " +
                    "('users','categories','products','product_images','messages','orders','browse_logs','verify_logs','payments')");

            // 2. 分类
            for (String[] c : CATEGORIES) {
                long id = Db.insert("INSERT INTO categories (name, icon, color, sort) VALUES (?, ?, ?, ?)",
                        c[0], c[1], c[2], Integer.parseInt(c[3]));
                catId.put(c[0], id);
            }

            // 3. 用户（密码统一 123456，BCrypt 哈希）
            String hash = Auth.hashPassword("123456");
            for (String[] u : USERS) {
                String createdAt = daysAgo(Integer.parseInt(u[4]), Integer.parseInt(u[5]), 0);
                long id = Db.insert("INSERT INTO users (username, password_hash, nickname, campus, bio, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                        u[0], hash, u[1], u[2], u[3], createdAt);
                uid.put(u[0], id);
            }

            // 4. 商品 + 图片
            for (Product p : products) {
                String createdAt = daysAgo(p.days, 9 + (p.days % 8), 15);
                long pid = Db.insert(
                        "INSERT INTO products (user_id, category_id, title, description, price, original_price, cond, location, status, views, created_at) " +
                                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        uid.get(p.seller), catId.get(p.cat), p.title, p.desc, p.price, p.orig,
                        p.cond, p.loc, "on_sale", p.views, createdAt);
                productIds.add(pid);
                for (int j = 0; j < p.imgs.length; j++) {
                    Db.insert("INSERT INTO product_images (product_id, url, sort) VALUES (?, ?, ?)",
                            pid, "/uploads/seed/" + p.imgs[j], j);
                }
            }

            // 5. 收藏
            for (String[] f : FAVORITES) {
                Db.insert("INSERT INTO favorites (user_id, product_id, created_at) VALUES (?, ?, ?)",
                        uid.get(f[0]), productIds.get(Integer.parseInt(f[1]) - 1),
                        daysAgo(Integer.parseInt(f[2]), Integer.parseInt(f[3]), 0));
            }

            // 6. 留言
            for (String[] m : MESSAGES) {
                Db.insert("INSERT INTO messages (product_id, user_id, content, created_at) VALUES (?, ?, ?, ?)",
                        productIds.get(Integer.parseInt(m[0]) - 1), uid.get(m[1]), m[2],
                        daysAgo(Integer.parseInt(m[3]), Integer.parseInt(m[4]), Integer.parseInt(m[5])));
            }

            // 7. 订单 + 商品状态
            for (Object[] o : ORDERS) {
                long productId = productIds.get((Integer) o[0] - 1);
                String buyer = (String) o[1];
                String seller = (String) o[2];
                double price = (Double) o[3];
                String status = (String) o[4];
                int days = (Integer) o[5];
                int hour = (Integer) o[6];
                int minute = (Integer) o[7];
                String productStatus = (String) o[8];
                Db.insert("INSERT INTO orders (product_id, buyer_id, seller_id, price, status, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        productId, uid.get(buyer), uid.get(seller), price, status,
                        daysAgo(days, hour, 0), daysAgo(days, hour, minute));
                if (productStatus != null) {
                    Db.update("UPDATE products SET status = ? WHERE id = ?", productStatus, productId);
                }
            }

            // 8. 浏览记录（Python 推荐服务使用）
            for (int i = 0; i < BROWSES.length; i++) {
                String[] b = BROWSES[i];
                Db.insert("INSERT INTO browse_logs (user_id, product_id, created_at) VALUES (?, ?, ?)",
                        uid.get(b[0]), productIds.get(Integer.parseInt(b[1]) - 1),
                        daysAgo(Integer.parseInt(b[2]), 20, (i * 7) % 60));
            }
        });

        // 主色调：事务外逐商品调用 Python 图像服务，失败轮换兜底色板（与旧版一致）。
        for (int i = 0; i < products.size(); i++) {
            Product p = products.get(i);
            String hex = detectColor(p.imgs[0]);
            if (hex.isEmpty()) hex = FALLBACK_COLORS[i % FALLBACK_COLORS.length];
            Db.update("UPDATE products SET theme_color = ? WHERE id = ?", hex, productIds.get(i));
        }

        // 中文统计
        long userCount = Db.count("SELECT COUNT(*) AS c FROM users");
        long productCount = Db.count("SELECT COUNT(*) AS c FROM products");
        long imageCount = Db.count("SELECT COUNT(*) AS c FROM product_images");
        long favCount = Db.count("SELECT COUNT(*) AS c FROM favorites");
        long msgCount = Db.count("SELECT COUNT(*) AS c FROM messages");
        long orderCount = Db.count("SELECT COUNT(*) AS c FROM orders");
        long completedCount = Db.count("SELECT COUNT(*) AS c FROM orders WHERE status = 'completed'");
        long cancelledCount = Db.count("SELECT COUNT(*) AS c FROM orders WHERE status = 'cancelled'");
        long pendingCount = Db.count("SELECT COUNT(*) AS c FROM orders WHERE status = 'pending'");
        Map<String, Object> gmvRow = Db.one("SELECT COALESCE(SUM(price), 0) AS s FROM orders WHERE status = 'completed'");
        Object gmv = gmvRow == null ? 0 : gmvRow.get("s");

        System.out.println("种子数据初始化完成：分类 " + CATEGORIES.length + " 个，用户 " + userCount +
                " 个，商品 " + productCount + " 件，图片 " + imageCount + " 张，收藏 " + favCount +
                " 条，留言 " + msgCount + " 条，订单 " + orderCount +
                " 笔（完成 " + completedCount + " / 取消 " + cancelledCount +
                " / 待确认 " + pendingCount + "），成交 GMV " + gmv);
        System.out.println("演示账号：demo / 123456 （其他账号 xiaolin、xiaoyu、xiaozhou 密码同为 123456）");

        Db.closeAll();
    }

    /** 调用 Python 服务提取主色调；超时/不可达/非 2xx/解析失败均返回空串。 */
    private static String detectColor(String imgFile) {
        try {
            String query = URLEncoder.encode("seed/" + imgFile, StandardCharsets.UTF_8);
            String url = Config.PY_URL + "/dominant-color?file=" + query;
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(COLOR_TIMEOUT_MS))
                    .GET()
                    .build();
            HttpResponse<String> r = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() < 200 || r.statusCode() >= 300) return "";
            JsonObject j = Json.parseObject(r.body());
            return Json.str(j, "hex", "");
        } catch (Exception e) {
            return "";
        }
    }

    private static String daysAgo(int n, int hour, int minute) {
        LocalDateTime d = LocalDateTime.now().minusDays(n)
                .withHour(hour).withMinute(minute).withSecond(0).withNano(0);
        return d.format(FMT);
    }
}
