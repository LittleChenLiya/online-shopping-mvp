package cn.course.shopping.challenge;

import java.sql.*;
import java.util.*;
import java.security.SecureRandom;
import cn.course.shopping.account.Passwords;
import cn.course.shopping.common.*;
import com.fasterxml.jackson.databind.*;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;
import static cn.course.shopping.common.Database.*;
import static cn.course.shopping.challenge.AgentApi.*;

@RestController
@RequestMapping("/api/mobile")
public class MobileAccess {
    final Database db;
    final Customers customers;
    final SecureRandom random=new SecureRandom();
    record Code(String value,long until,int attempts){}
    final Map<String,Code> codes=new HashMap<>();
    MobileAccess(Database db,Customers customers){this.db=db;this.customers=customers;}
    static String phone(JsonNode node){
        String p=field(node,"phone",20);
        if(!p.matches("1[0-9]{10}"))throw bad("phone");
        return p;
    }
    static long owner(Connection c,String phone)throws SQLException{
        var found=rows(c,"SELECT id FROM a_customers WHERE phone=?",phone);
        if(found.size()==1)return ((Number)found.get(0).get("id")).longValue();
        if(found.size()>1||one(c,"SELECT 1 FROM a_customers WHERE username=?",phone)!=null)throw bad("phone");
        return insert(c,"INSERT INTO a_customers(username,password_hash,phone,default_location) VALUES(?,?,?,'')",
            phone,Passwords.hash(Passwords.token()),phone);
    }
    @PostMapping("/code")
    public synchronized Map<String,String> code(@RequestBody JsonNode body){
        String p=phone(body);
        long now=System.currentTimeMillis();
        codes.values().removeIf(v->v.until<=now);
        if(codes.size()>=100||codes.containsKey(p)&&codes.get(p).until>now+240000)
            throw new ApiException(429,"请稍后再试");
        String value=String.valueOf(100000+random.nextInt(900000));
        codes.put(p,new Code(value,now+300000,5));
        System.out.println("课堂验证码 · 尾号"+p.substring(7)+" · "+value);
        return Map.of("message","请向演示终端操作员获取五分钟有效验证码");
    }
    @PostMapping("/login")
    public synchronized Map<String,String> login(@RequestBody JsonNode body,HttpServletResponse response){
        String p=phone(body),v=field(body,"code",6);
        var code=codes.get(p);
        if(code==null||code.until<=System.currentTimeMillis()||code.attempts<1)
            throw new ApiException(400,"请重新获取验证码");
        codes.put(p,new Code(code.value,code.until,code.attempts-1));
        if(!code.value.equals(v))throw new ApiException(400,"验证码错误");
        codes.remove(p);
        String token=Passwords.token();
        db.write(c->{update(c,"INSERT INTO a_customer_sessions VALUES(?,?,?)",Passwords.tokenHash(token),owner(c,p),System.currentTimeMillis()/1000.0+28800);return null;});
        response.setHeader("Set-Cookie","shop_customer_session="+token+"; HttpOnly; SameSite=Strict; Path=/; Max-Age=28800"+(base().startsWith("https:")?"; Secure":""));
        return Map.of("message","登录成功");
    }
    @PostMapping("/address/{id}")
    public Map<String,String> address(@CookieValue(name="shop_customer_session",defaultValue="")String token,
            @PathVariable("id") long id,@RequestBody JsonNode body){
        return db.write(c->{
            Object uid=customers.require(c,token).get("id");
            String address=field(body,"address",300);
            if(update(c,"UPDATE c_order_delivery SET recipient=?,phone=?,address=? WHERE order_id=? AND EXISTS(SELECT 1 FROM b_orders b JOIN ap_orders a ON a.order_id=b.id WHERE b.id=? AND customer_id=? AND status='placed')",
                field(body,"recipient",60),phone(body),address,id,id,uid)!=1)throw new ApiException(409,"只允许本人修改尚未确认的智能体订单");
            update(c,"UPDATE b_orders SET trade_location=? WHERE id=?",address,id);
            return Map.of("message","订单收货地址已保存");
        });
    }
    @ExceptionHandler(Failure.class)
    public org.springframework.http.ResponseEntity<?> invalid(Failure f){
        return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error","请检查 "+f.param));
    }
}
