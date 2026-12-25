import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * 拾光集市 · Java 统计服务（端口 8002）
 * 纯 JDK HttpServer + sqlite-jdbc 直连 SQLite（只读），对外提供：
 *   GET /health             健康检查
 *   GET /stats/overview     看板数据：总量 / 成交率 / 分类分布 / 近 7 日订单 / 价格区间 / 卖家信用榜
 */
public class StatsServer {
    static final int PORT = Integer.parseInt(System.getProperty("port", "8002"));
    static String dbPath;

    public static void main(String[] args) throws Exception {
        dbPath = resolveDb();
        Class.forName("org.sqlite.JDBC");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        server.createContext("/health", ex -> respond(ex, 200,
                "{\"ok\":true,\"service\":\"shiguang-java-service\",\"jdk\":\"" + System.getProperty("java.version") + "\"}"));
        server.createContext("/stats/overview", ex -> {
            try {
                respond(ex, 200, buildOverview());
            } catch (Exception e) {
                respond(ex, 500, "{\"ok\":false,\"message\":\"" + esc(String.valueOf(e)) + "\"}");
            }
        });
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();
        System.out.println("[shiguang-java-service] http://127.0.0.1:" + PORT + "  db=" + dbPath);
    }

    static String resolveDb() {
        String p = System.getProperty("db.path", "");
        if (!p.isEmpty()) return p;
        String[] candidates = {"backend/data/market.db", "../backend/data/market.db", "data/market.db"};
        for (String c : candidates) {
            File f = new File(c);
            if (f.isFile()) return f.getAbsolutePath();
        }
        return new File("../backend/data/market.db").getAbsolutePath();
    }

    static Connection conn() throws Exception {
        return DriverManager.getConnection("jdbc:sqlite:" + dbPath);
    }

    static String buildOverview() throws Exception {
        try (Connection c = conn(); Statement st = c.createStatement()) {
            long users = one(st, "SELECT COUNT(*) FROM users");
            long products = one(st, "SELECT COUNT(*) FROM products");
            long onSale = one(st, "SELECT COUNT(*) FROM products WHERE status='on_sale'");
            long orders = one(st, "SELECT COUNT(*) FROM orders");
            long completed = one(st, "SELECT COUNT(*) FROM orders WHERE status='completed'");
            long cancelled = one(st, "SELECT COUNT(*) FROM orders WHERE status='cancelled'");
            long pending = one(st, "SELECT COUNT(*) FROM orders WHERE status='pending'");
            double gmv = oneD(st, "SELECT COALESCE(SUM(price),0) FROM orders WHERE status='completed'");
            double avgPrice = completed > 0 ? gmv / completed : 0;
            long totalViews = one(st, "SELECT COALESCE(SUM(views),0) FROM products");
            long favorites = one(st, "SELECT COUNT(*) FROM favorites");
            long messages = one(st, "SELECT COUNT(*) FROM messages");
            double completionRate = orders > 0 ? (completed * 100.0 / orders) : 0;

            // 分类分布
            Map<String, long[]> catMap = new LinkedHashMap<>();
            try (ResultSet rs = st.executeQuery(
                    "SELECT c.name AS name, COUNT(p.id) AS total, COALESCE(SUM(CASE WHEN p.status='sold' THEN 1 ELSE 0 END),0) AS sold " +
                    "FROM categories c LEFT JOIN products p ON p.category_id = c.id GROUP BY c.id ORDER BY total DESC")) {
                while (rs.next()) catMap.put(rs.getString("name"), new long[]{rs.getLong("total"), rs.getLong("sold")});
            }
            Map<String, Double> catGmv = new LinkedHashMap<>();
            try (ResultSet rs = st.executeQuery(
                    "SELECT c.name AS name, COALESCE(SUM(o.price),0) AS gmv FROM orders o " +
                    "JOIN products p ON p.id = o.product_id JOIN categories c ON c.id = p.category_id " +
                    "WHERE o.status='completed' GROUP BY c.id")) {
                while (rs.next()) catGmv.put(rs.getString("name"), rs.getDouble("gmv"));
            }

            StringBuilder cats = new StringBuilder("[");
            boolean first = true;
            for (Map.Entry<String, long[]> e : catMap.entrySet()) {
                if (!first) cats.append(',');
                first = false;
                cats.append("{\"name\":\"").append(esc(e.getKey()))
                    .append("\",\"count\":").append(e.getValue()[0])
                    .append(",\"sold\":").append(e.getValue()[1])
                    .append(",\"gmv\":").append(Math.round(catGmv.getOrDefault(e.getKey(), 0.0)))
                    .append('}');
            }
            cats.append(']');

            // 近 7 日订单（按创建日期）
            DateTimeFormatter md = DateTimeFormatter.ofPattern("MM-dd");
            StringBuilder daily = new StringBuilder("[");
            for (int i = 6; i >= 0; i--) {
                LocalDate d = LocalDate.now().minusDays(i);
                String ds = d.toString();
                long cnt = 0; double sum = 0;
                try (ResultSet rs = st.executeQuery(
                        "SELECT COUNT(*) AS c, COALESCE(SUM(price),0) AS s FROM orders WHERE substr(created_at,1,10)='" + ds + "'")) {
                    if (rs.next()) { cnt = rs.getLong("c"); sum = rs.getDouble("s"); }
                }
                if (i != 6) daily.append(',');
                daily.append("{\"date\":\"").append(d.format(md)).append("\",\"orders\":").append(cnt)
                     .append(",\"gmv\":").append(Math.round(sum)).append('}');
            }
            daily.append(']');

            // 价格区间分布
            List<String> bands = new ArrayList<>();
            String[] labels = {"0-50", "50-200", "200-500", "500-1000", "1000+"};
            String[] conds = {"price < 50", "price >= 50 AND price < 200", "price >= 200 AND price < 500",
                              "price >= 500 AND price < 1000", "price >= 1000"};
            for (int i = 0; i < labels.length; i++) {
                bands.add("{\"band\":\"" + labels[i] + "\",\"count\":" + one(st, "SELECT COUNT(*) FROM products WHERE " + conds[i]) + "}");
            }

            // 卖家信用榜
            List<long[]> creditRows = new ArrayList<>();
            List<String> names = new ArrayList<>();
            List<String> unames = new ArrayList<>();
            try (ResultSet rs = st.executeQuery(
                    "SELECT u.username AS uname, u.nickname AS nickname, " +
                    "(SELECT COUNT(*) FROM products p WHERE p.user_id=u.id) AS listed, " +
                    "(SELECT COUNT(*) FROM orders o WHERE o.seller_id=u.id AND o.status='completed') AS completed, " +
                    "(SELECT COUNT(*) FROM orders o WHERE o.seller_id=u.id AND o.status='cancelled') AS cancelled " +
                    "FROM users u")) {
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
                        ",\"completionRate\":" + String.format("%.1f", completionRate) + ",\"totalViews\":" + totalViews +
                        ",\"favorites\":" + favorites + ",\"messages\":" + messages + "}," +
                    "\"categories\":" + cats + ",\"daily\":" + daily + ",\"priceBands\":[" + String.join(",", bands) + "]," +
                    "\"creditTop\":" + credit + "}";
        }
    }

    static long one(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }

    static double oneD(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getDouble(1) : 0;
        }
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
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