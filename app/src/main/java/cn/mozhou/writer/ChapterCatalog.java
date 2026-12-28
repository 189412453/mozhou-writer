package cn.mozhou.writer;

import org.json.*;

/** View-only catalog: future rows must never become persisted plans. */
public final class ChapterCatalog {
    public static final int PAGE_SIZE=20;
    public static int pages(int total){return Math.max(1,(total+PAGE_SIZE-1)/PAGE_SIZE);}
    public static int page(int chapter,int total){return (Math.max(1,Math.min(total,chapter))-1)/PAGE_SIZE;}
    public static int start(int page,int total){return Math.max(0,Math.min(pages(total)-1,page))*PAGE_SIZE;}
    public static int end(int page,int total){return Math.min(total,start(page,total)+PAGE_SIZE);}
    public static String state(JSONObject b,int index){
        JSONArray cs=b.optJSONArray("chapters");JSONObject c=cs==null?null:cs.optJSONObject(index);
        if(c==null)return "尚未规划 · 自动写作到达此处时生成";
        if(c.optBoolean("done"))return "已完成"+("warnings".equals(c.optString("qualityStatus"))?" · 留有检查提醒":"")+" · "+c.optString("text").length()+" 字";
        return c.optString("text").isEmpty()?"已规划 · 待写作":"写作 / 检查中 · "+c.optString("text").length()+" 字";
    }
}
