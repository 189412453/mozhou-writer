package cn.mozhou.writer;
import org.json.*;
import java.util.*;

public final class EngineTest {
    static int assertions;
    static void check(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
    static String paragraph(){StringBuilder s=new StringBuilder();for(int i=0;i<60;i++)s.append("林舟收好钥匙，沿着河堤向旧书店走去。窗内的灯还亮着。\n");return s.toString();}
    static JSONObject book(int n)throws Exception{return Book.create("小镇书店寻人故事，主角最终和姐姐重逢，线索是钥匙。","克制、自然，以行动推进。",n,1000,200);}
    static class Fake implements Engine.Host {
        JSONObject b,saved;int calls,drafts,revisions,finalChecks,failOn=-1;boolean badPlan,invalid,cancel,badReview,repairFails;
        List<String> tasks=new ArrayList<>();
        Fake(JSONObject b){this.b=b;}
        public boolean cancelled(){return cancel;}
        public void checkpoint(JSONObject book)throws Exception{saved=new JSONObject(book.toString());}
        public String request(String system,String user,int max)throws Exception{
            calls++;tasks.add(user);if(calls==failOn)throw new Exception("simulated connection lost");
            if(invalid){invalid=false;return "not json";}
            if(user.contains("生成全书创作设定"))return new JSONObject().put("title","河堤旧书店").put("synopsis","寻找姐姐").put("world","现代小镇").put("characters","林舟，寻找姐姐").put("ending","兄妹团聚").put("voice","短句、动作").toString();
            if(user.contains("将全书分成")){
                JSONArray a=new JSONArray();for(int i=0;i<(b.optInt("count")+9)/10;i++)a.put(new JSONObject().put("title","卷"+i).put("goal","找到线索并团聚"));return new JSONObject().put("volumes",a).toString();}
            if(user.contains("细化第")){
                int begin=b.getJSONArray("chapters").length()+1,end=Math.min(begin+9,b.getInt("count"));JSONArray a=new JSONArray();
                for(int i=begin;i<=end;i++)a.put(new JSONObject().put("number",badPlan?99:i).put("title","寻找"+i).put("beats","林舟抵达书店，检查钥匙"));return new JSONObject().put("chapters",a).toString();}
            if(user.contains("写完整一章正文")){drafts++;return new JSONObject().put("text",paragraph()).toString();}
            if(user.contains("查找人名"))return "{\"issues\":[]}";
            if(user.contains("根据具体问题修订")){revisions++;return new JSONObject().put("text",paragraph()+"他推开了门。").toString();}
            if(user.contains("必须修复："))return new JSONObject().put("text",paragraph()+"这次他没有离开。").toString();
            if(user.contains("ok必须false")){
                finalChecks++;return new JSONObject().put("ok",!badReview||(finalChecks>1&&!repairFails)).put("issues",badReview&&(finalChecks==1||repairFails)?new JSONArray().put("钥匙前后矛盾"):new JSONArray()).toString();}
            if(user.contains("提取后续写作必须记住"))return "{\"summary\":\"林舟已抵达书店，钥匙仍在口袋，夜间。\"}";
            if(user.contains("完结检查"))return "{\"report\":\"摘要显示结局完成，仍需人工通读正文。\"}";
            throw new AssertionError("unknown prompt "+user.substring(Math.max(0,user.length()-150)));
        }
    }
    public static void main(String[] args)throws Exception{
        JSONObject b=book(12);Fake f=new Fake(b);new Engine(f,b,8192,false).run();
        check(Book.completed(b)==12,"all chapters completed");check(b.getJSONArray("arcs").length()==2,"two volumes");
        check("已完结".equals(b.getString("status")),"finished status");check(f.drafts==12,"one draft per chapter");check(f.revisions==12,"one revision per chapter");
        check(!b.getString("audit").isEmpty(),"ending report");check(Book.export(b,false).contains("第12章"),"export all chapters");
        int calls=f.calls;new Engine(f,b,8192,false).run();check(f.calls==calls,"idempotent completed run");
        b=book(2);f=new Fake(b);int iterations=0;while(!"已完结".equals(b.optString("status"))){int before=f.calls;new Engine(f,b,8192,true).run();check(f.calls-before<=1,"single mode at most one request");if(++iterations>40)throw new AssertionError("single mode loops");}
        check(f.drafts==2,"single mode resume no duplicate drafts");
        b=book(2);f=new Fake(b);f.failOn=6;try{new Engine(f,b,8192,false).run();throw new AssertionError("must fail");}catch(Exception e){check(e.getMessage().contains("simulated"),"simulated request failed");}
        check(!f.saved.getJSONArray("chapters").getJSONObject(0).optString("draft").isEmpty(),"draft durable before failure");
        int drafts=f.drafts;f.failOn=-1;new Engine(f,b,8192,false).run();check(f.drafts==drafts+1,"resumed without regenerating first draft");
        b=book(1);f=new Fake(b);f.badPlan=true;try{new Engine(f,b,8192,false).run();throw new AssertionError("plan must fail");}catch(Exception expected){check(b.getJSONArray("chapters").length()==0,"invalid plan not committed");}
        f.badPlan=false;new Engine(f,b,8192,false).run();check(Book.completed(b)==1,"plan retry succeeds");
        b=book(1);f=new Fake(b);f.invalid=true;new Engine(f,b,8192,true).run();
        check(f.calls==2&&!b.getString("bible").isEmpty(),"invalid response retried once in the same stage");check(Book.completed(b)==0,"format retry does not skip stages");
        new Engine(f,b,8192,false).run();check(Book.completed(b)==1,"invalid response recoverable");
        b=book(1);Fake alwaysInvalid=new Fake(b){@Override public String request(String system,String user,int max)throws Exception{calls++;return "{broken";}};
        try{new Engine(alwaysInvalid,b,8192,false).run();throw new AssertionError("persistent invalid JSON must stop");}catch(Exception expected){check(expected.getMessage().contains("连续两次"),"bounded JSON retries explain failure");}
        check(alwaysInvalid.calls==2&&b.getString("bible").isEmpty(),"persistent malformed response cannot commit partial setting");
        b=book(1);f=new Fake(b);f.badReview=true;new Engine(f,b,8192,false).run();check(f.finalChecks==2,"failed check causes one repair and recheck");check(Book.completed(b)==1,"repair completed");
        b=book(1);f=new Fake(b);f.badReview=true;f.repairFails=true;try{new Engine(f,b,8192,false).run();throw new AssertionError("unresolved issues must stop");}catch(Exception expected){check(expected.getMessage().contains("二次修订"),"persistent issues stop");}
        check(Book.completed(b)==0,"unreviewed text not marked done");check(f.finalChecks==2,"no unlimited repair loop");
        b=book(1);f=new Fake(b);f.cancel=true;try{new Engine(f,b,8192,false).run();throw new AssertionError("cancel must stop");}catch(InterruptedException expected){check(f.calls==0,"cancel before request");}
        check(Engine.parse("```json\n{\"a\":1}\n```").getInt("a")==1,"fenced json accepted");
        System.out.println("PASS: "+assertions+" assertions; full-book, single-step, durable resume, invalid plans/JSON, repair limits, cancellation and export.");
    }
}
