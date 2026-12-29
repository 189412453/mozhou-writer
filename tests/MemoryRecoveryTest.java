package cn.mozhou.writer;
import org.json.*;
import java.io.*;
import java.util.*;

public final class MemoryRecoveryTest {
    static int assertions;
    static void check(boolean yes,String why){assertions++;if(!yes)throw new AssertionError(why);}
    static String repeat(String s,int n){StringBuilder out=new StringBuilder();for(int i=0;i<n;i++)out.append(s);return out.toString();}
    static JSONObject fixture()throws Exception{
        JSONObject b=EngineTest.book(121);b.put("premise","PREMISE_SENTINEL").put("bible","BIBLE_SENTINEL").put("arcs",new JSONArray().put(new JSONObject().put("title","PLANNING_SENTINEL").put("goal","收束")));
        JSONArray cs=b.getJSONArray("chapters");for(int i=0;i<119;i++)cs.put(new JSONObject().put("number",i+1).put("title","既有章节"+i).put("beats","既有规划").put("draft","既有初稿"+i).put("text","既有正文"+i).put("summary","既有记忆"+i).put("done",true));
        String prose="本章事实MARK120：她抵达书店，把钥匙交给姐姐。\n"+EngineTest.paragraph()+"\n她和姐姐在书店门口告别，约好次日见面。";
        cs.put(new JSONObject().put("number",120).put("title","告别").put("beats","书店告别").put("draft",prose).put("text",prose).put("review",new JSONObject().put("issues",new JSONArray())).put("revised",true).put("verified",new JSONObject().put("ok",true).put("issues",new JSONArray())));
        cs.put(new JSONObject().put("number",121).put("title","重逢").put("beats","次日见面"));
        JSONObject r=ReferenceBook.load("test-reference.txt",new ByteArrayInputStream(EngineTest.paragraph().getBytes("UTF-8")));for(int i=0;i<r.getJSONArray("chunks").length();i++)r.getJSONArray("notes").put("已分析");r.remove("analysisVersion");r.put("profile","REFERENCE_PROFILE_SENTINEL");b.put("reference",r);return b;
    }
    static String prior(JSONObject b)throws Exception{JSONArray a=new JSONArray();for(int i=0;i<119;i++)a.put(b.getJSONArray("chapters").get(i));return a.toString();}
    static class Model extends EngineTest.Fake {
        String shape;int memories;boolean pauseAfterMemory,cancelCorrection,network,truncate;List<String> memoryTasks=new ArrayList<>();
        Model(JSONObject b,String shape){super(b);this.shape=shape;}
        @Override public void checkpoint(JSONObject book)throws Exception{
            super.checkpoint(book);
            if(cancelCorrection&&book.optString("step").contains("结构纠正"))cancel=true;
            if(pauseAfterMemory&&book.getJSONArray("chapters").getJSONObject(119).optBoolean("done")&&!book.getJSONArray("chapters").getJSONObject(120).optBoolean("done"))cancel=true;
        }
        @Override public String request(String system,String user,int max)throws Exception{
            if(b.optInt("calls")>=b.optInt("budget"))throw new Exception("budget limit");b.put("calls",b.optInt("calls")+1);
            if(user.contains("提取后续写作必须记住")&&user.contains("本章事实MARK120")){
                calls++;tasks.add(user);memories++;memoryTasks.add(user);
                if(network)throw new Exception("network lost");if(truncate)throw Api.Failure.truncated(7);
                if(shape.equals("json"))return "{broken";
                if(shape.equals("missing"))return "{\"report\":\"不是摘要\"}";
                if(shape.equals("null"))return "{\"summary\":null}";
                if(shape.equals("empty"))return "{\"summary\":{}}";
                if(shape.equals("primitive"))return "{\"summary\":true}";
                if(shape.equals("long"))return new JSONObject().put("summary",repeat("无依据的长摘要",400)).toString();
                JSONObject facts=new JSONObject().put("人物","她与姐姐").put("位置","书店门口").put("物品","钥匙交给姐姐").put("时间","约定次日见面");
                if(shape.equals("object"))return new JSONObject().put("summary",facts).toString();
                if(shape.equals("array"))return new JSONObject().put("summary",new JSONArray().put(facts).put("约定次日见面")).toString();
                if(shape.equals("alias"))return new JSONObject().put("chapter_summary",facts).toString();
                return "{\"summary\":\"她把钥匙交给姐姐，在书店门口约定次日见面。\"}";
            }
            return super.request(system,user,max);
        }
    }
    public static void main(String[] args)throws Exception{
        for(String shape:new String[]{"normal","object","array","alias","missing","null","empty","primitive","long","json"}){
            JSONObject b=fixture();String previous=prior(b),reference=b.getJSONObject("reference").toString(),prose=b.getJSONArray("chapters").getJSONObject(119).getString("text");Model f=new Model(b,shape);
            new Engine(f,b,8192,false).run();JSONObject c=b.getJSONArray("chapters").getJSONObject(119);boolean fallback=Arrays.asList("missing","null","empty","primitive","long","json").contains(shape);
            check(Book.completed(b)==121&&"已完结".equals(b.optString("status")),"memory format cannot block next chapter "+shape);
            check(previous.equals(prior(b))&&reference.equals(b.getJSONObject("reference").toString()),"119 chapters and reference preserved "+shape);
            check(prose.equals(c.getString("text"))&&prose.equals(c.getString("draft")),"final and original text unchanged "+shape);
            check(f.memories==(fallback?2:1),"bounded memory calls "+shape);
            String task=f.memoryTasks.get(0);check(!task.contains("PREMISE_SENTINEL")&&!task.contains("BIBLE_SENTINEL")&&!task.contains("PLANNING_SENTINEL")&&!task.contains("REFERENCE_PROFILE_SENTINEL"),"memory sees only final prose, no irrelevant creative context "+shape);
            if(fallback){
                check("local_excerpt".equals(c.getString("summarySource"))&&c.has("summaryWarning"),"fallback source and limitation marked "+shape);
                check(c.getString("summary").equals(ChapterMemory.excerpt(prose))&&c.getString("summary").length()<=1600,"local memory quotes actual source within bound "+shape);
                check(ChapterMemory.excerpts(b)==1&&b.getString("audit").contains("原文摘录"),"fallback visible in final report "+shape);
                check(f.tasks.stream().anyMatch(x->x.contains("【本章规划】第121章")&&x.contains("本章原文摘录")),"following chapter gets labeled excerpt "+shape);
            }else check("model".equals(c.getString("summarySource"))&&!c.has("summaryWarning")&&ChapterMemory.excerpts(b)==0,"valid memory not degraded "+shape);
        }
        JSONObject b=fixture();Model f=new Model(b,"missing");f.pauseAfterMemory=true;
        try{new Engine(f,b,8192,false).run();throw new AssertionError("pause required");}catch(InterruptedException expected){check(true,"pause after memory checkpoint");}
        b=new JSONObject(f.saved.toString());String summary=b.getJSONArray("chapters").getJSONObject(119).getString("summary");Model resumed=new Model(b,"missing");new Engine(resumed,b,8192,false).run();
        check(resumed.memories==0&&Book.completed(b)==121&&summary.equals(b.getJSONArray("chapters").getJSONObject(119).getString("summary")),"durable fallback not regenerated after restart");
        for(String mode:new String[]{"budget","network","cancel"}){
            b=fixture();f=new Model(b,"missing");if(mode.equals("budget"))b.put("budget",1);if(mode.equals("network"))f.network=true;if(mode.equals("cancel"))f.cancelCorrection=true;
            try{new Engine(f,b,8192,false).run();throw new AssertionError("must stop "+mode);}catch(Exception expected){check(expected.getMessage().contains(mode.equals("budget")?"budget":mode.equals("network")?"network":"已暂停"),"real control failure propagated "+mode);}
            JSONObject c=b.getJSONArray("chapters").getJSONObject(119);check(f.memories==1&&!c.has("summary")&&!c.has("summarySource")&&!c.optBoolean("done")&&Book.completed(b)==119,"control failure not disguised by excerpt fallback "+mode);
        }
        b=fixture();f=new Model(b,"normal");f.truncate=true;new Engine(f,b,8192,false).run();
        check(f.memories==1&&Book.completed(b)==121&&"local_excerpt".equals(b.getJSONArray("chapters").getJSONObject(119).getString("summarySource")),"truncated memory discards partial JSON and uses labeled source excerpt");
        for(String key:new String[]{"summary","chapter_summary","story_memory","memory","facts","摘要","章节摘要","故事记忆"}){
            JSONObject r=new JSONObject().put(key,new JSONObject().put("location","书店").put("inventory",new JSONArray().put("钥匙")));
            check(ChapterMemory.normalize(r).contains("钥匙")&&r.optBoolean("summaryFormatNormalized")==true,"explicit memory alias preserves facts "+key);
        }
        for(String prose:new String[]{"短正文",repeat("中文段落。",1000),repeat("文😀",1000),repeat("😀",1000)}){
            String excerpt=ChapterMemory.excerpt(prose);check(excerpt.length()<=1600&&excerpt.contains("非完整状态摘要"),"excerpt bound and provenance");
            boolean valid=true;for(int i=0;i<excerpt.length();i++)if(Character.isSurrogate(excerpt.charAt(i))){if(!Character.isHighSurrogate(excerpt.charAt(i))||i+1>=excerpt.length()||!Character.isLowSurrogate(excerpt.charAt(i+1))){valid=false;break;}i++;}check(valid,"excerpt never splits surrogate pair");
        }
        System.out.println("PASS: "+assertions+" memory recovery assertions; structured summaries, isolated context, marked extractive fallback, 119 chapters, restart, budgets, cancellation and Unicode. No real API used.");
    }
}
