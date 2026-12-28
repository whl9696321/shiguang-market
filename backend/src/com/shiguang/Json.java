package com.shiguang;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Gson 单例与 JSON 小工具。 */
public final class Json {
    private Json() {}

    public static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();

    public static String stringify(Object value) {
        return GSON.toJson(value);
    }

    public static JsonObject parseObject(String raw) {
        if (raw == null || raw.isBlank()) return new JsonObject();
        try {
            JsonElement el = JsonParser.parseString(raw);
            if (el == null || el.isJsonNull()) return new JsonObject();
            if (!el.isJsonObject()) throw ApiException.badRequest("请求参数格式不正确");
            return el.getAsJsonObject();
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw ApiException.badRequest("请求参数格式不正确");
        }
    }

    /** 从 JSON 对象取字符串；缺省/JsonNull 返回 def。 */
    public static String str(JsonObject obj, String key, String def) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return def;
        try { return obj.get(key).getAsString(); } catch (Exception e) { return def; }
    }

    public static String str(JsonObject obj, String key) { return str(obj, key, null); }

    public static Long optLong(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return null;
        try { return obj.get(key).getAsLong(); } catch (Exception e) { return null; }
    }

    public static long longVal(JsonObject obj, String key, long def) {
        Long v = optLong(obj, key);
        return v == null ? def : v;
    }

    public static double doubleVal(JsonObject obj, String key, double def) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return def;
        try { return obj.get(key).getAsDouble(); } catch (Exception e) { return def; }
    }

    public static int intVal(JsonObject obj, String key, int def) {
        Long v = optLong(obj, key);
        return v == null ? def : v.intValue();
    }

    public static boolean boolVal(JsonObject obj, String key, boolean def) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return def;
        try { return obj.get(key).getAsBoolean(); } catch (Exception e) { return def; }
    }
}