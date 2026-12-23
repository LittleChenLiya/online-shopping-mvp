package cn.course.shopping.challenge;

import cn.course.shopping.common.Database;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.scheduling.annotation.*;
import java.util.*;
import java.sql.*;
import static cn.course.shopping.common.Database.*;

@RestController
@EnableScheduling
public class AgentApi {
    static final String VERSION="2026-11-19";
    static final ObjectMapper JSON=new ObjectMapper();
    final Database db;
    AgentApi(Database db){this.db=db;}
    static String base(){return System.getenv().getOrDefault("SHOP_PUBLIC_URL","http://127.0.0.1:8006").replaceAll("/+$","");}
    static ObjectNode obj(){return JSON.createObjectNode();}
    static JsonNode parse(String s){
        try{return JSON.readTree(s);}catch(Exception e){throw bad("JSON");}
    }
    static class Failure extends RuntimeException {
        int status;
        String code,param;
        Failure(int s,String c,String p){super(c+" / "+p);status=s;code=c;param=p;}
    }
    static Failure bad(String p){return new Failure(400,"INVALID_PARAMS",p);}
    static String field(JsonNode n,String k,int max){
        if(n==null||!n.path(k).isTextual())throw bad(k);
        String v=n.path(k).asText().strip();
        if(v.isEmpty()||v.length()>max)throw bad(k);
        return v;
    }
    static void init(Connection c)throws SQLException{
        update(c,"CREATE TABLE IF NOT EXISTS ap_cache(scope TEXT PRIMARY KEY,body TEXT,reply TEXT,status INTEGER)");
        update(c,"CREATE TABLE IF NOT EXISTS ap_state(id TEXT PRIMARY KEY,payload TEXT NOT NULL)");
        update(c,"CREATE TABLE IF NOT EXISTS ap_orders(order_id INTEGER PRIMARY KEY,session_id TEXT UNIQUE,expires INTEGER)");
    }
    @Scheduled(fixedDelay=30000,initialDelay=5000)
    public void sweep(){db.write(c->{init(c);AgentCheckout.expire(c);return null;});}

    @ExceptionHandler(Failure.class)
    ResponseEntity<?> error(Failure f){
        return ResponseEntity.status(f.status).body(Map.of("code",f.code,"message",f.getMessage(),"param",f.param,
            "type",f.status>=500?"api_error":"invalid_request"));
    }
    @RequestMapping(value={"/.well-known/acp.json","/api/agent/feed","/api/agent/chat","/carts","/carts/{id}",
        "/carts/{id}/cancel","/checkout_sessions","/checkout_sessions/{id}","/checkout_sessions/{id}/complete",
        "/checkout_sessions/{id}/cancel"},method={RequestMethod.POST,RequestMethod.PUT,RequestMethod.GET})
    public synchronized ResponseEntity<?> call(HttpServletRequest r,@RequestBody(required=false) String raw){
        String token=System.getenv("AGENT_KEY");
        if(token==null||token.isBlank()||!("Bearer "+token).equals(r.getHeader("Authorization")))
            throw new Failure(401,"UNAUTHORIZED","Authorization");
        if(!VERSION.equals(r.getHeader("API-Version")))throw bad("API-Version");
        String path=r.getRequestURI(),method=r.getMethod();
        if(method.equals("GET")&&path.equals("/.well-known/acp.json"))return ResponseEntity.ok(AgentFeed.discovery());
        if(method.equals("GET")&&path.equals("/api/agent/feed"))return ResponseEntity.ok(db.read(c->AgentFeed.feed(c,r)));
        JsonNode data=raw==null||raw.isBlank()?obj():parse(raw);
        if(!data.isObject())throw bad("body");
        String key=r.getHeader("Idempotency-Key");
        boolean post=method.equals("POST");
        if(post&&(key==null||!key.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")))throw bad("Idempotency-Key");
        String scope=path+":"+key;
        boolean chat=path.equals("/api/agent/chat")&&post;
        if(chat){
            var cached=db.write(c->{init(c);return replay(c,scope,data);});
            if(cached!=null)return cached;
        }
        JsonNode answer=chat?AgentChat.ask(db,data):null;
        return db.write(c->{
            init(c);
            if(post){
                var cached=replay(c,scope,data);
                if(cached!=null)return cached;
            }
            JsonNode result=chat?answer:AgentCart.route(c,path,method,data);
            int status=post&&(path.equals("/carts")||path.equals("/checkout_sessions"))?201:200;
            if(post)update(c,"INSERT INTO ap_cache VALUES(?,?,?,?)",scope,data.toString(),result.toString(),status);
            return ResponseEntity.status(status).body(result);
        });
    }
    static ResponseEntity<?> replay(Connection c,String scope,JsonNode data)throws SQLException{
        var cached=one(c,"SELECT * FROM ap_cache WHERE scope=?",scope);
        if(cached==null)return null;
        if(!parse((String)cached.get("body")).equals(data))throw bad("Idempotency-Key");
        return ResponseEntity.status((int)cached.get("status")).header("Idempotent-Replayed","true")
            .body(parse((String)cached.get("reply")));
    }
    @ExceptionHandler(AgentCheckout.Existing.class)
    ResponseEntity<?> conflict(AgentCheckout.Existing x){
        return ResponseEntity.status(409).header("Idempotent-Replayed","true").body(x.body);
    }
}
