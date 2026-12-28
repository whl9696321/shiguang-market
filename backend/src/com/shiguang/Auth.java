package com.shiguang;

import com.google.gson.JsonObject;
import org.mindrot.jbcrypt.BCrypt;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/** JWT（HS256）+ BCrypt：与旧版 jsonwebtoken / bcryptjs 生成的凭据兼容。 */
public final class Auth {
    private Auth() {}

    private static final long TTL_SECONDS = 7L * 24 * 3600;
    private static final Base64.Encoder B64E = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    public static final class User {
        public final long id;
        public final String username;

        public User(long id, String username) {
            this.id = id;
            this.username = username;
        }
    }

    private static byte[] hmac(byte[] data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(Config.JWT_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return mac.doFinal(data);
    }

    public static String sign(long id, String username) {
        try {
            JsonObject header = new JsonObject();
            header.addProperty("alg", "HS256");
            header.addProperty("typ", "JWT");
            JsonObject payload = new JsonObject();
            payload.addProperty("id", id);
            payload.addProperty("username", username);
            long now = Instant.now().getEpochSecond();
            payload.addProperty("iat", now);
            payload.addProperty("exp", now + TTL_SECONDS);
            String h = B64E.encodeToString(Json.stringify(header).getBytes(StandardCharsets.UTF_8));
            String p = B64E.encodeToString(Json.stringify(payload).getBytes(StandardCharsets.UTF_8));
            String signingInput = h + "." + p;
            String sig = B64E.encodeToString(hmac(signingInput.getBytes(StandardCharsets.UTF_8)));
            return signingInput + "." + sig;
        } catch (Exception e) {
            throw new RuntimeException("生成 token 失败", e);
        }
    }

    private static User verify(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return null;
            byte[] expected = hmac((parts[0] + "." + parts[1]).getBytes(StandardCharsets.UTF_8));
            byte[] actual = B64D.decode(parts[2]);
            if (!MessageDigest.isEqual(expected, actual)) return null;
            String payloadJson = new String(B64D.decode(parts[1]), StandardCharsets.UTF_8);
            JsonObject payload = Json.parseObject(payloadJson);
            long exp = Json.longVal(payload, "exp", 0);
            if (exp > 0 && exp < Instant.now().getEpochSecond()) return null;
            long id = Json.longVal(payload, "id", 0);
            if (id <= 0) return null;
            String username = Json.str(payload, "username", "");
            return new User(id, username);
        } catch (Exception e) {
            return null;
        }
    }

    private static String readToken(Req req) {
        String h = req.header("authorization");
        if (h != null && h.startsWith("Bearer ")) return h.substring(7).trim();
        return null;
    }

    public static User optionalUser(Req req) {
        String token = readToken(req);
        if (token == null || token.isEmpty()) return null;
        return verify(token);
    }

    public static User require(Req req) {
        String token = readToken(req);
        if (token == null || token.isEmpty()) throw ApiException.unauthorized("请先登录");
        User u = verify(token);
        if (u == null) throw ApiException.unauthorized("登录已过期，请重新登录");
        return u;
    }

    public static String hashPassword(String raw) {
        return BCrypt.hashpw(raw, BCrypt.gensalt(10));
    }

    public static boolean checkPassword(String raw, String hash) {
        if (raw == null || hash == null || hash.isEmpty()) return false;
        try {
            return BCrypt.checkpw(raw, hash);
        } catch (Exception e) {
            return false;
        }
    }
}