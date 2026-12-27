import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * 拾光集市 · Java 统计服务（默认端口 8002，可用 -Dport= 覆盖）
 * 纯 JDK HttpServer + sqlite-jdbc 直连 SQLite（优先只读模式），对外提供：
 *   GET  /health             健康检查
 *   GET  /stats/overview     看板数据：总量 / 成交率 / 分类分布 / 近 7 日订单 / 价格区间 / 卖家信用榜
 *   GET  /stats/credit       按 completed / cancelled / listed 计算信用分（与汇编 credit_score 同口径）
 * 接口响应字段与旧版保持向后兼容；除 /stats/credit 为增量新增外，不改动既有字段。
 */
public class StatsServer {
    static final int PORT = Integer.parseInt(System.getProperty("port", "8002"));
    static String dbPath;

    public static void main(String[] args) {
        try {
            dbPath = resolveDb();
            Class.forName("org.sqlite.JDBC");
            if (!new File(dbPath).isFile()) {
                System.err.println("[shiguang-java-service] 数据库文件不存在: " + dbPath);
                System.exit(2);
            }
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
            server.createContext("/", StatsServer::dispatch);
            server.setExecutor(Executors.newFixedThreadPool(4));
            server.start();
            System.out.println("[shiguang-java-service] http://127.0.0.1:" + PORT + "  db=" + dbPath);
        } catch (Throwable t) {
            System.err.println("[shiguang-java-service] 启动失败: " + t.getMessage());
            t.printStackTrace(System.err);
            System.exit(1);
        }
    }

    /**
     * 数据库路径解析优先级：-Ddb.path= > 环境变量 SG_DB_FILE > 候选相对路径 > 默认兜底路径。
     */
    static String resolveDb() {
        String prop = System.getProperty("db.path", "");
        if (!prop.isEmpty()) return new File(prop).getAbsolutePath();
        String env = System.getenv("SG_DB_FILE");
        if (env != null && !env.isEmpty()) return new File(env).getAbsolutePath();
        String[] candidates = {"backend/data/market.db", "../backend/data/market.db", "data/market.db"};
        for (String c : candidates) {
            File f = new File(c);
            if (f.isFile()) return f.getAbsolutePath();
        }
        return new File("../backend/data/market.db").getAbsolutePath();
    }

    /**
     * 优先以只读 URI 模式打开 SQLite；若驱动/路径不支持则回退普通连接。
     */
    static Connection openConnection() throws Exception {
        String abs = new File(dbPath).getAbsolutePath().replace('\\', '/');
        try {
            return DriverManager.getConnection("jdbc:sqlite:file:" + abs + "?mode=ro");
        } catch (Exception roFail) {
            return DriverManager.getConnection("jdbc:sqlite:" + dbPath);
        }
    }

    static void dispatch(HttpExchange ex) {
        try {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            if ("OPTIONS".equals(method)) {
                respondOptions(ex);
                return;
            }
            if (!"GET".equals(method)) {
                respond(ex, 405, "{\"ok\":false,\"message\":\"method not allowed\"}");
                ex.getResponseHeaders().set("Allow", "GET, OPTIONS");
                return;
            }
            switch (path) {
                case "/health":
                    respond(ex, 200, "{\"ok\":true,\"service\":\"shiguang-java-service\",\"jdk\":\""
                            + esc(System.getProperty("java.version")) + "\"}");
                    break;
                case "/stats/overview":
                    try {
                        respond(ex, 200, buildOverview());
                    } catch (Exception e) {
                        respond(ex, 500, "{\"ok\":false,\"message\":\"" + esc(String.valueOf(e)) + "\"}");
                    }
                    break;
                case "/stats/credit":
                    handleCredit(ex);
                    break;
                default:
                    respond(ex, 404, "{\"ok\":false,\"message\":\"not found\"}");
            }
        } catch (Exception e) {
            try {
                respond(ex, 500, "{\"ok\":false,\"message\":\"" + esc(String.valueOf(e)) + "\"}");
            } catch (IOException ignored) {
                // 响应已写出，忽略
            }
        } finally {
            ex.close();
        }
    }

    /** 增量接口：GET /stats/credit?completed=&cancelled=&listed=，口径与汇编 credit_score 一致。 */
    static void handleCredit(HttpExchange ex) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getQuery());
        int completed = parseIntOrZero(q.get("completed"));
        int cancelled = parseIntOrZero(q.get("cancelled"));
        int listed = parseIntOrZero(q.get("listed"));
        if (completed < 0 || cancelled < 0 || listed < 0) {
            respond(ex, 400, "{\"ok\":false,\"message\":\"参数 completed/cancelled/listed 不能为负数\"}");
            return;
        }
        int score = Math.max(0, Math.min(150, 100 + completed * 5 - cancelled * 3 + listed));
        String body = "{\"ok\":true,\"completed\":" + completed
                + ",\"cancelled\":" + cancelled
                + ",\"listed\":" + listed
                + ",\"credit\":" + score + "}";
        respond(ex, 200, body);
    }

    static Map<String, String> parseQuery(String query) {
        Map<String, String> map = new LinkedHashMap<>();
        if (query == null || query.isEmpty()) return map;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0) map.put(pair, "");
            else map.put(pair.substring(0, eq), pair.substring(eq + 1));
        }
        return map;
    }

    static int parseIntOrZero(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String buildOverview() throws Exception {
        try (Connection c = openConnection()) {
            // 总量指标：合并为 1 条聚合查询，减少数据库往返
            long users, products, onSale, orders, completed, cancelled, pending;
            long totalViews, favorites, messages;
            double gmv;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT " +
                    "(SELECT COUNT(*) FROM users), " +
                    "(SELECT COUNT(*) FROM products), " +
                    "(SELECT COUNT(*) FROM products WHERE status='on_sale'), " +
                    "(SELECT COUNT(*) FROM orders), " +
                    "(SELECT COUNT(*) FROM orders WHERE status='completed'), " +
                    "(SELECT COUNT(*) FROM orders WHERE status='cancelled'), " +
                    "(SELECT COUNT(*) FROM orders WHERE status='pending'), " +
                    "(SELECT COALESCE(SUM(price),0) FROM orders WHERE status='completed'), " +
                    "(SELECT COALESCE(SUM(views),0) FROM products), " +
                    "(SELECT COUNT(*) FROM favorites), " +
                    "(SELECT COUNT(*) FROM messages)")) {
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    users = rs.getLong(1);
                    products = rs.getLong(2);
                    onSale = rs.getLong(3);
                    orders = rs.getLong(4);
                    completed = rs.getLong(5);
                    cancelled = rs.getLong(6);
                    pending = rs.getLong(7);
                    gmv = rs.getDouble(8);
                    totalViews = rs.getLong(9);
                    favorites = rs.getLong(10);
                    messages = rs.getLong(11);

                }
            }
            double avgPrice = completed > 0 ? gmv / completed : 0;
            double completionRate = orders > 0 ? (completed * 100.0 / orders) : 0;

            // 分类分布（含成交 GMV）：1 条 GROUP BY 查询，按 total DESC
            StringBuilder cats = new StringBuilder("[");
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT c.name AS name, COUNT(p.id) AS total, " +
                    "COALESCE(SUM(CASE WHEN p.status='sold' THEN 1 ELSE 0 END),0) AS sold, " +
                    "COALESCE((SELECT SUM(o.price) FROM orders o JOIN products p2 ON p2.id=o.product_id " +
                    "          WHERE p2.category_id=c.id AND o.status='completed'),0) AS gmv " +
                    "FROM categories c LEFT JOIN products p ON p.category_id=c.id " +
                    "GROUP BY c.id ORDER BY total DESC")) {
                boolean first = true;
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        if (!first) cats.append(',');
                        first = false;
                        cats.append("{\"name\":\"").append(esc(rs.getString("name")))
                            .append("\",\"count\":").append(rs.getLong("total"))
                            .append(",\"sold\":").append(rs.getLong("sold"))
                            .append(",\"gmv\":").append(Math.round(rs.getDouble("gmv")))
                            .append('}');
                    }
                }
            }
            cats.append(']');

            // 近 7 日订单：1 条 GROUP BY + 日期区间参数，再按固定顺序补齐无成交日期
            DateTimeFormatter md = DateTimeFormatter.ofPattern("MM-dd");
            Map<String, long[]> dailyMap = new LinkedHashMap<>();
            LocalDate today = LocalDate.now();
            LocalDate start = today.minusDays(6);
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT substr(created_at,1,10) AS d, COUNT(*) AS c, COALESCE(SUM(price),0) AS s " +
                    "FROM orders WHERE substr(created_at,1,10) BETWEEN ? AND ? GROUP BY d")) {
                ps.setString(1, start.toString());
                ps.setString(2, today.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        dailyMap.put(rs.getString("d"), new long[]{rs.getLong("c"), Math.round(rs.getDouble("s"))});
                    }
                }
            }
            StringBuilder daily = new StringBuilder("[");
            for (int i = 6; i >= 0; i--) {
                LocalDate d = today.minusDays(i);
                long[] row = dailyMap.get(d.toString());
                long cnt = row == null ? 0 : row[0];
                long sum = row == null ? 0 : row[1];
                if (i != 6) daily.append(',');
                daily.append("{\"date\":\"").append(d.format(md)).append("\",\"orders\":").append(cnt)
                     .append(",\"gmv\":").append(sum).append('}');
            }
            daily.append(']');

            // 价格区间：1 条 CASE GROUP BY 查询，按固定区间顺序输出
            String[] labels = {"0-50", "50-200", "200-500", "500-1000", "1000+"};
            Map<String, Long> bandCount = new LinkedHashMap<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT CASE WHEN price < 50 THEN '0-50' WHEN price < 200 THEN '50-200' " +
                    "WHEN price < 500 THEN '200-500' WHEN price < 1000 THEN '500-1000' " +
                    "ELSE '1000+' END AS band, COUNT(*) AS c FROM products GROUP BY band")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) bandCount.put(rs.getString("band"), rs.getLong("c"));
                }
            }
            StringBuilder bands = new StringBuilder("[");
            for (int i = 0; i < labels.length; i++) {
                if (i > 0) bands.append(',');
                bands.append("{\"band\":\"").append(labels[i])
                     .append("\",\"count\":").append(bandCount.getOrDefault(labels[i], 0L)).append('}');
            }
            bands.append(']');

            // 卖家信用榜：仅统计 listed>0，按分数降序取前 5
            List<long[]> creditRows = new ArrayList<>();
            List<String> names = new ArrayList<>();
            List<String> unames = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT u.username AS uname, u.nickname AS nickname, " +
                    "(SELECT COUNT(*) FROM products p WHERE p.user_id=u.id) AS listed, " +
                    "(SELECT COUNT(*) FROM orders o WHERE o.seller_id=u.id AND o.status='completed') AS completed, " +
                    "(SELECT COUNT(*) FROM orders o WHERE o.seller_id=u.id AND o.status='cancelled') AS cancelled " +
                    "FROM users u")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long listed = rs.getLong("listed");
                        if (listed <= 0) continue;
                        long completedS = rs.getLong("completed");
                        long cancelledS = rs.getLong("cancelled");
                        long score = Math.max(0, Math.min(150, 100 + completedS * 5 + listed - cancelledS * 3));
                        creditRows.add(new long[]{score, completedS, cancelledS, listed});
                        names.add(rs.getString("nickname"));
                        unames.add(rs.getString("uname"));
                    }
                }
            }
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < creditRows.size(); i++) order.add(i);
            order.sort(Comparator.comparingLong((Integer i) -> creditRows.get(i)[0]).reversed());
            StringBuilder credit = new StringBuilder("[");
            for (int k = 0; k < Math.min(5, order.size()); k++) {
                int i = order.get(k);
                long[] r = creditRows.get(i);
                if (k > 0) credit.append(',');
                credit.append("{\"nickname\":\"").append(esc(names.get(i))).append("\",\"username\":\"").append(esc(unames.get(i)))
                      .append("\",\"credit\":").append(r[0]).append(",\"completed\":").append(r[1])
                      .append(",\"cancelled\":").append(r[2]).append(",\"listed\":").append(r[3]).append('}');
            }
            credit.append(']');

            return "{" +
                    "\"service\":\"shiguang-java-service\"," +
                    "\"totals\":{" +
                        "\"users\":" + users + ",\"products\":" + products + ",\"onSale\":" + onSale +
                        ",\"orders\":" + orders + ",\"completed\":" + completed + ",\"cancelled\":" + cancelled +
                        ",\"pending\":" + pending + ",\"gmv\":" + Math.round(gmv) + ",\"avgPrice\":" + Math.round(avgPrice) +
                        ",\"completionRate\":" + String.format(Locale.ROOT, "%.1f", completionRate) + ",\"totalViews\":" + totalViews +
                        ",\"favorites\":" + favorites + ",\"messages\":" + messages + "}," +
                    "\"categories\":" + cats + ",\"daily\":" + daily + ",\"priceBands\":" + bands + "," +
                    "\"creditTop\":" + credit + "}";
        }
    }

    /** JSON 字符串转义：补齐反斜杠、引号与控制字符（\n \r \t \b \f 及其余 C0 控制符）。 */
    static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '\\': sb.append("\\\\"); break;
                case '"':  sb.append("\\\""); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (ch < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
            }
        }
        return sb.toString();
    }

    static void respondOptions(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, OPTIONS");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "*");
        ex.sendResponseHeaders(204, -1);
        OutputStream os = ex.getResponseBody();
        os.close();
    }

    static void respond(HttpExchange ex, int code, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
