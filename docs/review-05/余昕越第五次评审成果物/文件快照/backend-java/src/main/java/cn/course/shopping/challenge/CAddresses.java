package cn.course.shopping.challenge;

import cn.course.shopping.common.ApiException;
import cn.course.shopping.common.Database;
import cn.course.shopping.common.Input;
import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static cn.course.shopping.common.Database.*;

@RestController
@RequestMapping("/api/c/addresses")
public class CAddresses {
    private final Database database;
    private final Customers customers;

    public CAddresses(Database database, Customers customers) {
        this.database = database;
        this.customers = customers;
    }

    public static void initialize(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                CREATE TABLE IF NOT EXISTS c_addresses (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    customer_id INTEGER NOT NULL REFERENCES a_customers(id),
                    recipient TEXT NOT NULL, phone TEXT NOT NULL, address TEXT NOT NULL,
                    is_default INTEGER NOT NULL CHECK(is_default IN (0, 1))
                )
                """);
            statement.execute("CREATE INDEX IF NOT EXISTS c_addresses_customer ON c_addresses(customer_id, id)");
            statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS c_addresses_default ON c_addresses(customer_id) WHERE is_default = 1");
        }
    }

    static Map<String, Object> requireOwned(Connection connection, Object customer, long id) throws SQLException {
        Map<String, Object> address = one(connection,
                "SELECT id, recipient, phone, address FROM c_addresses WHERE id = ? AND customer_id = ?", id, customer);
        if (address == null) throw new ApiException(404, "收货地址不存在");
        return address;
    }

    @GetMapping
    public Map<String, Object> list(@CookieValue(name = "shop_customer_session", defaultValue = "") String token) {
        return database.read(connection -> {
            Object customer = customers.require(connection, token).get("id");
            return Map.of("addresses", rows(connection, """
                SELECT id, recipient, phone, address, is_default FROM c_addresses
                WHERE customer_id = ? ORDER BY is_default DESC, id
                """, customer));
        });
    }

    @PostMapping
    public Map<String, Object> create(@CookieValue(name = "shop_customer_session", defaultValue = "") String token,
                                      @RequestBody JsonNode data) {
        String recipient = Input.text(data, "recipient", 1, 60);
        String phone = Input.text(data, "phone", 1, 32);
        String address = Input.text(data, "address", 1, 300);
        return database.write(connection -> {
            Object customer = customers.require(connection, token).get("id");
            boolean first = one(connection, "SELECT id FROM c_addresses WHERE customer_id = ? LIMIT 1", customer) == null;
            long id = insert(connection, """
                INSERT INTO c_addresses(customer_id, recipient, phone, address, is_default)
                VALUES (?, ?, ?, ?, ?)
                """, customer, recipient, phone, address, first ? 1 : 0);
            return Map.of("id", id);
        });
    }

    @PostMapping("/{id}/default")
    public Map<String, Object> setDefault(@CookieValue(name = "shop_customer_session", defaultValue = "") String token,
                                          @PathVariable long id) {
        return database.write(connection -> {
            Object customer = customers.require(connection, token).get("id");
            requireOwned(connection, customer, id);
            update(connection, "UPDATE c_addresses SET is_default = 0 WHERE customer_id = ? AND is_default = 1", customer);
            update(connection, "UPDATE c_addresses SET is_default = 1 WHERE id = ? AND customer_id = ?", id, customer);
            return Map.of("id", id);
        });
    }
}
