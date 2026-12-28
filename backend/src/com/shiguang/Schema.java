package com.shiguang;

import java.sql.Connection;
import java.sql.Statement;

/** 数据库表结构与索引：与旧版 SQLite 完全兼容，新增 payments 支付流水表。 */
public final class Schema {
    private Schema() {}

    public static final String TABLES = """
        CREATE TABLE IF NOT EXISTS users (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          username TEXT UNIQUE NOT NULL,
          password_hash TEXT NOT NULL,
          nickname TEXT NOT NULL,
          avatar TEXT DEFAULT '',
          campus TEXT DEFAULT '',
          bio TEXT DEFAULT '',
          created_at TEXT DEFAULT (datetime('now','localtime'))
        );

        CREATE TABLE IF NOT EXISTS categories (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          name TEXT NOT NULL,
          icon TEXT DEFAULT 'Goods',
          color TEXT DEFAULT '#4f9d69',
          sort INTEGER DEFAULT 0
        );

        CREATE TABLE IF NOT EXISTS products (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          user_id INTEGER NOT NULL REFERENCES users(id),
          category_id INTEGER NOT NULL REFERENCES categories(id),
          title TEXT NOT NULL,
          description TEXT DEFAULT '',
          price REAL NOT NULL,
          original_price REAL DEFAULT 0,
          cond TEXT DEFAULT '九成新',
          location TEXT DEFAULT '',
          theme_color TEXT DEFAULT '',
          status TEXT DEFAULT 'on_sale',
          views INTEGER DEFAULT 0,
          created_at TEXT DEFAULT (datetime('now','localtime'))
        );

        CREATE TABLE IF NOT EXISTS product_images (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
          url TEXT NOT NULL,
          sort INTEGER DEFAULT 0
        );

        CREATE TABLE IF NOT EXISTS favorites (
          user_id INTEGER NOT NULL,
          product_id INTEGER NOT NULL,
          created_at TEXT DEFAULT (datetime('now','localtime')),
          PRIMARY KEY (user_id, product_id)
        );

        CREATE TABLE IF NOT EXISTS messages (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          product_id INTEGER NOT NULL,
          user_id INTEGER NOT NULL,
          content TEXT NOT NULL,
          created_at TEXT DEFAULT (datetime('now','localtime'))
        );

        CREATE TABLE IF NOT EXISTS orders (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          product_id INTEGER NOT NULL,
          buyer_id INTEGER NOT NULL,
          seller_id INTEGER NOT NULL,
          price REAL NOT NULL,
          status TEXT DEFAULT 'pending',
          created_at TEXT DEFAULT (datetime('now','localtime')),
          updated_at TEXT DEFAULT (datetime('now','localtime'))
        );

        CREATE TABLE IF NOT EXISTS payments (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          order_id INTEGER NOT NULL UNIQUE,
          provider TEXT NOT NULL,
          amount REAL NOT NULL,
          status TEXT NOT NULL DEFAULT 'pending',
          qr_token TEXT NOT NULL UNIQUE,
          qr_content TEXT NOT NULL,
          expires_at INTEGER NOT NULL,
          paid_at TEXT,
          created_at TEXT DEFAULT (datetime('now','localtime')),
          updated_at TEXT DEFAULT (datetime('now','localtime'))
        );

        CREATE TABLE IF NOT EXISTS browse_logs (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          user_id INTEGER,
          product_id INTEGER NOT NULL,
          created_at TEXT DEFAULT (datetime('now','localtime'))
        );

        CREATE TABLE IF NOT EXISTS verify_logs (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          price REAL NOT NULL,
          code TEXT NOT NULL,
          created_at TEXT DEFAULT (datetime('now','localtime'))
        );
        """;

    public static final String INDEXES = """
        CREATE INDEX IF NOT EXISTS idx_products_category ON products(category_id);
        CREATE INDEX IF NOT EXISTS idx_products_status ON products(status);
        CREATE INDEX IF NOT EXISTS idx_products_user ON products(user_id);
        CREATE INDEX IF NOT EXISTS idx_products_created ON products(created_at);
        CREATE INDEX IF NOT EXISTS idx_products_status_created ON products(status, created_at);
        CREATE INDEX IF NOT EXISTS idx_product_images_product_sort ON product_images(product_id, sort);
        CREATE INDEX IF NOT EXISTS idx_favorites_product ON favorites(product_id);
        CREATE INDEX IF NOT EXISTS idx_messages_product ON messages(product_id);
        CREATE INDEX IF NOT EXISTS idx_orders_buyer ON orders(buyer_id);
        CREATE INDEX IF NOT EXISTS idx_orders_seller ON orders(seller_id);
        CREATE INDEX IF NOT EXISTS idx_orders_status ON orders(status);
        CREATE INDEX IF NOT EXISTS idx_orders_product ON orders(product_id);
        CREATE INDEX IF NOT EXISTS idx_payments_status_expires ON payments(status, expires_at);
        CREATE INDEX IF NOT EXISTS idx_payments_order ON payments(order_id);
        CREATE INDEX IF NOT EXISTS idx_browse_logs_user ON browse_logs(user_id);
        CREATE INDEX IF NOT EXISTS idx_verify_logs_created ON verify_logs(created_at);
        """;

    public static void init(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            for (String sql : TABLES.split(";")) {
                String s = sql.trim();
                if (!s.isEmpty()) st.execute(s);
            }
            for (String sql : INDEXES.split(";")) {
                String s = sql.trim();
                if (!s.isEmpty()) st.execute(s);
            }
        }
    }
}