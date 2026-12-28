package com.shiguang;

import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** SQLite 连接与查询工具：线程内复用连接，事务由 tx() 统一提交/回滚。 */
public final class Db {
    private Db() {}

    private static final ThreadLocal<Connection> TL = new ThreadLocal<>();
    private static final List<Connection> ALL = new CopyOnWriteArrayList<>();

    @FunctionalInterface
    public interface SqlFunction<T> {
        T apply(Connection conn) throws Exception;
    }

    @FunctionalInterface
    public interface SqlConsumer {
        void accept(Connection conn) throws Exception;
    }

    public static void init() throws Exception {
        Class.forName("org.sqlite.JDBC");
        Files.createDirectories(Config.DB_FILE.getParent());
        Files.createDirectories(Config.UPLOAD_DIR);
        try (Connection c = openRaw()) {
            try (Statement st = c.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA busy_timeout=5000");
                st.execute("PRAGMA foreign_keys=ON");
            }
            Schema.init(c);
        }
    }

    private static Connection openRaw() throws Exception {
        Connection c = DriverManager.getConnection("jdbc:sqlite:" + Config.DB_FILE);
        c.setAutoCommit(true);
        try (Statement st = c.createStatement()) {
            st.execute("PRAGMA busy_timeout=5000");
            st.execute("PRAGMA foreign_keys=ON");
        }
        return c;
    }

    public static Connection conn() {
        try {
            Connection c = TL.get();
            if (c == null || c.isClosed()) {
                c = openRaw();
                TL.set(c);
                ALL.add(c);
            }
            return c;
        } catch (Exception e) {
            throw new RuntimeException("数据库连接失败: " + e.getMessage(), e);
        }
    }

    public static void closeThreadConn() {
        Connection c = TL.get();
        if (c != null) {
            try { c.close(); } catch (Exception ignored) { }
            ALL.remove(c);
            TL.remove();
        }
    }

    public static void closeAll() {
        for (Connection c : new ArrayList<>(ALL)) {
            try { c.close(); } catch (Exception ignored) { }
        }
        ALL.clear();
        TL.remove();
    }

    /** 在事务中执行；异常回滚并原样抛出（ApiException 会被上层转成对应状态码）。 */
    public static <T> T tx(SqlFunction<T> fn) {
        Connection c = conn();
        boolean oldAuto = true;
        try {
            oldAuto = c.getAutoCommit();
            if (!oldAuto) return fn.apply(c);
            c.setAutoCommit(false);
            try {
                T result = fn.apply(c);
                c.commit();
                return result;
            } catch (Exception e) {
                try { c.rollback(); } catch (Exception ignored) { }
                if (e instanceof RuntimeException re) throw re;
                throw new RuntimeException(e);
            } finally {
                try { c.setAutoCommit(oldAuto); } catch (Exception ignored) { }
            }
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static void txRun(SqlConsumer fn) {
        tx(c -> { fn.accept(c); return null; });
    }

    public static List<Map<String, Object>> query(String sql, Object... params) {
        try (PreparedStatement ps = conn().prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int cols = md.getColumnCount();
                List<Map<String, Object>> list = new ArrayList<>();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= cols; i++) {
                        Object val = rs.getObject(i);
                        if (val instanceof Integer || val instanceof Short || val instanceof Byte) {
                            val = ((Number) val).longValue();
                        }
                        row.put(md.getColumnLabel(i), val);
                    }
                    list.add(row);
                }
                return list;
            }
        } catch (Exception e) {
            throw new RuntimeException("数据库查询失败: " + e.getMessage(), e);
        }
    }

    public static Map<String, Object> one(String sql, Object... params) {
        List<Map<String, Object>> list = query(sql, params);
        return list.isEmpty() ? null : list.get(0);
    }

    public static long update(String sql, Object... params) {
        try (PreparedStatement ps = conn().prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        } catch (Exception e) {
            throw new RuntimeException("数据库更新失败: " + e.getMessage(), e);
        }
    }

    /** 执行 INSERT 并返回 last_insert_rowid()（同一线程连接内安全）。 */
    public static long insert(String sql, Object... params) {
        update(sql, params);
        try (Statement st = conn().createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid() AS id")) {
            rs.next();
            return rs.getLong(1);
        } catch (Exception e) {
            throw new RuntimeException("读取新增主键失败: " + e.getMessage(), e);
        }
    }

    public static long count(String sql, Object... params) {
        Map<String, Object> row = one(sql, params);
        if (row == null) return 0;
        Object v = row.values().iterator().next();
        return v instanceof Number n ? n.longValue() : 0L;
    }

    private static void bind(PreparedStatement ps, Object... params) throws Exception {
        if (params == null) return;
        for (int i = 0; i < params.length; i++) {
            Object p = params[i];
            if (p == null) ps.setObject(i + 1, null);
            else if (p instanceof Long l) ps.setLong(i + 1, l);
            else if (p instanceof Integer n) ps.setInt(i + 1, n);
            else if (p instanceof Number n) ps.setDouble(i + 1, n.doubleValue());
            else if (p instanceof Boolean b) ps.setBoolean(i + 1, b);
            else ps.setString(i + 1, String.valueOf(p));
        }
    }
}