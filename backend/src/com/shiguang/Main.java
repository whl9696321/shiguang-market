package com.shiguang;

import com.google.gson.JsonSyntaxException;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;

/** 拾光集市 · Java 主后端入口（默认端口 3000，替代原 Node/Express 服务）。 */
public final class Main {
    private static final int MAX_JSON_BODY = 2 * 1024 * 1024;
    private static final int MAX_UPLOAD_BODY = 40 * 1024 * 1024;
    private static HttpServer server;

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        Db.init();
        PaymentService.expireOverdue();
        PaymentService.startScheduler();

        Router router = new Router();
        AuthRoutes.register(router);
        ProductRoutes.register(router);
        OrderRoutes.register(router);
        SystemRoutes.register(router);

        server = HttpServer.create(new InetSocketAddress("0.0.0.0", Config.PORT), 0);
        server.createContext("/", exchange -> handle(exchange, router));
        server.setExecutor(Executors.newFixedThreadPool(12));
        server.start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("[shiguang-backend] 正在优雅退出...");
            try { PaymentService.stopScheduler(); } catch (Exception ignored) { }
            if (server != null) server.stop(2);
            Db.closeAll();
        }));

        long products = Db.count("SELECT COUNT(*) FROM products");
        System.out.println("[shiguang-backend] Java 主后端已启动: http://127.0.0.1:" + Config.PORT
                + "  db=" + Config.DB_FILE + "  商品数=" + products + "  支付TTL=" + Config.PAYMENT_TTL_SECONDS + "s");
    }

    private static void handle(HttpExchange ex, Router router) {
        Res res = new Res(ex);
        try {
            Headers h = ex.getResponseHeaders();
            h.set("Access-Control-Allow-Origin", "*");
            h.set("Access-Control-Allow-Methods", "GET,POST,PUT,PATCH,DELETE,OPTIONS");
            h.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
            h.set("X-Content-Type-Options", "nosniff");
            h.set("X-Frame-Options", "SAMEORIGIN");
            h.set("Referrer-Policy", "strict-origin-when-cross-origin");
            if (ex.getRequestURI().getPath().startsWith("/api")) h.set("Cache-Control", "no-store");

            String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);
            if ("OPTIONS".equals(method)) {
                res.noContent();
                return;
            }

            String path = ex.getRequestURI().getPath();
            if (path.startsWith("/uploads/")) {
                serveUpload(ex, res, path);
                return;
            }

            byte[] body = readBody(ex);
            Req req = new Req(ex, body);
            req.setUser(Auth.optionalUser(req));

            if (!router.dispatch(req, res)) {
                res.json(404, Map.of("message", "接口不存在", "path", path));
            }
        } catch (ApiException e) {
            sendError(res, e.status, e.getMessage());
        } catch (JsonSyntaxException e) {
            sendError(res, 400, "请求参数格式不正确");
        } catch (BodyTooLargeException e) {
            sendError(res, 413, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace(System.err);
            sendError(res, 500, "服务器内部错误");
        } finally {
            try { Db.closeThreadConn(); } catch (Exception ignored) { }
            ex.close();
        }
    }

    private static void sendError(Res res, int status, String message) {
        if (res == null || res.isSent()) return;
        res.error(status, message);
    }

    private static final class BodyTooLargeException extends Exception {
        BodyTooLargeException(String msg) { super(msg); }
    }

    private static byte[] readBody(HttpExchange ex) throws IOException, BodyTooLargeException {
        String ct = ex.getRequestHeaders().getFirst("Content-Type");
        boolean multipart = ct != null && ct.toLowerCase(Locale.ROOT).startsWith("multipart/form-data");
        int limit = multipart ? MAX_UPLOAD_BODY : MAX_JSON_BODY;
        String cl = ex.getRequestHeaders().getFirst("Content-Length");
        if (cl != null) {
            try {
                if (Long.parseLong(cl) > limit) throw new BodyTooLargeException(multipart ? "上传内容过大" : "请求体过大");
            } catch (NumberFormatException ignored) { }
        }
        try (InputStream in = ex.getRequestBody(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (out.size() + n > limit) throw new BodyTooLargeException(multipart ? "上传内容过大" : "请求体过大");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static void serveUpload(HttpExchange ex, Res res, String path) throws IOException {
        String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            res.error(405, "method not allowed");
            return;
        }
        String rawRel = path.substring("/uploads/".length());
        String rel;
        try {
            rel = java.net.URLDecoder.decode(rawRel, StandardCharsets.UTF_8);
        } catch (Exception e) {
            rel = rawRel;
        }
        Path base = Config.UPLOAD_DIR.toAbsolutePath().normalize();
        Path file = base.resolve(rel).normalize();
        if (!file.startsWith(base) || !Files.isRegularFile(file)) {
            res.json(404, Map.of("message", "接口不存在", "path", path));
            return;
        }
        String contentType = contentType(file.getFileName().toString());
        byte[] bytes = Files.readAllBytes(file);
        res.setHeader("Cache-Control", "public, max-age=604800");
        res.bytes(200, bytes, contentType);
    }

    private static String contentType(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".svg")) return "image/svg+xml";
        return "application/octet-stream";
    }
}