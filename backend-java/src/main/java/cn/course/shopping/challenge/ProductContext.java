package cn.course.shopping.challenge;

import java.sql.Connection;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import com.fasterxml.jackson.databind.JsonNode;
import static cn.course.shopping.common.Database.rows;

final class ProductContext {
    private static final Pattern SKU=Pattern.compile("(?i)(?<![a-z0-9])G12-([1-9][0-9]{0,17})(?![a-z0-9])");
    private static final Pattern SIZE=Pattern.compile("[0-9]+(?:[.][0-9]+)?(?:ml|毫升|升|kg|克|g|l)$");
    private static String norm(String s){
        return Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[\\s　]+","");
    }

    static String resolve(Connection c,JsonNode context,String question) throws SQLException {
        String explicit=context.path("product_id").asText("").strip();
        if(!explicit.isBlank())return AgentFeed.canonicalId(explicit);
        var names=new LinkedHashMap<String,String>();
        for(var row:rows(c,"SELECT id,name FROM a_products WHERE listed=1 AND stock>0"))
            names.put(row.get("id").toString(),row.get("name").toString());
        String id=match(question,names);
        if(id!=null)return id;
        JsonNode history=context.path("history");
        if(history.isArray()){
            for(int i=history.size()-1;i>=Math.max(0,history.size()-8);i--){
                var msg=history.get(i);
                if(!"user".equals(msg.path("role").asText()))continue;
                id=match(msg.path("content").asText(""),names);
                if(id!=null)return id;
            }
        }
        return "";
    }

    // null means no mention. Empty means ambiguous and must not inherit older context.
    static String match(String text,Map<String,String> names){
        var codes=SKU.matcher(text);
        Set<String> hits=new HashSet<>();
        while(codes.find())hits.add(codes.group(1));
        if(!hits.isEmpty())return hits.size()==1 && names.keySet().containsAll(hits)?hits.iterator().next():"";
        String q=norm(text);
        Set<String> aliases=new HashSet<>(), shortNames=new HashSet<>();
        for(var item:names.entrySet()){
            String name=norm(item.getValue());
            if(!name.isBlank() && q.contains(name))hits.add(item.getKey());
            String stem=SIZE.matcher(name).replaceFirst("");
            if(stem.length()>=2 && q.contains(stem))aliases.add(item.getKey());
            if(stem.length()>=3 && q.contains(stem.substring(stem.length()-3)))shortNames.add(item.getKey());
        }
        if(hits.isEmpty())hits=aliases.isEmpty()?shortNames:aliases;
        return hits.size()>1?"":hits.stream().findFirst().orElse(null);
    }
}
