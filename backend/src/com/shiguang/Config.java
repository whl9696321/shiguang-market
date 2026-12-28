package com.shiguang;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** 全局配置：全部可通过 -D 系统属性或环境变量覆盖，默认适配本地开发目录。 */
public final class Config {
    private Config() {}

    public static final Path PROJECT_ROOT;
    public static final Path DB_FILE;
    public static final Path UPLOAD_DIR;
    public static final Path ASM_EXE;
    public static final int PORT;
    public static final String PY_URL;
    public static final String JAVA_URL;
    public static final String JWT_SECRET;
    public static final int PAYMENT_TTL_SECONDS;
    public static final String PUBLIC_BASE_URL;

    static {
        PROJECT_ROOT = resolveProjectRoot();
        PORT = parseInt(firstNonBlank(System.getProperty("sg.port"), System.getenv("PORT")), 3000, 1, 65535);
        DB_FILE = resolvePath("sg.db", "SG_DB_FILE", localCandidate("data/market.db", "backend/data/market.db"));
        UPLOAD_DIR = resolvePath("sg.upload", "SG_UPLOAD_DIR", localCandidate("uploads", "backend/uploads"));
        ASM_EXE = resolvePath("sg.asm", "ASM_EXE", PROJECT_ROOT.resolve("asm").resolve("verify.exe"));
        PY_URL = trimTrailingSlash(firstNonBlank(System.getProperty("sg.pyUrl"), System.getenv("PY_URL"), "http://127.0.0.1:8001"));
        JAVA_URL = trimTrailingSlash(firstNonBlank(System.getProperty("sg.javaUrl"), System.getenv("JAVA_URL"), "http://127.0.0.1:8002"));
        JWT_SECRET = firstNonBlank(System.getProperty("sg.jwtSecret"), System.getenv("JWT_SECRET"), "shiguang-market-dev-secret-2026");
        PAYMENT_TTL_SECONDS = parseInt(firstNonBlank(System.getProperty("sg.paymentTtl"), System.getenv("SG_PAYMENT_TTL_SECONDS")), 300, 1, 86400);
        PUBLIC_BASE_URL = trimTrailingSlash(firstNonBlank(System.getProperty("sg.publicBaseUrl"), System.getenv("SG_PUBLIC_BASE_URL"), "http://127.0.0.1:4173"));
    }

    private static Path resolveProjectRoot() {
        String prop = System.getProperty("sg.root");
        if (prop != null && !prop.isBlank()) return Paths.get(prop).toAbsolutePath().normalize();
        String env = System.getenv("SG_PROJECT_ROOT");
        if (env != null && !env.isBlank()) return Paths.get(env).toAbsolutePath().normalize();
        Path p = Paths.get("").toAbsolutePath().normalize();
        for (int i = 0; i < 5 && p != null; i++) {
            if (Files.isDirectory(p.resolve("backend")) && Files.isDirectory(p.resolve("frontend"))) return p;
            if (p.getFileName() != null && "backend".equals(p.getFileName().toString()) && Files.isDirectory(p.resolve("src"))) {
                return p.getParent() == null ? p : p.getParent();
            }
            p = p.getParent();
        }
        Path cwd = Paths.get("").toAbsolutePath().normalize();
        if (cwd.getFileName() != null && "backend".equals(cwd.getFileName().toString()) && cwd.getParent() != null) {
            return cwd.getParent();
        }
        return cwd;
    }

    private static Path localCandidate(String... relatives) {
        for (String rel : relatives) {
            Path p = PROJECT_ROOT.resolve(rel).normalize();
            if (Files.exists(p)) return p;
        }
        return PROJECT_ROOT.resolve(relatives[0]).normalize();
    }

    private static Path resolvePath(String propName, String envName, Path fallback) {
        String prop = System.getProperty(propName);
        if (prop != null && !prop.isBlank()) return Paths.get(prop).toAbsolutePath().normalize();
        String env = System.getenv(envName);
        if (env != null && !env.isBlank()) return Paths.get(env).toAbsolutePath().normalize();
        return fallback.toAbsolutePath().normalize();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }

    private static String trimTrailingSlash(String s) {
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static int parseInt(String s, int def, int min, int max) {
        try {
            int n = Integer.parseInt(s.trim());
            if (n >= min && n <= max) return n;
        } catch (Exception ignored) {
            // fall through
        }
        return def;
    }
}