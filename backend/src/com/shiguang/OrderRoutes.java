package com.shiguang;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 订单与模拟扫码支付路由：POST /api/orders、GET /api/orders、PATCH /api/orders/{id}、
 * GET /api/payments/{token}、POST /api/payments/{token}/mock-pay。
 */
public final class OrderRoutes {
    private OrderRoutes() {}

    public static void register(Router router) {
        router.post("/api/orders", OrderRoutes::createOrder);
        router.get("/api/orders", OrderRoutes::listOrders);
        router.patch("/api/orders/{id}", OrderRoutes::patchOrder);
        router.get("/api/payments/{token}", OrderRoutes::getPayment);
        router.post("/api/payments/{token}/mock-pay", OrderRoutes::mockPay);
    }

    /* ---------------- POST /api/orders ---------------- */

    private static void createOrder(Req req, Res res) {
        Auth.User user = req.requireUser();
        JsonObject body = req.json();

        Long productId = Json.optLong(body, "product_id");
        if (productId == null || productId <= 0) throw ApiException.badRequest("product_id 不合法");

        String payMethod = Json.str(body, "pay_method", "wechat");
        if (!"wechat".equals(payMethod) && !"alipay".equals(payMethod)) {
            throw ApiException.badRequest("pay_method 只能是 wechat 或 alipay");
        }

        Map<String, Object> product = Db.one("SELECT * FROM products WHERE id = ?", productId);
        if (product == null) throw ApiException.notFound("商品不存在");

        long sellerId = asLong(product.get("user_id"));
        if (sellerId == user.id) throw ApiException.badRequest("不能购买自己发布的商品");

        final long orderId = Db.<Long>tx(c -> {
            // 条件占位：仅 on_sale 可置 reserved，changes=0 说明已被别人抢先下单或已下架
            long locked = Db.update("UPDATE products SET status = 'reserved' "
                    + "WHERE id = ? AND status = 'on_sale'", productId);
            if (locked == 0) throw ApiException.conflict("手慢了，这件宝贝已经不在售了");

            Object price = product.get("price");
            long newOrderId = Db.insert(
                    "INSERT INTO orders (product_id, buyer_id, seller_id, price, status) "
                            + "VALUES (?, ?, ?, ?, 'pending_payment')",
                    productId, user.id, sellerId, price);

            String token = PaymentService.randomToken();
            String qrContent = PaymentService.buildQrContent(token);
            long expiresAt = System.currentTimeMillis() + PaymentService.paymentTtlMillis();
            Db.insert(
                    "INSERT INTO payments (order_id, provider, amount, status, qr_token, qr_content, expires_at) "
                            + "VALUES (?, ?, ?, 'pending', ?, ?, ?)",
                    newOrderId, payMethod, price, token, qrContent, expiresAt);
            return newOrderId;
        });

        Map<String, Object> order = PaymentService.orderViewById(orderId);
        Map<String, Object> payment = PaymentService.paymentViewByOrderId(orderId);
        res.json(201, Map.of("order", order, "payment", payment));
    }

    /* ---------------- GET /api/orders ---------------- */

    private static void listOrders(Req req, Res res) {
        PaymentService.expireOverdue();
        Auth.User user = req.requireUser();

        String role = "seller".equals(req.query("role")) ? "seller" : "buyer";
        String ownerColumn = "seller".equals(role) ? "o.seller_id" : "o.buyer_id";

        List<Map<String, Object>> rows = Db.query(
                PaymentService.ORDER_SQL + " WHERE " + ownerColumn + " = ? ORDER BY o.id DESC",
                user.id);

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) list.add(PaymentService.toOrderView(row));
        res.ok(Map.of("list", list, "role", role));
    }

    /* ---------------- PATCH /api/orders/{id} ---------------- */

    private static void patchOrder(Req req, Res res) {
        PaymentService.expireOverdue();
        Auth.User user = req.requireUser();

        long orderId = Req.toId(req.param("id"), "订单 id");
        String action = Json.str(req.json(), "action", "");
        if (!"complete".equals(action) && !"cancel".equals(action)) {
            throw ApiException.badRequest("action 只能是 complete 或 cancel");
        }

        Map<String, Object> order = Db.one("SELECT * FROM orders WHERE id = ?", orderId);
        if (order == null) throw ApiException.notFound("订单不存在");

        long buyerId = asLong(order.get("buyer_id"));
        long sellerId = asLong(order.get("seller_id"));
        if (buyerId != user.id && sellerId != user.id) {
            throw ApiException.forbidden("无权操作该订单");
        }

        String status = String.valueOf(order.get("status"));
        if ("complete".equals(action)) {
            if (buyerId != user.id) throw ApiException.forbidden("只有买家可以确认收货");
            if (!"pending".equals(status)) throw ApiException.conflict("订单已结束，不能再操作");
        } else {
            if (!"pending_payment".equals(status) && !"pending".equals(status)) {
                throw ApiException.conflict("订单已结束，不能再操作");
            }
        }

        long productId = asLong(order.get("product_id"));
        Db.txRun(c -> {
            // 商品状态双重条件校验：仅 reserved 可流转，防止释放/占用已被别人改动的商品
            String productTarget = "complete".equals(action) ? "sold" : "on_sale";
            long productRows = Db.update("UPDATE products SET status = ? WHERE id = ? AND status = 'reserved'",
                    productTarget, productId);
            if (productRows == 0) throw ApiException.conflict("商品状态已变更，请刷新后重试");

            String orderTarget = "complete".equals(action) ? "completed" : "cancelled";
            String orderCond = "complete".equals(action)
                    ? "status = 'pending'"
                    : "status IN ('pending_payment', 'pending')";
            long orderRows = Db.update(
                    "UPDATE orders SET status = ?, updated_at = datetime('now','localtime') "
                            + "WHERE id = ? AND " + orderCond, orderTarget, orderId);
            if (orderRows == 0) throw ApiException.conflict("订单状态已变更，请刷新后重试");

            // 主动取消：关闭仍在 pending 的支付单；旧种子订单无 payments 记录时匹配 0 行，无副作用
            if ("cancel".equals(action)) {
                Db.update("UPDATE payments SET status = 'closed', "
                        + "updated_at = datetime('now','localtime') WHERE order_id = ? AND status = 'pending'", orderId);
            }
        });

        res.ok(Map.of("order", PaymentService.orderViewById(orderId)));
    }

    /* ---------------- GET /api/payments/{token} ---------------- */

    private static void getPayment(Req req, Res res) {
        PaymentService.expireOverdue();
        String token = req.param("token");

        Map<String, Object> payment = PaymentService.paymentViewByToken(token);
        if (payment == null) throw ApiException.notFound("支付记录不存在");

        long orderId = asLong(payment.get("order_id"));
        Map<String, Object> order = PaymentService.orderViewById(orderId);
        if (order == null) throw ApiException.notFound("支付记录不存在");

        Map<String, Object> product = Db.one(
                "SELECT p.id, p.title, p.price, "
                        + "(SELECT url FROM product_images pi WHERE pi.product_id = p.id "
                        + "ORDER BY pi.sort, pi.id LIMIT 1) AS cover "
                        + "FROM products p WHERE p.id = ?", order.get("product_id"));
        Map<String, Object> seller = Db.one("SELECT id, nickname FROM users WHERE id = ?", order.get("seller_id"));

        res.ok(Map.of("payment", payment, "order", order, "product", product, "seller", seller));
    }

    /* ---------------- POST /api/payments/{token}/mock-pay ---------------- */

    private static void mockPay(Req req, Res res) {
        PaymentService.expireOverdue();
        String token = req.param("token");

        Map<String, Object> payRow = Db.one("SELECT * FROM payments WHERE qr_token = ?", token);
        if (payRow == null) throw ApiException.notFound("支付记录不存在");

        String status = String.valueOf(payRow.get("status"));
        long orderId = asLong(payRow.get("order_id"));
        long paymentId = asLong(payRow.get("id"));

        if ("paid".equals(status)) {
            res.ok(Map.of("payment", PaymentService.paymentViewByOrderId(orderId),
                    "order", PaymentService.orderViewById(orderId), "alreadyPaid", true));
            return;
        }
        if ("expired".equals(status)) {
            throw ApiException.conflict("支付二维码已过期，订单已自动取消");
        }
        if ("closed".equals(status)) {
            throw ApiException.conflict("订单已取消，支付已关闭");
        }
        if (!"pending".equals(status)) {
            throw ApiException.conflict("支付状态已变更，请刷新后重试");
        }

        Db.txRun(c -> {
            long payRows = Db.update("UPDATE payments SET status = 'paid', "
                    + "paid_at = datetime('now','localtime'), updated_at = datetime('now','localtime') "
                    + "WHERE id = ? AND status = 'pending'", paymentId);
            if (payRows == 0) throw ApiException.conflict("支付状态已变更，请刷新后重试");

            long orderRows = Db.update("UPDATE orders SET status = 'pending', "
                    + "updated_at = datetime('now','localtime') "
                    + "WHERE id = ? AND status = 'pending_payment'", orderId);
            if (orderRows == 0) throw ApiException.conflict("订单状态已变更，请刷新后重试");
        });

        res.ok(Map.of("payment", PaymentService.paymentViewByOrderId(orderId),
                "order", PaymentService.orderViewById(orderId), "alreadyPaid", false));
    }

    /* ---------------- 小工具 ---------------- */

    private static long asLong(Object v) {
        if (v == null) return 0L;
        if (v instanceof Number n) return n.longValue();
        try { return Long.parseLong(String.valueOf(v)); } catch (Exception e) { return 0L; }
    }
}
