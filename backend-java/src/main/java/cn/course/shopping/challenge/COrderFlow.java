package cn.course.shopping.challenge;

import cn.course.shopping.common.ApiException;
import cn.course.shopping.common.Input;
import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

import static cn.course.shopping.common.Database.update;

final class COrderFlow {
    private COrderFlow() {}

    static void cancel(Connection connection, long id, String status, Map<String, Object> delivery,
                       JsonNode data) throws SQLException {
        if ("shipped".equals(status) && !data.path("received_return").equals(com.fasterxml.jackson.databind.node.BooleanNode.TRUE)) {
            throw new ApiException(409, "请先确认全部商品已退回，再取消已发货订单");
        }
        if ("paid".equals(delivery.get("payment_status"))) {
            update(connection, "UPDATE c_order_delivery SET payment_status = 'refunded' WHERE order_id = ?", id);
            BOrders.event(connection, id, "refunded", "demo-payment");
        }
    }

    static void transition(Connection connection, long id, String next, Map<String, Object> delivery,
                           JsonNode data) throws SQLException {
        if (!"paid".equals(delivery.get("payment_status"))) {
            throw new ApiException(409, "客户完成支付后才可处理订单");
        }
        if (delivery.get("address").toString().isBlank()) throw new ApiException(409,"请先补齐收货地址");
        if ("shipped".equals(next)) {
            String carrier = Input.text(data, "carrier", 1, 40);
            String tracking = Input.text(data, "tracking_number", 1, 60);
            update(connection, """
                UPDATE c_order_delivery
                SET carrier = ?, tracking_number = ?, tracking_status = 'shipped' WHERE order_id = ?
                """, carrier, tracking, id);
        }
        if ("completed".equals(next) && !"delivered".equals(delivery.get("tracking_status"))) {
            throw new ApiException(409, "登记物流签收后才可完成订单");
        }
    }
}
