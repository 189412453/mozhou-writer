package cn.mozhou.writer;

import org.json.*;
import java.util.UUID;

/** Persisted checkpoints, including drafts and audits, are the source of truth. */
public final class Book {
    public static JSONObject create(String premise, String style, int count, int words, int budget) throws JSONException {
        JSONObject b = new JSONObject();
        b.put("schema",1).put("id",UUID.randomUUID().toString()).put("title","未命名作品")
         .put("premise",premise).put("style",style).put("count",count).put("words",words)
         .put("budget",budget).put("calls",0).put("tokens",0).put("created",System.currentTimeMillis())
         .put("status","待开始").put("step","等待生成设定").put("bible","").put("arcs",new JSONArray())
         .put("chapters",new JSONArray()).put("audit","").put("log",new JSONArray());
        return b;
    }
    public static int completed(JSONObject b) {
        int n=0; JSONArray cs=b.optJSONArray("chapters");
        if(cs!=null)for(int i=0;i<cs.length();i++)if(cs.optJSONObject(i).optBoolean("done"))n++;
        return n;
    }
    public static int chars(JSONObject b) {
        int n=0;JSONArray cs=b.optJSONArray("chapters");
        if(cs!=null)for(int i=0;i<cs.length();i++)n+=cs.optJSONObject(i).optString("text").length();
        return n;
    }
    public static int warnings(JSONObject b){
        int n=0;JSONArray cs=b.optJSONArray("chapters");
        if(cs!=null)for(int i=0;i<cs.length();i++)if(cs.optJSONObject(i).optBoolean("done")&&("warnings".equals(cs.optJSONObject(i).optString("qualityStatus"))||"unchecked".equals(cs.optJSONObject(i).optString("qualityStatus"))))n++;
        return n;
    }
    public static int reviewLimitations(JSONObject b){int n=0;JSONArray cs=b.optJSONArray("chapters");if(cs!=null)for(int i=0;i<cs.length();i++){JSONObject c=cs.optJSONObject(i),limits=c==null?null:c.optJSONObject("reviewLimitations");if(limits!=null&&limits.length()>0)n++;}return n;}
    public static String reviewNote(JSONObject b){int n=reviewLimitations(b);return n==0?"":"审校说明："+n+"章存在未完成的审校记录，已保留说明并自动继续；未完成的检查不代表审校通过，之后的独立复核以各次结果为准。";}
    public static String export(JSONObject b, boolean markdown) {
        StringBuilder s=new StringBuilder();String h=markdown?"# ":"";
        s.append(h).append(b.optString("title")).append("\n\n");
        JSONArray cs=b.optJSONArray("chapters");
        if(cs!=null)for(int i=0;i<cs.length();i++){
            JSONObject c=cs.optJSONObject(i);
            if(c.optString("text").isEmpty())continue;
            s.append(markdown?"## ":"").append("第").append(i+1).append("章 ").append(c.optString("title"));
            if(!c.optBoolean("done"))s.append("（待检查）");
            else if("unchecked".equals(c.optString("qualityStatus")))s.append("（审校未完成）");
            else if("warnings".equals(c.optString("qualityStatus")))s.append("（留有检查提醒）");
            s.append("\n\n").append(c.optString("text")).append("\n\n");
        }
        return s.toString();
    }
    public static String tail(String s, int limit) {return s.length()>limit?s.substring(s.length()-limit):s;}
    public static void log(JSONObject b,String message) throws JSONException {
        JSONArray old=b.optJSONArray("log"),a=new JSONArray();
        int start=old==null?0:Math.max(0,old.length()-99);
        if(old!=null)for(int i=start;i<old.length();i++)a.put(old.get(i));
        a.put(new JSONObject().put("time",System.currentTimeMillis()).put("message",message));b.put("log",a);
    }
}
