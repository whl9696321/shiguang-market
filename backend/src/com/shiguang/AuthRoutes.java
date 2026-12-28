package com.shiguang;

import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 认证接口（对应旧 Node 路由 /api/auth）：注册 / 登录 / 我的信息读取 / 修改资料。
 * 字段、状态码、中文错误信息与校验规则均遵循 docs/java-backend-contract.md。
 */
public final class AuthRoutes {
    private AuthRoutes() {}

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,20}$");
    private static final int PASSWORD_MIN = 6;
    private static final int PASSWORD_MAX = 72;
    private static final int NICKNAME_MAX = 24;
    private static final int CAMPUS_MAX = 24;
    private static final int BIO_MAX = 120;
    private static final int AVATAR_MAX = 200;

    public static void register(Router router) {
        router.post("/api/auth/register", AuthRoutes::register);
        router.post("/api/auth/login", AuthRoutes::login);
        router.get("/api/auth/me", AuthRoutes::me);
        router.put("/api/auth/me", AuthRoutes::updateMe);
    }

    /** 公开用户视图：不含 password_hash。 */
    static Map<String, Object> publicUser(Map<String, Object> u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.get("id"));
        m.put("username", u.get("username"));
        m.put("nickname", u.get("nickname"));
        m.put("avatar", u.get("avatar"));
        m.put("campus", u.get("campus"));
        m.put("bio", u.get("bio"));
        m.put("created_at", u.get("created_at"));
        return m;
    }

    private static Map<String, Object> loadUser(long id) {
        return Db.one("SELECT * FROM users WHERE id = ?", id);
    }

    /* ---------- 注册 ---------- */
    private static void register(Req req, Res res) {
        JsonObject body = req.json();
        String username = Json.str(body, "username", "").trim();
        String password = Json.str(body, "password", "");
        String nickname = Json.str(body, "nickname", "").trim();
        String campus = Json.str(body, "campus", "").trim();

        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw ApiException.badRequest("用户名需为 3-20 位字母、数字或下划线");
        }
        if (password.length() < PASSWORD_MIN) throw ApiException.badRequest("密码至少 6 位");
        if (password.length() > PASSWORD_MAX) throw ApiException.badRequest("密码不能超过 72 位");
        if (nickname.length() > NICKNAME_MAX) throw ApiException.badRequest("昵称不能超过 24 个字");
        if (campus.length() > CAMPUS_MAX) throw ApiException.badRequest("校区不能超过 24 个字");

        String nick = nickname.isEmpty() ? username : nickname;
        String camp = campus.isEmpty() ? "东校区" : campus;
        String bio = "这个人很懒，还没写简介～";

        long newId;
        try {
            newId = Db.tx(c -> {
                Map<String, Object> exists = Db.one("SELECT id FROM users WHERE username = ?", username);
                if (exists != null) throw ApiException.conflict("用户名已被注册");
                String hash = Auth.hashPassword(password);
                return Db.insert(
                        "INSERT INTO users (username, password_hash, nickname, campus, bio) VALUES (?, ?, ?, ?, ?)",
                        username, hash, nick, camp, bio);
            });
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            // 唯一约束兜底：并发注册撞名时仍可能触发 UNIQUE 约束
            if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                throw ApiException.conflict("用户名已被注册");
            }
            throw e;
        }

        Map<String, Object> user = loadUser(newId);
        res.json(201, Map.of("token", Auth.sign(newId, username), "user", publicUser(user)));
    }

    /* ---------- 登录 ---------- */
    private static void login(Req req, Res res) {
        JsonObject body = req.json();
        String username = Json.str(body, "username", "").trim();
        String password = Json.str(body, "password", "");

        Map<String, Object> user = Db.one("SELECT * FROM users WHERE username = ?", username);
        if (user == null || !Auth.checkPassword(password, String.valueOf(user.get("password_hash")))) {
            throw ApiException.unauthorized("用户名或密码错误");
        }
        long id = ((Number) user.get("id")).longValue();
        res.ok(Map.of("token", Auth.sign(id, String.valueOf(user.get("username"))), "user", publicUser(user)));
    }

    /* ---------- 我的信息 ---------- */
    private static void me(Req req, Res res) {
        Auth.User me = req.requireUser();
        Map<String, Object> user = loadUser(me.id);
        if (user == null) throw ApiException.notFound("用户不存在");

        Map<String, Object> row = Db.one(
                "SELECT" +
                        " (SELECT COUNT(*) FROM products WHERE user_id = ?) AS listed," +
                        " (SELECT COUNT(*) FROM products WHERE user_id = ? AND status = 'on_sale') AS onSale," +
                        " (SELECT COUNT(*) FROM orders WHERE buyer_id = ?) AS bought," +
                        " (SELECT COUNT(*) FROM orders WHERE seller_id = ? AND status = 'completed') AS sold," +
                        " (SELECT COUNT(*) FROM favorites WHERE user_id = ?) AS favorites",
                me.id, me.id, me.id, me.id, me.id);

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("listed", num(row, "listed"));
        stats.put("onSale", num(row, "onSale"));
        stats.put("bought", num(row, "bought"));
        stats.put("sold", num(row, "sold"));
        stats.put("favorites", num(row, "favorites"));

        res.ok(Map.of("user", publicUser(user), "stats", stats));
    }

    /* ---------- 修改资料 ---------- */
    private static void updateMe(Req req, Res res) {
        Auth.User me = req.requireUser();
        Map<String, Object> cur = loadUser(me.id);
        if (cur == null) throw ApiException.notFound("用户不存在");

        JsonObject body = req.json();
        String curNick = str(cur, "nickname");
        String curCamp = str(cur, "campus");
        String curBio = str(cur, "bio");
        String curAvatar = str(cur, "avatar");

        String nextNick = curNick;
        String nextCamp = curCamp;
        String nextBio = curBio;
        String nextAvatar = curAvatar;

        if (body.has("nickname") && !body.get("nickname").isJsonNull()) {
            String v = Json.str(body, "nickname", "").trim();
            if (v.length() > NICKNAME_MAX) throw ApiException.badRequest("昵称不能超过 24 个字");
            nextNick = v.isEmpty() ? curNick : v;
        }
        if (body.has("campus") && !body.get("campus").isJsonNull()) {
            String v = Json.str(body, "campus", "").trim();
            if (v.length() > CAMPUS_MAX) throw ApiException.badRequest("校区不能超过 24 个字");
            nextCamp = v;
        }
        if (body.has("bio") && !body.get("bio").isJsonNull()) {
            String v = Json.str(body, "bio", "").trim();
            if (v.length() > BIO_MAX) throw ApiException.badRequest("简介不能超过 120 个字");
            nextBio = v;
        }
        if (body.has("avatar") && !body.get("avatar").isJsonNull()) {
            String v = Json.str(body, "avatar", "");
            if (v.length() > AVATAR_MAX) throw ApiException.badRequest("头像地址不能超过 200 个字符");
            nextAvatar = v;
        }

        Db.update("UPDATE users SET nickname = ?, campus = ?, bio = ?, avatar = ? WHERE id = ?",
                nextNick, nextCamp, nextBio, nextAvatar, me.id);

        res.ok(Map.of("user", publicUser(loadUser(me.id))));
    }

    private static long num(Map<String, Object> row, String key) {
        Object v = row == null ? null : row.get(key);
        return v instanceof Number n ? n.longValue() : 0L;
    }

    private static String str(Map<String, Object> row, String key) {
        Object v = row == null ? null : row.get(key);
        return v == null ? "" : String.valueOf(v);
    }
}
