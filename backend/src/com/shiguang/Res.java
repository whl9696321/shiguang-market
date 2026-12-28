package com.shiguang;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** 轻量响应封装：统一 JSON 响应头与 { message } 错误结构。 */
public final class Res {
    public final HttpExchange exchange;
    private final Map<String, String> extraHeaders = new LinkedHashMap<>();
    private boolean sent;

    public Res(HttpExchange exchange) { this.exchange = exchange; }

    public boolean isSent() { return sent; }

    public Res setHeader(String name, String value) {
        extraHeaders.put(name, value);
        return this;
    }

    public void json(int status, Object data) {
        byte[] bytes = Json.stringify(data).getBytes(StandardCharsets.UTF_8);
        bytes(status, bytes, "application/json; charset=utf-8");
    }

    public void ok(Object data) { json(200, data); }

    public void error(int status, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", message);
        json(status, body);
    }

    public void text(int status, String text, String contentType) {
        bytes(status, (text == null ? "" : text).getBytes(StandardCharsets.UTF_8), contentType);
    }

    public void bytes(int status, byte[] bytes, String contentType) {
        if (sent) return;
        sent = true;
        try {
            exchange.getResponseHeaders().set("Content-Type", contentType);
            for (Map.Entry<String, String> e : extraHeaders.entrySet()) {
                exchange.getResponseHeaders().set(e.getKey(), e.getValue());
            }
            if ("HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Content-Length", String.valueOf(bytes == null ? 0 : bytes.length));
                exchange.sendResponseHeaders(status, -1);
                return;
            }
            exchange.sendResponseHeaders(status, bytes == null ? -1 : bytes.length);
            if (bytes != null && bytes.length > 0) {
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            } else {
                exchange.close();
            }
        } catch (IOException e) {
            try { exchange.close(); } catch (Exception ignored) { }
        }
    }

    public void noContent() {
        if (sent) return;
        sent = true;
        try {
            for (Map.Entry<String, String> e : extraHeaders.entrySet()) {
                exchange.getResponseHeaders().set(e.getKey(), e.getValue());
            }
            exchange.sendResponseHeaders(204, -1);
        } catch (IOException ignored) {
        } finally {
            exchange.close();
        }
    }
}