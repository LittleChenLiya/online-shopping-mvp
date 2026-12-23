package cn.course.shopping.challenge;

import java.sql.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import static cn.course.shopping.common.Database.*;
import static cn.course.shopping.challenge.AgentApi.*;

final class AgentCheckout {
    static class Existing extends RuntimeException {
        final ObjectNode body;
        Existing(ObjectNode state){
            body=obj().put("type","request_not_idempotent").put("code","ORDER_ALREADY_EXISTS")
                .put("message","此会话已生成订单").put("param","id");
            body.set("order",state.get("order"));
        }
    }
    static boolean direct(Connection c,long id)throws SQLException{
        return one(c,"SELECT 1 FROM ap_orders WHERE order_id=?",id)!=null;
    }
    static void complete(Connection c,ObjectNode state,JsonNode body)throws SQLException{
        String sid=state.path("id").asText(),phone=MobileAccess.phone(state.path("buyer"));
        JsonNode address=body.path("shipping_address");
        String recipient="",contact="",location="";
        if(!address.isMissingNode()&&!address.isNull()){
            recipient=field(address,"recipient",60);
            contact=MobileAccess.phone(address);
            location=field(address,"address",300);
        }
        for(var line:state.path("line_items"))
            AgentFeed.deduct(c,line.get("id").asText(),line.get("quantity").asInt());
        long customer=MobileAccess.owner(c,phone);
        long order=insert(c,"INSERT INTO b_orders(customer_id,status,total_cents,phone,trade_location,request_key,selection) VALUES(?,'placed',?,?,?,?,?)",
            customer,state.get("totals").get(0).get("amount").asLong(),phone,location,sid,sid);
        for(var l:state.path("line_items"))
            update(c,"INSERT INTO b_order_items VALUES(?,?,?,?,?)",order,l.get("id").asLong(),l.get("name").asText(),l.get("unit_price").asLong(),l.get("quantity").asInt());
        update(c,"INSERT INTO c_order_delivery(order_id,address_id,recipient,phone,address) VALUES(?,0,?,?,?)",order,recipient,contact,location);
        update(c,"INSERT INTO ap_orders VALUES(?,?,unixepoch()+86400)",order,sid);
        BOrders.event(c,order,"unpaid","agent");
        state.put("status","completed").putObject("order").put("id",String.valueOf(order))
            .put("checkout_session_id",sid).put("permalink_url",base()+"/challenge-c#orders?order="+order);
    }
    static void expire(Connection c)throws SQLException{
        for(var row:rows(c,"SELECT a.order_id FROM ap_orders a JOIN b_orders b ON b.id=a.order_id JOIN c_order_delivery d ON d.order_id=b.id WHERE expires<=unixepoch() AND payment_status='unpaid' AND b.status='placed'")){
            long id=((Number)row.get("order_id")).longValue();
            update(c,"UPDATE b_orders SET status='cancelled',updated_at=datetime('now','localtime') WHERE id=?",id);
            CInventory.restoreOrder(c,id);
            BOrders.event(c,id,"cancelled","timeout");
        }
    }
}
