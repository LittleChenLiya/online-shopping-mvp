package cn.course.shopping.challenge;

import cn.course.shopping.common.ApiException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import static cn.course.shopping.common.Database.rows;
import static cn.course.shopping.common.Database.update;

/** 所有库存变更由订单或售后在同一写事务内调用。 */
final class CInventory {
    private CInventory() {}

    static void ship(Connection connection, long orderId) throws SQLException {
        for (Map<String, Object> item : rows(connection,
                "SELECT product_id, quantity FROM b_order_items WHERE order_id = ?", orderId)) {
            Object quantity = item.get("quantity");
            int changed = update(connection, """
                UPDATE a_products SET stock = stock - ?,
                    listed = CASE WHEN stock - ? = 0 THEN 0 ELSE listed END
                WHERE id = ? AND stock >= ?
                """, quantity, quantity, item.get("product_id"), quantity);
            if (changed != 1) {
                throw new ApiException(409, "库存冲突");
            }
        }
    }

    static void restoreOrder(Connection connection, long orderId) throws SQLException {
        for (Map<String, Object> item : rows(connection,
                "SELECT product_id, quantity FROM b_order_items WHERE order_id = ?", orderId)) {
            restore(connection, item.get("product_id"), item.get("quantity"));
        }
    }

    static void restore(Connection connection, Object productId, Object quantity) throws SQLException {
        update(connection, "UPDATE a_products SET stock = stock + ?, listed = 1 WHERE id = ?", quantity, productId);
    }
}
