package cn.course.shopping;

import cn.course.shopping.account.Passwords;
import cn.course.shopping.common.Database;
import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static cn.course.shopping.common.Database.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 庄云月：系统测试补充用例（第 21–30 条）。
 * 与 SystemAcceptanceTest 同一口径：RANDOM_PORT 启动真实服务、HttpClient 发真实 HTTP、
 * 独立临时 SQLite，绝不直接调用 Controller 或 Service。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SystemAcceptanceExtendedTest {
    static final Path TEMP = tempDirectory();
    static final String PNG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=";
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    static final Set<String> PUBLIC_FIELDS =
            new TreeSet<>(Set.of("id", "name", "description", "image", "price_cents", "status", "created_at"));

    @LocalServerPort int port;
    @Autowired Database db;
    @Autowired ObjectMapper json;
    String cookie = "";

    record Result(int status, JsonNode body, HttpResponse<String> response) {}

    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("shop.db-path", () -> TEMP.resolve("extended.db").toString());
        registry.add("shop.initial-password", () -> "seller12345");
    }
    static Path tempDirectory() {
        try { return Files.createTempDirectory("shopping-java-extended-"); }
        catch (Exception error) { throw new IllegalStateException(error); }
    }
    @BeforeEach void reset() {
        db.write(connection -> {
            update(connection, "DELETE FROM sessions");
            update(connection, "DELETE FROM trade_events");
            update(connection, "UPDATE products SET selected_intent_id=NULL");
            update(connection, "DELETE FROM intents");
            update(connection, "DELETE FROM products");
            update(connection, "UPDATE seller SET password_hash=? WHERE id=1", Passwords.hash("seller12345"));
            return null;
        });
        cookie = "";
    }
    @AfterAll static void cleanup() throws Exception {
        try (var files = Files.walk(TEMP)) {
            for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    // ---------- 与主测试类一致的辅助方法 ----------
    HttpResponse<String> raw(String path, String method, String body, Map<String, String> headers) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(20));
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        headers.forEach(builder::header);
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
    Result request(String path, Object data) throws Exception {
        Map<String, String> headers = new HashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("X-Requested-With", "ShopApp");
        if (!cookie.isEmpty()) headers.put("Cookie", cookie);
        var response = raw(path, data == null ? "GET" : "POST", data == null ? null : json.writeValueAsString(data), headers);
        return new Result(response.statusCode(), json.readTree(response.body()), response);
    }
    void login() throws Exception {
        Result result = request("/api/login", Map.of("username", "seller", "password", "seller12345"));
        assertEquals(200, result.status, result.body.toString());
        cookie = result.response.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
    }
    Map<String, Object> product(Map<String, Object> changes) {
        Map<String, Object> data = new HashMap<>(Map.of("name", "手作杯", "description", "唯一的一件", "price", "19.90", "image", PNG));
        data.putAll(changes);
        return data;
    }
    Result publish() throws Exception { return request("/api/products", product(Map.of())); }
    long prepare() throws Exception { login(); Result result = publish(); assertEquals(200, result.status); return result.body.path("id").asLong(); }
    Result intent(long id, String phone) throws Exception {
        return request("/api/intents", Map.of("product_id", id, "buyer_name", "买家", "contact", phone, "note", "周末联系"));
    }
    Result trade(long id, String action, Long intent) throws Exception {
        Map<String, Object> data = new HashMap<>(Map.of("product_id", id, "action", action));
        if (intent != null) data.put("intent_id", intent);
        return request("/api/trade", data);
    }
    long unsoldCount() {
        return db.read(c -> ((Number) one(c, "SELECT COUNT(*) AS n FROM products WHERE status IN ('active','frozen')").get("n")).longValue());
    }

    // ---------- 第 21 条 ----------
    @Test void sessionCookieHasStrictAttributes() throws Exception {
        Map<String, String> headers = Map.of("Content-Type", "application/json", "X-Requested-With", "ShopApp");
        var response = raw("/api/login", "POST", "{\"username\":\"seller\",\"password\":\"seller12345\"}", headers);
        assertEquals(200, response.statusCode());
        String header = response.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(header.startsWith("shop_session="), header);
        assertTrue(header.contains("HttpOnly"), header);
        assertTrue(header.contains("SameSite=Strict"), header);
        assertTrue(header.contains("Path=/"), header);
        assertTrue(header.contains("Max-Age=28800"), header);
        String token = header.substring("shop_session=".length(), header.indexOf(';'));
        assertFalse(token.isBlank());
        assertFalse(response.body().contains(token), "会话令牌不得出现在响应体");
        assertEquals("nosniff", raw("/", "GET", null, Map.of())
                .headers().firstValue("X-Content-Type-Options").orElseThrow());
        String cleared = raw("/api/logout", "POST", "{}", Map.of("Content-Type", "application/json",
                "X-Requested-With", "ShopApp", "Cookie", "shop_session=" + token)).headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(cleared.contains("Max-Age=0"), "退出登录必须立即清空 Cookie：" + cleared);
    }

    // ---------- 第 22 条 ----------
    @Test void publicEndpointsNeverExposeBuyerContact() throws Exception {
        long id = prepare();
        long buyer = intent(id, "13800138000").body.path("id").asLong();
        assertEquals(200, trade(id, "freeze", buyer).status);
        JsonNode publicProduct = request("/api/product", null).body.path("product");
        Set<String> fields = new TreeSet<>();
        publicProduct.fieldNames().forEachRemaining(fields::add);
        assertEquals(PUBLIC_FIELDS, fields, "公开商品字段必须严格等于契约字段");
        for (String secret : List.of("contact", "buyer_name", "selected_intent_id", "sold_at", "intents", "events"))
            assertFalse(publicProduct.has(secret), "公开接口泄露了 " + secret);
        String whole = json.writeValueAsString(publicProduct);
        assertFalse(whole.contains("13800138000"), "公开接口泄露了买家联系方式");
        assertFalse(whole.contains("周末联系"), "公开接口泄露了买家备注");
        // 卖家侧接口才应看到联系方式
        assertEquals("13800138000", request("/api/trades", null).body.path("intents").get(0).path("contact").asText());
    }

    // ---------- 第 23 条 ----------
    @Test void eventLogIsCompleteAuditTrail() throws Exception {
        long id = prepare();
        long buyer = intent(id, "13800138000").body.path("id").asLong();
        assertEquals(200, trade(id, "freeze", buyer).status);
        assertEquals(200, trade(id, "failure", null).status);
        assertEquals(200, trade(id, "freeze", buyer).status);
        assertEquals(200, trade(id, "success", null).status);
        JsonNode events = request("/api/trades", null).body.path("events");
        assertEquals(4, events.size(), "四次交易操作必须各留一条事件");
        List<String> actions = new ArrayList<>();
        for (JsonNode event : events) {
            actions.add(event.path("action").asText());
            assertEquals(id, event.path("product_id").asLong());
            assertEquals(buyer, event.path("intent_id").asLong());
            assertFalse(event.path("product_name").asText().isBlank());
            assertFalse(event.path("buyer_name").asText().isBlank());
            assertFalse(event.path("created_at").asText().isBlank());
            assertTrue(event.path("created_at").asText().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"),
                    event.path("created_at").asText());
        }
        assertEquals(List.of("success", "freeze", "failure", "freeze"), actions, "事件必须按时间倒序且动作不丢");
    }

    // ---------- 第 24 条 ----------
    @Test void priceBoundaryValuesRoundTrip() throws Exception {
        login();
        Result cheapest = request("/api/products", product(Map.of("price", "0.01")));
        assertEquals(200, cheapest.status, cheapest.body.toString());
        assertEquals(1, request("/api/product", null).body.path("product").path("price_cents").asInt());
        for (String price : List.of("0.00", "0.001", "10000000", "9999999.999", "+19.9", ".99"))
            assertEquals(400, request("/api/products", product(Map.of("price", price))).status, price);
        assertEquals(1, request("/api/products", null).body.path("products").size(), "非法价格不得写入商品");
        long id = cheapest.body.path("id").asLong();
        long buyer = intent(id, "13800138000").body.path("id").asLong();
        assertEquals(200, trade(id, "freeze", buyer).status);
        assertEquals(200, trade(id, "success", null).status);
        Result richest = request("/api/products", product(Map.of("price", "9999999.99")));
        assertEquals(200, richest.status, richest.body.toString());
        assertEquals(999999999, request("/api/product", null).body.path("product").path("price_cents").asInt());
    }

    // ---------- 第 25 条 ----------
    @Test void phoneVariantsNormalizeToSameNumber() throws Exception {
        long id = prepare();
        assertEquals(200, intent(id, "13800138000").status);
        for (String variant : List.of("(138)0013-8000", "138 0013 8000", " 138-0013-8000 ", "138-001-38000"))
            assertEquals(409, intent(id, variant).status, variant);
        JsonNode intents = request("/api/trades", null).body.path("intents");
        assertEquals(1, intents.size(), "同一号码的不同写法不得产生第二条意向");
        assertEquals("13800138000", intents.get(0).path("contact").asText(), "入库必须存归一化后的号码");
        for (String bad : List.of("12345", "abcabc", "138+00138000", "1380013800013800138000", "()----"))
            assertEquals(400, intent(id, bad).status, bad);
    }

    // ---------- 第 26 条 ----------
    @Test void frozenProductRejectsNewIntentAndKeepsPublicStatus() throws Exception {
        long id = prepare();
        long buyer = intent(id, "13800138000").body.path("id").asLong();
        assertEquals(200, trade(id, "freeze", buyer).status);
        assertEquals("frozen", request("/api/product", null).body.path("product").path("status").asText());
        assertEquals(409, intent(id, "13700137000").status, "冻结期间不得再收新意向");
        JsonNode trades = request("/api/trades", null).body;
        assertEquals(buyer, trades.path("product").path("selected_intent_id").asLong());
        assertEquals(1, trades.path("intents").size());
        assertEquals("selected", trades.path("intents").get(0).path("status").asText());
    }

    // ---------- 第 27 条 ----------
    @Test void logoutOnlyEndsCurrentSession() throws Exception {
        login();
        String first = cookie;
        login();
        String second = cookie;
        assertNotEquals(first, second, "每次登录必须签发不同会话");
        assertEquals(200, request("/api/products", null).status);
        cookie = first;
        assertEquals(200, request("/api/logout", Map.of()).status);
        cookie = first;
        assertEquals(401, request("/api/products", null).status, "已退出的会话必须失效");
        cookie = second;
        assertEquals(200, request("/api/products", null).status, "另一设备会话不应被连带退出");
        long alive = db.read(c -> ((Number) one(c, "SELECT COUNT(*) AS n FROM sessions").get("n")).longValue());
        assertEquals(1L, alive, "退出只应删除当前会话记录");
    }

    // ---------- 第 28 条 ----------
    @Test void freezeRequiresMatchingIntentOfSameProduct() throws Exception {
        long first = prepare();
        long firstIntent = intent(first, "13800138000").body.path("id").asLong();
        assertEquals(400, trade(first, "freeze", null).status, "freeze 必须带 intent_id");
        assertEquals(409, trade(first, "freeze", 999999L).status, "不存在的意向不能冻结");
        assertEquals("active", request("/api/product", null).body.path("product").path("status").asText());
        assertEquals(200, trade(first, "freeze", firstIntent).status);
        assertEquals(200, trade(first, "success", null).status);
        long second = publish().body.path("id").asLong();
        long secondIntent = intent(second, "13900139000").body.path("id").asLong();
        assertEquals(409, trade(second, "freeze", firstIntent).status, "不得跨商品选用意向");
        assertEquals(200, trade(second, "freeze", secondIntent).status);
        assertEquals(secondIntent, request("/api/trades", null).body.path("product").path("selected_intent_id").asLong());
    }

    // ---------- 第 29 条 ----------
    @Test void soldProductThenNextCycleVisible() throws Exception {
        long id = prepare();
        long buyer = intent(id, "13800138000").body.path("id").asLong();
        assertEquals(200, trade(id, "freeze", buyer).status);
        assertEquals(200, trade(id, "success", null).status);
        assertTrue(request("/api/product", null).body.path("product").isNull(), "成交后前台不应再展示");
        assertEquals(0, unsoldCount());
        long next = publish().body.path("id").asLong();
        JsonNode current = request("/api/product", null).body.path("product");
        assertEquals(next, current.path("id").asLong());
        assertEquals("active", current.path("status").asText());
        JsonNode history = request("/api/products", null).body.path("products");
        assertEquals(2, history.size());
        assertEquals("active", history.get(0).path("status").asText());
        assertEquals("sold", history.get(1).path("status").asText());
        assertFalse(history.get(1).path("sold_at").isNull());
        assertEquals(1, unsoldCount());
    }

    // ---------- 第 30 条 ----------
    @Test void databaseUniqueIndexBlocksSecondUnsoldProduct() throws Exception {
        prepare();
        assertEquals(1, unsoldCount());
        assertThrows(Exception.class, () -> db.write(connection -> {
            update(connection, "INSERT INTO products(name,description,image,price_cents,status) VALUES (?,?,?,?,?)",
                    "第二件在售", "绕过接口直接写库", PNG, 1990, "active");
            return null;
        }), "唯一索引必须挡住第二件未售商品");
        assertEquals(1, unsoldCount(), "失败写入不得留下脏数据");
        assertEquals(1, request("/api/products", null).body.path("products").size());
        // 同一约束在成交后应当放行
        long id = request("/api/products", null).body.path("products").get(0).path("id").asLong();
        login();
        long buyer = intent(id, "13800138000").body.path("id").asLong();
        assertEquals(200, trade(id, "freeze", buyer).status);
        assertEquals(200, trade(id, "success", null).status);
        assertEquals(200, publish().status);
        assertEquals(1, unsoldCount());
    }
}