package com.shiguang;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 对 HttpExchange 的轻量封装：查询参数、路径参数、JSON 体与当前登录用户。 */
public final class Req {
    public final HttpExchange exchange;
    public final String method;
    public final String path;
    public final Map<String, String> query = new LinkedHashMap<>();
    public final Map<String, String> params = new LinkedHashMap<>();
    public final Map<String, String> headers = new LinkedHashMap<>();
    public final byte[] body;
    private Auth.User user;
    private JsonObject jsonCache;

    public Req(HttpExchange exchange, byte[] body) {
        this.exchange = exchange;
        this.body = body == null ? new byte[0] : body;
        this.method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        this.path = exchange.getRequestURI().getPath();
        parseQuery(exchange.getRequestURI().getRawQuery());
        exchange.getRequestHeaders().forEach((k, v) -> {
            if (k != null && !v.isEmpty()) headers.put(k.toLowerCase(Locale.ROOT), v.get(0));
        });
    }

    private void parseQuery(String raw) {
        if (raw == null || raw.isEmpty()) return;
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            String k = eq < 0 ? pair : pair.substring(0, eq);
            String v = eq < 0 ? "" : pair.substring(eq + 1);
            query.putIfAbsent(urlDecode(k), urlDecode(v));
        }
    }

    public static String urlDecode(String s) {
        try {
            return URLDecoder.decode(s, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return s;
        }
    }

    public String query(String key) { return query.get(key); }

    public String query(String key, String def) {
        String v = query.get(key);
        return v == null ? def : v;
    }

    public String param(String key) { return params.get(key); }

    public String header(String name) {
        if (name == null) return null;
        return headers.get(name.toLowerCase(Locale.ROOT));
    }

    public String contentType() {
        String ct = header("content-type");
        return ct == null ? "" : ct;
    }

    public String bodyString() { return new String(body, StandardCharsets.UTF_8); }

    public JsonObject json() {
        if (jsonCache == null) jsonCache = Json.parseObject(bodyString());
        return jsonCache;
    }

    public Auth.User user() { return user; }

    void setUser(Auth.User user) { this.user = user; }

    public Auth.User requireUser() { return Auth.require(this); }

    /** 解析 int 主键；非法抛 400。 */
    public static long toId(String value, String label) {
        try {
            long n = Long.parseLong(String.valueOf(value).trim());
            if (n > 0) return n;
        } catch (Exception ignored) {
            // fall through
        }
        throw ApiException.badRequest(label + " 不合法");
    }

    public List<String> headerValues(String name) {
        List<String> list = exchange.getRequestHeaders().get(name);
        return list == null ? new ArrayList<>() : list;
    }
}