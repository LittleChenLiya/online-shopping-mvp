package cn.course.shopping.challenge;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/c")
public class CController {
    private static final String CUSTOMER = "shop_customer_session";
    private static final String SELLER = "shop_session";
    private final BOrders orders;
    private final CDelivery delivery;
    private final CAfterSales afterSales;

    public CController(BOrders orders, CDelivery delivery, CAfterSales afterSales) {
        this.orders = orders;
        this.delivery = delivery;
        this.afterSales = afterSales;
    }

    @PostMapping("/orders")
    public Map<String, Object> checkout(@CookieValue(name = CUSTOMER, defaultValue = "") String token,
                                        @RequestBody JsonNode data) {
        return orders.checkoutDelivery(token, data);
    }

    @GetMapping("/orders")
    public Map<String, Object> orders(@CookieValue(name = CUSTOMER, defaultValue = "") String token,
                                      @RequestParam(defaultValue = "1") int page) {
        return orders.listDelivery(token, false, null, page, 20);
    }

    @GetMapping("/seller/orders")
    public Map<String, Object> sellerOrders(@CookieValue(name = SELLER, defaultValue = "") String token,
                                            @RequestParam(name = "customer_id", required = false) Long customer,
                                            @RequestParam(defaultValue = "1") int page) {
        return orders.listDelivery(token, true, customer, page, 20);
    }

    @PostMapping("/orders/{id}/pay")
    public Map<String, Object> pay(@CookieValue(name = CUSTOMER, defaultValue = "") String token,
                                   @PathVariable long id, @RequestBody JsonNode data) {
        return delivery.pay(token, id, data);
    }

    @GetMapping("/orders/{id}/tracking")
    public Map<String, Object> tracking(@CookieValue(name = CUSTOMER, defaultValue = "") String token,
                                        @PathVariable long id) {
        return delivery.track(token, id);
    }

    @PostMapping("/seller/orders/{id}/tracking")
    public Map<String, Object> updateTracking(@CookieValue(name = SELLER, defaultValue = "") String token,
                                              @PathVariable long id, @RequestBody JsonNode data) {
        return delivery.updateTracking(token, id, data);
    }

    @PostMapping("/orders/{id}/service-cases")
    public Map<String, Object> openCase(@CookieValue(name = CUSTOMER, defaultValue = "") String token,
                                        @PathVariable long id, @RequestBody JsonNode data) {
        return afterSales.open(token, id, data);
    }

    @GetMapping("/service-cases")
    public Map<String, Object> cases(@CookieValue(name = CUSTOMER, defaultValue = "") String token,
                                     @RequestParam(defaultValue = "1") int page) {
        return afterSales.list(token, false, page);
    }

    @GetMapping("/seller/service-cases")
    public Map<String, Object> sellerCases(@CookieValue(name = SELLER, defaultValue = "") String token,
                                           @RequestParam(defaultValue = "1") int page) {
        return afterSales.list(token, true, page);
    }

    @PostMapping("/seller/service-cases/{id}")
    public Map<String, Object> resolveCase(@CookieValue(name = SELLER, defaultValue = "") String token,
                                           @PathVariable long id, @RequestBody JsonNode data) {
        return afterSales.resolve(token, id, data);
    }
}
