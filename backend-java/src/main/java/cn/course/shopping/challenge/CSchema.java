package cn.course.shopping.challenge;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** 挑战 C 的附加表，可在既有商城数据库上重复初始化。 */
public final class CSchema {
    private CSchema() {}

    public static void initialize(Connection connection) throws SQLException {
        AgentApi.init(connection);
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                CREATE TABLE IF NOT EXISTS c_order_delivery (
                    order_id INTEGER PRIMARY KEY REFERENCES b_orders(id),
                    address_id INTEGER NOT NULL, recipient TEXT NOT NULL,
                    phone TEXT NOT NULL, address TEXT NOT NULL,
                    payment_status TEXT NOT NULL DEFAULT 'unpaid'
                        CHECK(payment_status IN ('unpaid','paid','refunded')),
                    payment_method TEXT, payment_ref TEXT UNIQUE, paid_at TEXT,
                    carrier TEXT, tracking_number TEXT,
                    tracking_status TEXT CHECK(tracking_status IN ('shipped','in_transit','delivered'))
                )
                """);
            statement.execute("""
                CREATE TABLE IF NOT EXISTS c_service_cases (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    order_id INTEGER NOT NULL, product_id INTEGER NOT NULL,
                    title TEXT NOT NULL, description TEXT NOT NULL, image TEXT NOT NULL,
                    status TEXT NOT NULL DEFAULT 'open'
                        CHECK(status IN ('open','rejected','refund','return_refund')),
                    resolution TEXT, refund_cents INTEGER NOT NULL DEFAULT 0,
                    created_at TEXT NOT NULL DEFAULT(datetime('now')),
                    resolved_at TEXT,
                    UNIQUE(order_id, product_id),
                    FOREIGN KEY(order_id, product_id) REFERENCES b_order_items(order_id, product_id)
                )
                """);
        }
    }
}
