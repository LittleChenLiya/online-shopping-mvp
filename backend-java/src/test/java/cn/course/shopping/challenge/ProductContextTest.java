package cn.course.shopping.challenge;
import java.sql.DriverManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static cn.course.shopping.challenge.AgentApi.JSON;

class ProductContextTest {
    final Map<String,String> items=Map.of("1","曜石黑保温杯 500ml","2","珍珠白随行杯 300ml");
    @Test void names(){
        assertEquals("1",ProductContext.match("曜石黑保温杯可以刻字吗",items));
        assertEquals("2",ProductContext.match("珍珠白随行杯 300ML 的材质",items));
        assertEquals("1",ProductContext.match("保温杯可以刻字吗？",items));
        assertEquals("",ProductContext.match("保温杯能刻字吗",Map.of("1","黑色保温杯","2","白色保温杯")));
        assertNull(ProductContext.match("这款杯子呢",items));
    }
    @Test void sku(){
        assertEquals("1",ProductContext.match("问一下 G12-1 的容量",items));
        assertEquals("",ProductContext.match("G12-10",items));
        assertEquals("1",AgentFeed.canonicalId("G12-1"));
        assertEquals("G13-1",AgentFeed.canonicalId("G13-1"));
    }
    @Test void ambiguous(){
        assertEquals("",ProductContext.match("曜石黑保温杯和珍珠白随行杯",items));
        var sizes=Map.of("1","黑杯 300ml","2","黑杯 500ml");
        assertEquals("",ProductContext.match("黑杯能刻字吗",sizes));
        assertEquals("2",ProductContext.match("黑杯500ml",sizes));
    }
    @Test void historyAndPriority() throws Exception {
        try(var c=DriverManager.getConnection("jdbc:sqlite::memory:");var s=c.createStatement()){
            s.execute("CREATE TABLE a_products(id INTEGER,name TEXT,listed INTEGER,stock INTEGER)");
            s.execute("INSERT INTO a_products VALUES (1,'曜石黑保温杯 500ml',1,5),(2,'珍珠白随行杯 300ml',1,3),(3,'旧杯',0,1)");
            var ctx=JSON.createObjectNode();
            assertEquals("",ProductContext.resolve(c,ctx,"旧杯"));
            ctx.putArray("history").addObject().put("role","user").put("content","看看曜石黑保温杯");
            assertEquals("1",ProductContext.resolve(c,ctx,"能刻几个字"));
            assertEquals("2",ProductContext.resolve(c,ctx,"珍珠白随行杯呢"));
            assertEquals("",ProductContext.resolve(c,ctx,"珍珠白随行杯和曜石黑保温杯"));
            ctx.put("product_id","G12-2");
            assertEquals("2",ProductContext.resolve(c,ctx,"容量"));
        }
    }
}
