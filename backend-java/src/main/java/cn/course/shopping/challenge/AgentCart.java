package cn.course.shopping.challenge;

import java.sql.*;
import java.util.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import static cn.course.shopping.common.Database.*;
import static cn.course.shopping.challenge.AgentApi.*;

final class AgentCart {
    static ObjectNode route(Connection c,String path,String method,JsonNode body)throws SQLException{
        String[] parts=path.split("/");
        boolean cart=parts[1].equals("carts"),create=parts.length==2;
        if(!cart&&!parts[1].equals("checkout_sessions"))throw bad("path");
        String prefix=cart?"cart_":"cs_",id=create?prefix+UUID.randomUUID():parts[2];
        String action=parts.length==4?parts[3]:"";
        ObjectNode state=obj().put("id",id).put("currency","CNY");
        if(!create){
            var row=one(c,"SELECT payload FROM ap_state WHERE id=?",id);
            if(row==null||!id.startsWith(prefix))throw new Failure(404,cart?"CART_NOT_FOUND":"SESSION_NOT_FOUND","id");
            state=(ObjectNode)parse((String)row.get("payload"));
            if(method.equals("GET")&&action.isEmpty())return state;
            if(!cart&&!state.path("status").asText().equals("in_progress")){
                if(action.equals("complete")&&state.has("order"))throw new AgentCheckout.Existing(state);
                throw new Failure(405,"SESSION_CLOSED","status");
            }
        }
        if(!method.equals(cart&&!create&&action.isEmpty()?"PUT":"POST"))throw new Failure(405,"INVALID_PARAMS","method");
        if(body.has("currency")&&!"CNY".equals(body.path("currency").asText()))throw bad("currency");
        if(action.equals("cancel")){
            if(cart){update(c,"DELETE FROM ap_state WHERE id=?",id);return state;}
            state.put("status","canceled");
        }else{
            if(body.has("buyer")){
                if(!body.get("buyer").isObject())throw bad("buyer");
                state.withObject("/buyer").setAll((ObjectNode)body.get("buyer"));
            }
            if(action.equals("complete"))AgentCheckout.complete(c,state,body);
            else{
                if(create||body.has("line_items")||cart)price(c,state,body.path("line_items"),cart);
                if(!cart)state.put("status","in_progress");
                else{
                    if(!state.has("buyer"))state.putObject("buyer");
                    state.put("continue_url",base()+"/challenge-c#catalog");
                }
            }
        }
        if(!cart){
            state.putArray("messages");
            String self=base()+"/checkout_sessions/"+id;
            var links=state.putArray("links");
            links.addObject().put("rel","self").put("href",self);
            if("in_progress".equals(state.path("status").asText()))
                for(String rel:List.of("complete","cancel"))links.addObject().put("rel",rel).put("href",self+"/"+rel);
        }
        update(c,"INSERT OR REPLACE INTO ap_state VALUES(?,?)",id,state.toString());
        return state;
    }
    static void price(Connection c,ObjectNode state,JsonNode lines,boolean cart)throws SQLException{
        if(!lines.isArray()||lines.size()>100||(!cart&&lines.isEmpty()))throw bad("line_items");
        var out=state.putArray("line_items");
        var ids=new HashSet<String>();
        long sum=0;
        for(var line:lines){
            String id=AgentFeed.canonicalId(line.path("id").asText());
            var q=line.path("quantity");
            if(!q.isIntegralNumber()||!q.canConvertToInt()||q.asInt()<1||q.asInt()>1000000||!ids.add(id))throw bad("line_items");
            var p=AgentFeed.product(c,id);
            long price=p.path("price").asLong(),amount;
            try{amount=Math.multiplyExact(price,q.asInt());sum=Math.addExact(sum,amount);}
            catch(ArithmeticException e){throw bad("quantity");}
            var item=out.addObject().put("quantity",q.asInt());
            if(cart){
                item.put("id","li_"+id).putObject("item").put("id",id).put("name",p.path("name").asText()).put("unit_amount",price);
                item.putArray("totals").addObject().put("type","subtotal").put("amount",amount);
            }else item.put("id",id).put("name",p.path("name").asText()).put("unit_price",price).put("line_total",amount);
        }
        var totals=state.putArray("totals");
        totals.addObject().put(cart?"type":"label","subtotal").put("amount",sum);
        if(cart)totals.addObject().put("type","total").put("amount",sum);
    }
}
