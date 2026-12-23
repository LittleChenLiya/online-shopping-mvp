package cn.course.shopping.challenge;

import cn.course.shopping.account.AccountService;
import cn.course.shopping.common.ApiException;
import cn.course.shopping.common.Database;
import cn.course.shopping.common.Input;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import static cn.course.shopping.common.Database.*;

/** 本地支付回执与人工登记的物流事件。 */
@Service
public class CDelivery {
    private static final Set<String> METHODS = Set.of("bank_card", "credit_card", "alipay", "wechat");
    private final Database database;
    private final Customers customers;
    private final AccountService seller;

    public CDelivery(Database database, Customers customers, AccountService seller) {
        this.database = database;
        this.customers = customers;
        this.seller = seller;
    }

    public Map<String, Object> pay(String token, long id, JsonNode data) {
        String method = Input.text(data, "method", 1, 20);
        if (!METHODS.contains(method)) throw new ApiException(400, "请选择支持的演示支付方式");
        return database.write(connection -> {
            Object owner = customers.require(connection, token).get("id");
            Map<String, Object> order = one(connection, """
                SELECT d.*, o.status, o.total_cents FROM c_order_delivery d JOIN b_orders o ON o.id = d.order_id
                WHERE o.id = ? AND o.customer_id = ?
                """, id, owner);
            if (one(connection,"SELECT 1 FROM ap_orders WHERE order_id=? AND expires<=unixepoch()",id)!=null && order!=null && "unpaid".equals(order.get("payment_status"))) throw new ApiException(409,"订单已超时");
            if (order == null) throw new ApiException(404, "配送订单不存在");
            if ("paid".equals(order.get("payment_status"))) {
                if (!method.equals(order.get("payment_method"))) throw new ApiException(409, "订单已使用其他方式支付");
                return receipt(order);
            }
            if (!"placed".equals(order.get("status")) || !"unpaid".equals(order.get("payment_status"))) {
                throw new ApiException(409, "订单当前不能支付");
            }
            String ref = "DEMO-" + UUID.randomUUID();
            update(connection, """
                UPDATE c_order_delivery SET payment_status = 'paid', payment_method = ?,
                    payment_ref = ?, paid_at = datetime('now')
                WHERE order_id = ?
                """, method, ref, id);
            BOrders.event(connection, id, "paid", "demo-payment");
            order.put("payment_ref", ref);
            order.put("payment_method", method);
            order.put("payment_status", "paid");
            return receipt(order);
        });
    }

    private Map<String, Object> receipt(Map<String, Object> order) {
        return Map.of("payment_status", order.get("payment_status"), "payment_ref", order.get("payment_ref"),
                "payment_method", order.get("payment_method"), "total_cents", order.get("total_cents"), "demo", true);
    }

    public Map<String, Object> track(String token, long id) {
        return database.read(connection -> {
            Object owner = customers.require(connection, token).get("id");
            Map<String, Object> delivery = one(connection, """
                SELECT carrier, tracking_number, tracking_status FROM c_order_delivery d
                    JOIN b_orders o ON o.id = d.order_id
                WHERE o.id = ? AND o.customer_id = ?
                """, id, owner);
            if (delivery == null) throw new ApiException(404, "配送订单不存在");
            return Map.of("tracking", delivery);
        });
    }

    public Map<String, Object> updateTracking(String token, long id, JsonNode data) {
        String next = Input.text(data, "status", 1, 20);
        return database.write(connection -> {
            seller.require(connection, token);
            Map<String, Object> order = one(connection, """
                SELECT d.tracking_status, o.status FROM c_order_delivery d
                    JOIN b_orders o ON o.id = d.order_id WHERE o.id = ?
                """, id);
            if (order == null) throw new ApiException(404, "配送订单不存在");
            Object current = order.get("tracking_status");
            if (!"shipped".equals(order.get("status"))) throw new ApiException(409, "订单当前不能更新物流");
            if (Objects.equals(current, next)) return Map.of("tracking_status", next);
            if (!(("shipped".equals(current) && "in_transit".equals(next)) ||
                    ("in_transit".equals(current) && "delivered".equals(next)))) {
                throw new ApiException(409, "请按发货、运输中、已签收的顺序更新");
            }
            update(connection, "UPDATE c_order_delivery SET tracking_status = ? WHERE order_id = ?", next, id);
            BOrders.event(connection, id, next, "seller");
            return Map.of("tracking_status", next);
        });
    }
}

