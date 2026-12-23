package cn.course.shopping.challenge;

import cn.course.shopping.account.AccountService;
import cn.course.shopping.common.ApiException;
import cn.course.shopping.common.Database;
import cn.course.shopping.common.Input;
import cn.course.shopping.product.ProductService;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import static cn.course.shopping.common.Database.*;

@Service
public class CAfterSales {
    private final Database database;
    private final Customers customers;
    private final AccountService seller;

    public CAfterSales(Database database, Customers customers, AccountService seller) {
        this.database = database;
        this.customers = customers;
        this.seller = seller;
    }

    public Map<String, Object> open(String token, long orderId, JsonNode data) {
        long productId = Input.id(data, "product_id");
        String title = Input.text(data, "title", 1, 80);
        String description = Input.text(data, "description", 1, 1000);
        String image = data.has("image") ? ProductService.image(data.get("image")) : "";
        return database.write(connection -> {
            Object owner = customers.require(connection, token).get("id");
            Map<String, Object> item = one(connection, """
                SELECT o.status, d.payment_status FROM b_orders o
                JOIN c_order_delivery d ON d.order_id = o.id
                JOIN b_order_items i ON i.order_id = o.id
                WHERE o.id = ? AND o.customer_id = ? AND i.product_id = ?
                """, orderId, owner, productId);
            if (item == null) throw new ApiException(404, "订单商品不存在");
            if (!"completed".equals(item.get("status")) || !"paid".equals(item.get("payment_status"))) {
                throw new ApiException(409, "请在配送订单完成后申请售后");
            }
            if (one(connection, "SELECT id FROM c_service_cases WHERE order_id = ? AND product_id = ?", orderId, productId) != null) {
                throw new ApiException(409, "该商品已有售后单");
            }
            long id = insert(connection, """
                INSERT INTO c_service_cases(order_id,product_id,title,description,image) VALUES(?,?,?,?,?)
                """, orderId, productId, title, description, image);
            return Map.of("id", id, "status", "open");
        });
    }

    public Map<String, Object> list(String token, boolean admin, int page) {
        if (page < 1 || page > 1000000) throw new ApiException(400, "分页无效");
        return database.read(connection -> {
            String select = """
                SELECT s.*, i.product_name FROM c_service_cases s
                  JOIN b_orders o ON o.id = s.order_id
                  JOIN b_order_items i ON i.order_id = s.order_id AND i.product_id = s.product_id
                """;
            if (admin) {
                seller.require(connection, token);
                return Map.of("cases", rows(connection, select + " ORDER BY s.id DESC LIMIT 21 OFFSET ?", (page - 1) * 20));
            }
            Object owner = customers.require(connection, token).get("id");
            return Map.of("cases", rows(connection, select + " WHERE o.customer_id = ? ORDER BY s.id DESC LIMIT 21 OFFSET ?",
                    owner, (page - 1) * 20));
        });
    }

    public Map<String, Object> resolve(String token, long id, JsonNode data) {
        String result = Input.text(data, "result", 1, 20);
        String note = Input.text(data, "resolution", 1, 500);
        if (!Set.of("rejected", "refund", "return_refund").contains(result)) throw new ApiException(400, "售后结果无效");
        if ("return_refund".equals(result) && !data.path("received_return").equals(com.fasterxml.jackson.databind.node.BooleanNode.TRUE)) {
            throw new ApiException(409, "确认收回整条明细的商品后才能退货退款");
        }
        return database.write(connection -> {
            seller.require(connection, token);
            Map<String, Object> item = one(connection, """
                SELECT s.status, s.product_id, i.quantity, i.quantity * i.unit_price_cents AS subtotal
                FROM c_service_cases s JOIN b_order_items i ON i.order_id = s.order_id AND i.product_id = s.product_id
                WHERE s.id = ?
                """, id);
            if (item == null) throw new ApiException(404, "售后单不存在");
            if (!"open".equals(item.get("status"))) throw new ApiException(409, "该售后单已处理");
            long refund = "rejected".equals(result) ? 0 : ((Number) item.get("subtotal")).longValue();
            if ("return_refund".equals(result)) CInventory.restore(connection, item.get("product_id"), item.get("quantity"));
            update(connection, """
                UPDATE c_service_cases SET status = ?, resolution = ?, refund_cents = ?, resolved_at = datetime('now')
                WHERE id = ?
                """, result, note, refund, id);
            return Map.of("id", id, "status", result, "refund_cents", refund, "demo", true);
        });
    }
}
