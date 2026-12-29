package cn.course.shopping.challenge;

import java.util.*;
import java.sql.*;
import com.fasterxml.jackson.databind.node.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import cn.course.shopping.common.Database;
import static cn.course.shopping.common.Database.*;
import static cn.course.shopping.challenge.AgentApi.*;

@RestController
public class AgentFeed {
    final Database db;
    AgentFeed(Database db){this.db=db;}
    static Map<String,Object> discovery(){
        return Map.of("name","第12组 · 一件小店","protocol",Map.of("name","acp","supported_versions",List.of(VERSION)),
            "transports",List.of("rest"),"capabilities",Map.of("services",List.of("product_feed","carts","checkout","chat")),
            "endpoints",Map.of("product_feed",base()+"/api/agent/feed","carts",base()+"/carts",
            "checkout_sessions",base()+"/checkout_sessions","chat",base()+"/api/agent/chat"));
    }
    static int number(HttpServletRequest r,String k,int fallback,int max){
        try{
            int v=r.getParameter(k)==null?fallback:Integer.parseInt(r.getParameter(k));
            if(v>0&&v<=max)return v;
        }catch(NumberFormatException ignored){}
        throw bad(k);
    }
    static ObjectNode feed(Connection c,HttpServletRequest r)throws SQLException{
        int page=number(r,"page",1,Integer.MAX_VALUE),size=number(r,"size",50,100);
        String from=" FROM a_products WHERE listed=1 AND stock>0";
        var out=obj().put("page",page).put("size",size).put("total",((Number)one(c,"SELECT count(*) n"+from).get("n")).longValue());
        var list=out.putArray("products");
        for(var row:rows(c,"SELECT id"+from+" ORDER BY id LIMIT ? OFFSET ?",size,(page-1L)*size))
            list.add(product(c,row.get("id").toString()));
        return out;
    }
    static String canonicalId(String value){
        return value.matches("(?i)G12-[1-9][0-9]{0,17}") ? value.substring(4) : value;
    }
    static ObjectNode product(Connection c,String id)throws SQLException{
        if(!id.matches("[1-9][0-9]{0,17}"))throw bad("id");
        var p=Catalog.product(c,Long.parseLong(id));
        if(p==null)throw new Failure(404,"PRODUCT_NOT_FOUND",id);
        var node=obj().put("id",id).put("sku","G12-"+id).put("name",(String)p.get("name"))
            .put("category",(String)p.get("category_name")).put("description",(String)p.get("description"))
            .put("price",((Number)p.get("price_cents")).longValue())
            .put("stock","off".equals(p.get("status"))?0:((Number)p.get("available")).longValue());
        node.putObject("attributes");
        var images=node.putArray("images");
        for(var image:rows(c,"SELECT id FROM a_images WHERE product_id=? ORDER BY position",id))
            images.add(base()+"/agent-image/"+image.get("id"));
        return node;
    }
    @GetMapping("/agent-image/{id}")
    public ResponseEntity<byte[]> image(@PathVariable("id")long id){
        var row=db.read(c->one(c,"SELECT image FROM a_images JOIN a_products p ON p.id=product_id WHERE a_images.id=? AND listed=1",id));
        if(row!=null){
            String[] parts=row.get("image").toString().split(";base64,",2);
            if(parts.length==2&&parts[0].matches("data:image/(jpeg|png|webp|gif)"))
                return ResponseEntity.ok().contentType(MediaType.parseMediaType(parts[0].substring(5))).body(Base64.getDecoder().decode(parts[1]));
        }
        return ResponseEntity.notFound().build();
    }
    static void deduct(Connection c,String id,int quantity)throws SQLException{
        if(product(c,id).path("stock").asLong()<quantity ||
            update(c,"UPDATE a_products SET stock=stock-?,listed=CASE WHEN stock=? THEN 0 ELSE listed END WHERE id=? AND listed=1 AND stock>=?",quantity,quantity,id,quantity)!=1)
            throw new Failure(409,"STOCK_NOT_ENOUGH","line_items."+id);
    }
}
