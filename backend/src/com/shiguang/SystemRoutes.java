package com.shiguang;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 系统接口：健康检查、分类、辅助服务状态、x86-64 汇编校验码/信用分、看板概览。
 * 行为对齐旧 Node 实现（.run/legacy-node-backend-src/routes/system.js），HTTP 调用统一走 java.net.http.HttpClient。
 */
public final class SystemRoutes {
    private SystemRoutes() {}

    private static final long ASM_TIMEOUT_MS = 5000L;
    private static final long MAX_PRICE_YUAN = 10_000_000L;
    private static final long MAX_COUNT = 1_000_000L;
    private static final long MAX_CENTS = 4_294_967_295L;
    private static final int HTTP_PING_TIMEOUT_MS = 1500;
    private static final int DASHBOARD_JAVA_TIMEOUT_MS = 2500;

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(HTTP_PING_TIMEOUT_MS))
            .build();

    public static void register(Router router) {
        router.get("/api/health", SystemRoutes::health);
        router.get("/api/categories", SystemRoutes::categories);
        router.get("/api/services/status", SystemRoutes::servicesStatus);
        router.get("/api/asm/verify", SystemRoutes::asmVerify);
        router.get("/api/asm/credit", SystemRoutes::asmCredit);
        router.get("/api/dashboard/overview", SystemRoutes::dashboardOverview);
    }

    /* ---------------- 健康检查 ---------------- */

    private static void health(Req req, Res res) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("service", "shiguang-java-backend");
        body.put("time", Instant.now().toString());
        res.ok(body);
    }

    /* ---------------- 分类列表 ---------------- */

    private static void categories(Req req, Res res) {
        List<Map<String, Object>> list = Db.query("SELECT * FROM categories ORDER BY sort, id");
        res.ok(Map.of("list", list));
    }

    /* ---------------- 辅助服务状态 ---------------- */

    private static void servicesStatus(Req req, Res res) {
        boolean pyUp = ping(Config.PY_URL + "/health");
        boolean javaUp = ping(Config.JAVA_URL + "/health");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("backend", "online");
        body.put("python", pyUp ? "online" : "offline");
        body.put("java", javaUp ? "online" : "offline");
        body.put("asm", Files.exists(Config.ASM_EXE) ? "ready" : "missing");
        res.ok(body);
    }

    /** 健康探测：1500ms 超时，任何异常/非 2xx 都视为离线。 */
    private static boolean ping(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(HTTP_PING_TIMEOUT_MS))
                    .GET()
                    .build();
            HttpResponse<String> r = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            return r.statusCode() >= 200 && r.statusCode() < 300;
        } catch (Exception e) {
            return false;
        }
    }

    /* ---------------- 汇编调用 ---------------- */

    /** 汇编执行结果：status=200 表示成功携带 data，否则携带 message/detail/raw。 */
    private static final class AsmResult {
        int status = 200;
        String message;
        String detail;
        String raw;
        JsonObject data;
    }

    private static AsmResult execAsm(List<String> args) {
        AsmResult result = new AsmResult();
        if (!Files.exists(Config.ASM_EXE)) {
            result.status = 500;
            result.message = "汇编校验程序尚未编译，请先运行 asm/build.ps1";
            return result;
        }

        Process process;
        try {
            ProcessBuilder pb = new ProcessBuilder(args);
            pb.redirectErrorStream(false);
            process = pb.start();
        } catch (Exception e) {
            result.status = 500;
            result.message = "汇编校验程序执行异常";
            result.detail = String.valueOf(e.getMessage());
            return result;
        }

        boolean finished;
        try {
            finished = process.waitFor(ASM_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            finished = false;
        }
        if (!finished) {
            process.destroyForcibly();
            result.status = 500;
            result.message = "汇编校验程序执行异常";
            result.detail = "执行超时（" + ASM_TIMEOUT_MS + "ms）";
            return result;
        }

        String stdout = readAll(process.getInputStream());
        String stderr = readAll(process.getErrorStream());
        int exitCode = process.exitValue();

        if (exitCode != 0) {
            result.status = 500;
            result.message = "校验码程序执行失败";
            result.detail = stderr == null ? "" : stderr.trim();
            return result;
        }

        String lastLine = lastNonEmptyLine(stdout);
        JsonObject data;
        try {
            data = Json.parseObject(lastLine);
        } catch (Exception e) {
            result.status = 500;
            result.message = "校验码输出解析失败";
            result.raw = stdout == null ? "" : stdout;
            return result;
        }
        result.data = data;
        return result;
    }

    private static String readAll(InputStream in) {
        try (InputStream input = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = input.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static String lastNonEmptyLine(String text) {
        if (text == null) return "";
        String[] lines = text.split("\r?\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (!line.isEmpty()) return line;
        }
        return "";
    }

    private static void sendAsmError(Res res, AsmResult r) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", r.message);
        if (r.detail != null && !r.detail.isEmpty()) body.put("detail", r.detail);
        if (r.raw != null && !r.raw.isEmpty()) body.put("raw", r.raw);
        res.json(r.status, body);
    }

    /* GET /api/asm/verify?price= */
    private static void asmVerify(Req req, Res res) {
        String rawPrice = req.query("price", "");
        double price;
        try {
            price = Double.parseDouble(rawPrice.trim());
        } catch (Exception e) {
            throw ApiException.badRequest("price 不合法");
        }
        if (!Double.isFinite(price) || price <= 0) {
            throw ApiException.badRequest("price 不合法");
        }
        if (price > MAX_PRICE_YUAN) {
            throw ApiException.badRequest("price 不能超过 " + MAX_PRICE_YUAN + " 元");
        }

        long cents = Math.round(price * 100);
        if (cents < 0 || cents > MAX_CENTS) {
            throw ApiException.badRequest("price 超出可计算范围");
        }

        AsmResult r = execAsm(List.of(Config.ASM_EXE.toString(), String.valueOf(cents)));
        if (r.status != 200) {
            sendAsmError(res, r);
            return;
        }

        String code = Json.str(r.data, "code", null);
        if (code == null) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("message", "校验码输出解析失败");
            body.put("raw", Json.stringify(r.data));
            res.json(500, body);
            return;
        }

        Db.update("INSERT INTO verify_logs (price, code) VALUES (?, ?)", price, code);

        Map<String, Object> body = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : r.data.entrySet()) {
            body.put(e.getKey(), unwrap(e.getValue()));
        }
        body.put("price", price);
        body.put("engineLabel", "x86-64 原生汇编 (asm/verify.exe)");
        res.ok(body);
    }

    /* GET /api/asm/credit?completed=&cancelled=&listed= */
    private static void asmCredit(Req req, Res res) {
        long completed = parseCount(req.query("completed", ""), "completed");
        long cancelled = parseCount(req.query("cancelled", ""), "cancelled");
        long listed = parseCount(req.query("listed", ""), "listed");

        AsmResult r = execAsm(List.of(Config.ASM_EXE.toString(), "--credit",
                String.valueOf(completed), String.valueOf(cancelled), String.valueOf(listed)));
        if (r.status != 200) {
            sendAsmError(res, r);
            return;
        }

        Long credit = Json.optLong(r.data, "credit");
        if (credit == null || credit < 0) {
            res.error(500, "信用分计算结果异常");
            return;
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("engine", "x86-64-asm");
        body.put("credit", credit);
        body.put("completed", completed);
        body.put("cancelled", cancelled);
        body.put("listed", listed);
        res.ok(body);
    }

    private static long parseCount(String value, String label) {
        long n;
        try {
            n = Long.parseLong(value.trim());
        } catch (Exception e) {
            throw ApiException.badRequest(label + " 需为 0 ~ " + MAX_COUNT + " 的非负整数");
        }
        if (n < 0 || n > MAX_COUNT) {
            throw ApiException.badRequest(label + " 需为 0 ~ " + MAX_COUNT + " 的非负整数");
        }
        return n;
    }

    private static Object unwrap(JsonElement el) {
        if (el == null || el.isJsonNull()) return null;
        if (el.isJsonPrimitive()) {
            if (el.getAsJsonPrimitive().isBoolean()) return el.getAsBoolean();
            if (el.getAsJsonPrimitive().isNumber()) return el.getAsNumber();
            return el.getAsString();
        }
        return el;
    }

    /* ---------------- 看板概览 ---------------- */

    private static void dashboardOverview(Req req, Res res) {
        Map<String, Object> local = new LinkedHashMap<>();
        local.put("users", Db.count("SELECT COUNT(*) AS c FROM users"));
        local.put("products", Db.count("SELECT COUNT(*) AS c FROM products"));
        local.put("onSale", Db.count("SELECT COUNT(*) AS c FROM products WHERE status = 'on_sale'"));
        local.put("orders", Db.count("SELECT COUNT(*) AS c FROM orders"));
        local.put("completedOrders", Db.count("SELECT COUNT(*) AS c FROM orders WHERE status = 'completed'"));
        Map<String, Object> gmvRow = Db.one("SELECT COALESCE(SUM(price), 0) AS s FROM orders WHERE status = 'completed'");
        local.put("gmv", gmvRow == null ? 0 : gmvRow.get("s"));
        local.put("favorites", Db.count("SELECT COUNT(*) AS c FROM favorites"));
        local.put("messages", Db.count("SELECT COUNT(*) AS c FROM messages"));
        local.put("verifyCalls", Db.count("SELECT COUNT(*) AS c FROM verify_logs"));
        local.put("pendingPayments", Db.count("SELECT COUNT(*) AS c FROM payments WHERE status = 'pending'"));

        Object java = fetchJavaOverview();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("local", local);
        body.put("java", java);
        body.put("generatedAt", LocalDateTime.now().format(FMT.withLocale(Locale.CHINA)));
        res.ok(body);
    }

    /** 请求 Java 统计服务概览；不可达/超时/解析失败一律返回 null，不影响本地统计。 */
    private static Object fetchJavaOverview() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(Config.JAVA_URL + "/stats/overview"))
                    .timeout(Duration.ofMillis(DASHBOARD_JAVA_TIMEOUT_MS))
                    .GET()
                    .build();
            HttpResponse<String> r = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() < 200 || r.statusCode() >= 300) return null;
            return Json.parseObject(r.body());
        } catch (Exception e) {
            return null;
        }
    }
}
