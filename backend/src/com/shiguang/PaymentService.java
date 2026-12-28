package com.shiguang;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.client.j2se.MatrixToImageWriter;

import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 支付领域服务：模拟扫码支付的过期调度、订单/支付视图组装与二维码生成。
 *
 * <p>状态机（与 docs/java-backend-contract.md 一致）：
 * <ul>
 *   <li>payments: pending -> paid / expired / closed</li>
 *   <li>orders: pending_payment -> pending（已支付待收货）/ cancelled（超时或主动取消）；pending -> completed / cancelled</li>
 *   <li>products: on_sale -> reserved；reserved -> on_sale（超时/取消释放）/ sold（确认收货）</li>
 * </ul>
 */
public final class PaymentService {
    private PaymentService() {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long TTL_MS = Config.PAYMENT_TTL_SECONDS * 1000L;

    private static final Object SCHEDULER_LOCK = new Object();
    private static Thread schedulerThread;

    /** 订单视图 SQL：LEFT JOIN payments 补齐支付字段；旧种子订单无 payment 行时支付字段为 null。 */
    static final String ORDER_SQL = """
        SELECT o.id, o.product_id, o.buyer_id, o.seller_id, o.price, o.status,
               o.created_at, o.updated_at,
               p.title AS product_title, p.status AS product_status, p.theme_color,
               (SELECT url FROM product_images pi WHERE pi.product_id = p.id
                  ORDER BY pi.sort, pi.id LIMIT 1) AS cover,
               ub.nickname AS buyer_nickname, us.nickname AS seller_nickname,
               pa.provider AS pay_method, pa.provider AS payment_provider,
               pa.status AS payment_status, pa.qr_token AS payment_qr_token,
               pa.expires_at AS payment_expires_at, pa.paid_at AS payment_paid_at,
               pa.id AS payment_id, pa.amount AS payment_amount,
               pa.qr_content AS payment_qr_content, pa.created_at AS payment_created_at
        FROM orders o
        JOIN products p ON p.id = o.product_id
        JOIN users ub ON ub.id = o.buyer_id
        JOIN users us ON us.id = o.seller_id
        LEFT JOIN payments pa ON pa.order_id = o.id
        """;

    static final String PAYMENT_SQL = """
        SELECT pa.id, pa.order_id, pa.provider, pa.amount, pa.status, pa.qr_token,
               pa.qr_content, pa.expires_at, pa.paid_at, pa.created_at, pa.updated_at
        FROM payments pa
        """;

    private static final String PAYMENT_NOTICE = "演示环境 · 模拟支付，不会产生真实扣款";

    /* ---------------- 调度器 ---------------- */

    /** 启动守护单线程调度器；每 1 秒清理一次过期支付。重复调用幂等。 */
    public static void startScheduler() {
        synchronized (SCHEDULER_LOCK) {
            if (schedulerThread != null && schedulerThread.isAlive()) return;
            Thread t = new Thread(PaymentService::schedulerLoop, "shiguang-payment-scheduler");
            t.setDaemon(true);
            t.start();
            schedulerThread = t;
        }
    }

    /** 停止调度器并等待退出。 */
    public static void stopScheduler() {
        synchronized (SCHEDULER_LOCK) {
            if (schedulerThread != null) {
                schedulerThread.interrupt();
                try {
                    schedulerThread.join(2000);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                schedulerThread = null;
            }
        }
    }

    private static void schedulerLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                expireOverdue();
            } catch (Exception e) {
                System.err.println("[shiguang-payment] 过期清理异常: " + e.getMessage());
            }
            try {
                Thread.sleep(1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    /* ---------------- 过期清理 ---------------- */

    /**
     * 事务内把已超时的 pending 支付置 expired，对应 pending_payment 订单置 cancelled，
     * 对应 reserved 商品释放回 on_sale。幂等：只处理 status='pending' 的记录；
     * 商品释放带 status='reserved' 条件，避免影响已被别人预订的商品。
     */
    public static void expireOverdue() {
        final long now = System.currentTimeMillis();
        Db.txRun(c -> {
            List<Map<String, Object>> rows = Db.query(
                    "SELECT pa.id, pa.order_id, o.product_id FROM payments pa "
                            + "JOIN orders o ON o.id = pa.order_id "
                            + "WHERE pa.status = 'pending' AND pa.expires_at <= ?", now);
            for (Map<String, Object> row : rows) {
                long paymentId = asLong(row.get("id"));
                long orderId = asLong(row.get("order_id"));
                long productId = asLong(row.get("product_id"));

                Db.update("UPDATE payments SET status = 'expired', "
                        + "updated_at = datetime('now','localtime') WHERE id = ? AND status = 'pending'", paymentId);
                Db.update("UPDATE orders SET status = 'cancelled', "
                        + "updated_at = datetime('now','localtime') "
                        + "WHERE id = ? AND status = 'pending_payment'", orderId);
                Db.update("UPDATE products SET status = 'on_sale' "
                        + "WHERE id = ? AND status = 'reserved'", productId);
            }
        });
    }

    /* ---------------- 视图组装 ---------------- */

    /** 按订单 id 取 ORDER_VIEW；订单不存在返回 null。 */
    public static Map<String, Object> orderViewById(long orderId) {
        Map<String, Object> row = Db.one(ORDER_SQL + " WHERE o.id = ?", orderId);
        return row == null ? null : toOrderView(row);
    }

    /** 按订单 id 取 PAYMENT_VIEW；无支付记录返回 null。 */
    public static Map<String, Object> paymentViewByOrderId(long orderId) {
        Map<String, Object> row = Db.one(PAYMENT_SQL + " WHERE pa.order_id = ?", orderId);
        return row == null ? null : toPaymentView(row);
    }

    /** 按 qr_token 取 PAYMENT_VIEW；不存在返回 null。 */
    public static Map<String, Object> paymentViewByToken(String token) {
        Map<String, Object> row = Db.one(PAYMENT_SQL + " WHERE pa.qr_token = ?", token);
        return row == null ? null : toPaymentView(row);
    }

    /** 组装 ORDER_VIEW（含支付字段与 remaining_seconds）。 */
    public static Map<String, Object> toOrderView(Map<String, Object> row) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", row.get("id"));
        v.put("product_id", row.get("product_id"));
        v.put("buyer_id", row.get("buyer_id"));
        v.put("seller_id", row.get("seller_id"));
        v.put("price", row.get("price"));
        v.put("status", row.get("status"));
        v.put("created_at", row.get("created_at"));
        v.put("updated_at", row.get("updated_at"));

        v.put("product_title", row.get("product_title"));
        v.put("product_status", row.get("product_status"));
        v.put("theme_color", row.get("theme_color"));
        v.put("cover", row.get("cover"));
        v.put("buyer_nickname", row.get("buyer_nickname"));
        v.put("seller_nickname", row.get("seller_nickname"));

        String payMethod = str(row, "pay_method");
        v.put("pay_method", payMethod);
        v.put("payment_status", row.get("payment_status"));
        v.put("payment_provider", row.get("payment_provider"));
        v.put("payment_qr_token", row.get("payment_qr_token"));
        v.put("payment_expires_at", row.get("payment_expires_at"));
        v.put("payment_paid_at", row.get("payment_paid_at"));
        v.put("remaining_seconds", remainingSeconds(str(row, "payment_status"), asLong(row.get("payment_expires_at"))));
        return v;
    }

    /** 组装 PAYMENT_VIEW；仅 pending 状态生成二维码 data URL，其余 qr_data_url 为 null。 */
    public static Map<String, Object> toPaymentView(Map<String, Object> row) {
        String provider = str(row, "provider");
        String status = str(row, "status");
        Long expiresAt = asLong(row.get("expires_at"));
        boolean pending = "pending".equals(status);

        String qrDataUrl = null;
        if (pending) {
            // 二维码生成失败时抛出带明确信息的异常；订单列表等非支付详情接口不调用本方法，不会被拖崩。
            qrDataUrl = buildQrDataUrl(str(row, "qr_content"));
        }

        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", row.get("id"));
        v.put("order_id", row.get("order_id"));
        v.put("provider", provider);
        v.put("provider_name", providerName(provider));
        v.put("amount", row.get("amount"));
        v.put("status", status);
        v.put("qr_token", row.get("qr_token"));
        v.put("qr_content", row.get("qr_content"));
        v.put("qr_data_url", qrDataUrl);
        v.put("expires_at", expiresAt);
        v.put("remaining_seconds", pending ? remainingSeconds(status, expiresAt) : 0L);
        v.put("paid_at", row.get("paid_at"));
        v.put("created_at", row.get("created_at"));
        v.put("simulated", true);
        v.put("notice", PAYMENT_NOTICE);
        return v;
    }

    /** 支付方式中文名。 */
    public static String providerName(String provider) {
        if ("alipay".equals(provider)) return "支付宝";
        return "微信支付";
    }

    /** 生成 32 位随机 hex token（16 字节 SecureRandom）。 */
    public static String randomToken() {
        byte[] buf = new byte[16];
        RANDOM.nextBytes(buf);
        StringBuilder sb = new StringBuilder(32);
        for (byte b : buf) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    /**
     * 用 ZXing 把内容编码为 PNG 二维码并返回 data URL。
     * 失败时抛 RuntimeException，message 明确说明是二维码生成失败。
     */
    public static String buildQrDataUrl(String content) {
        try {
            Map<EncodeHintType, Object> hints = new HashMap<>();
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix matrix = new MultiFormatWriter()
                    .encode(content, BarcodeFormat.QR_CODE, 260, 260, hints);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            String b64 = Base64.getEncoder().encodeToString(out.toByteArray());
            return "data:image/png;base64," + b64;
        } catch (Exception e) {
            throw new RuntimeException("生成支付二维码失败: " + e.getMessage(), e);
        }
    }

    /** 二维码内容：PUBLIC_BASE_URL + "/pay/" + token。 */
    public static String buildQrContent(String token) {
        return Config.PUBLIC_BASE_URL + "/pay/" + token;
    }

    /** 支付时限（毫秒），供下单写 payments.expires_at 使用。 */
    public static long paymentTtlMillis() {
        return TTL_MS;
    }

    /* ---------------- 小工具 ---------------- */

    private static long remainingSeconds(String status, Long expiresAt) {
        if (!"pending".equals(status) || expiresAt == null) return 0L;
        long diff = expiresAt - System.currentTimeMillis();
        if (diff <= 0) return 0L;
        return (diff + 999L) / 1000L;
    }

    private static String str(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v == null ? null : String.valueOf(v);
    }

    private static Long asLong(Object v) {
        if (v == null) return null;
        if (v instanceof Number n) return n.longValue();
        try { return Long.parseLong(String.valueOf(v)); } catch (Exception e) { return null; }
    }
}
