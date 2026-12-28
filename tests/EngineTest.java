package cn.mozhou.writer;
import org.json.*;
import java.util.*;

public final class EngineTest {
    static int assertions;
    static void check(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
    static String paragraph(){StringBuilder s=new StringBuilder();for(int i=0;i<60;i++)s.append("林舟收好钥匙，沿着河堤向旧书店走去。窗内的灯还亮着。\n");return s.toString();}
    static JSONObject book(int n)throws Exception{return Book.create("小镇书店寻人故事，主角最终和姐姐重逢，线索是钥匙。","克制、自然，以行动推进。",n,1000,200);}
    static class Fake implements Engine.Host {
        JSONObject b,saved;int calls,drafts,revisions,finalChecks,extraRepairs,rewrites,failOn=-1,passAfter=0;boolean badPlan,invalid,cancel,badReview,repairFails;
        int[] issueCounts;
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
            if(user.contains("自动定向修复：")){extraRepairs++;return new JSONObject().put("text",paragraph()+"定向修复稿"+extraRepairs).toString();}
            if(user.contains("自动重写本章：")){rewrites++;return new JSONObject().put("text",paragraph()+"完整重写稿").toString();}
            if(user.contains("ok必须false")){
                finalChecks++;boolean ok=passAfter>0?finalChecks>=passAfter:!badReview||(finalChecks>1&&!repairFails);JSONArray issues=new JSONArray();
                if(!ok){int n=issueCounts==null?1:issueCounts[Math.min(finalChecks-1,issueCounts.length-1)];for(int i=0;i<n;i++)issues.put("钥匙前后矛盾"+i);}
                return new JSONObject().put("ok",ok).put("issues",issues).put("suggestions",new JSONArray().put("可选润色")).toString();}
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
        b=book(2);f=new Fake(b);f.badReview=true;f.repairFails=true;new Engine(f,b,8192,false).run();
        check(Book.completed(b)==2&&"已完结".equals(b.optString("status")),"persistent issues never require human approval or block next chapter");
        check(f.finalChecks==10&&f.extraRepairs==4&&f.rewrites==2,"bounded two targeted repairs plus one rewrite per blocked chapter");
        check(Book.warnings(b)==2,"unresolved chapters are counted honestly");
        JSONObject chapter=b.getJSONArray("chapters").getJSONObject(0);
        check(!chapter.getJSONObject("finalReview").getBoolean("ok")&&"warnings".equals(chapter.optString("qualityStatus")),"completion does not fabricate review success");
        check(chapter.getJSONObject("autoRecovery").getJSONArray("attempts").length()==3,"all automatic drafts and audits retained");
        check(!chapter.optString("summary").isEmpty()&&chapter.optString("draft").equals(paragraph().trim()),"original draft and factual memory retained");
        check(b.optString("audit").contains("第1章")&&b.optString("audit").contains("第2章"),"ending report includes unresolved issues for all chapters");
        check(Book.export(b,false).contains("留有检查提醒")&&Book.export(b,true).contains("留有检查提醒"),"exports preserve warning label");
        calls=f.calls;new Engine(f,b,8192,false).run();check(f.calls==calls,"completed warning chapters are idempotent");
        for(int success=3;success<=5;success++){
            b=book(1);f=new Fake(b);f.passAfter=success;new Engine(f,b,8192,false).run();chapter=b.getJSONArray("chapters").getJSONObject(0);
            check(f.finalChecks==success&&Book.completed(b)==1,"automatic recovery stops promptly on success round "+success);
            check("passed".equals(chapter.optString("qualityStatus"))&&Book.warnings(b)==0,"successful recovery has no unresolved warning "+success);
            check(chapter.getJSONObject("finalReview").getBoolean("ok"),"final review belongs to passing candidate "+success);
        }
        b=book(1);f=new Fake(b);f.badReview=true;f.repairFails=true;f.issueCounts=new int[]{3,3,1,4,2};new Engine(f,b,8192,false).run();chapter=b.getJSONArray("chapters").getJSONObject(0);
        check(chapter.optString("text").endsWith("定向修复稿1"),"least reported unresolved issues selects earlier candidate over worse rewrite");
        check(chapter.getJSONObject("finalReview").getJSONArray("issues").length()==1&&chapter.getJSONObject("autoRecovery").getInt("selectedRound")==1,"selected text and audit stay paired");
        String memoryTask="";for(String task:f.tasks)if(task.contains("提取后续写作必须记住"))memoryTask=task;
        check(memoryTask.contains("定向修复稿1")&&!memoryTask.contains("完整重写稿"),"memory comes from selected candidate rather than rejected rewrite");
        b=book(1);f=new Fake(b);f.badReview=true;f.repairFails=true;
        for(int i=0;i<9;i++)new Engine(f,b,8192,true).run();
        chapter=b.getJSONArray("chapters").getJSONObject(0);
        check(chapter.has("recheck")&&!chapter.has("autoRecovery"),"fixture matches old twice-revised blocked checkpoint");
        b=new JSONObject(b.toString());f=new Fake(b);f.badReview=true;f.repairFails=true;new Engine(f,b,8192,false).run();
        check(Book.completed(b)==1&&f.drafts==0&&f.revisions==0,"legacy book resumes automatically without losing or regenerating initial work");
        b=book(1);f=new Fake(b);f.badReview=true;f.repairFails=true;iterations=0;
        while(!"已完结".equals(b.optString("status"))){int before=f.calls;new Engine(f,b,8192,true).run();check(f.calls-before<=1,"each recovery single-step executes at most one request");b=new JSONObject(b.toString());f.b=b;if(++iterations>40)throw new AssertionError("recovery single-step loops");}
        check(f.finalChecks==5&&f.extraRepairs==2&&f.rewrites==1,"single-step durable resume never duplicates repairs or audits");
        // Interrupt at every request in the new recovery path, then restore persisted JSON.
        for(int failure=10;failure<=16;failure++){
            b=book(1);f=new Fake(b);f.badReview=true;f.repairFails=true;f.failOn=failure;
            try{new Engine(f,b,8192,false).run();throw new AssertionError("injected failure must stop");}catch(Exception e){check(e.getMessage().contains("simulated"),"injected recovery request failure "+failure);}
            b=new JSONObject(f.saved.toString());Fake resumed=new Fake(b);resumed.badReview=true;resumed.repairFails=true;new Engine(resumed,b,8192,false).run();
            check(Book.completed(b)==1&&resumed.drafts==0,"restored recovery completes without new initial draft "+failure);
            check(b.getJSONArray("chapters").getJSONObject(0).getJSONObject("autoRecovery").getJSONArray("attempts").length()==3,"restored attempts not duplicated "+failure);
        }
        b=book(1);b.put("budget",10);Fake budgeted=new Fake(b){@Override public String request(String system,String user,int max)throws Exception{if(calls>=b.optInt("budget"))throw new Exception("budget limit");return super.request(system,user,max);}};
        budgeted.badReview=true;budgeted.repairFails=true;
        try{new Engine(budgeted,b,8192,false).run();throw new AssertionError("budget must stop");}catch(Exception e){check(e.getMessage().equals("budget limit"),"automatic recovery still honors request budget");}
        check(budgeted.calls==10&&Book.completed(b)==0,"budget cannot silently mark unfinished review as complete");
        b.put("budget",200);new Engine(budgeted,b,8192,false).run();check(Book.completed(b)==1&&budgeted.extraRepairs==2,"increased budget resumes pending audit without repeated repair");
        b=book(1);Fake paused=new Fake(b){@Override public void checkpoint(JSONObject book)throws Exception{super.checkpoint(book);if(book.optString("step").contains("自动修复稿1已保存"))cancel=true;}};
        paused.badReview=true;paused.repairFails=true;
        try{new Engine(paused,b,8192,false).run();throw new AssertionError("pause must stop");}catch(InterruptedException e){check(Book.completed(b)==0,"pause after repair keeps chapter unfinished");}
        b=new JSONObject(paused.saved.toString());f=new Fake(b);f.badReview=true;f.repairFails=true;new Engine(f,b,8192,false).run();
        check(Book.completed(b)==1&&f.extraRepairs==1&&f.rewrites==1,"pause resumes saved repair at its missing audit");
        b=book(1);Fake shortRepair=new Fake(b){@Override public String request(String system,String user,int max)throws Exception{if(user.contains("自动定向修复："))return "{\"text\":\"过短正文\"}";return super.request(system,user,max);}};
        shortRepair.badReview=true;shortRepair.repairFails=true;
        try{new Engine(shortRepair,b,8192,false).run();throw new AssertionError("invalid repair must stop");}catch(Exception e){check(e.getMessage().contains("字数"),"invalid replacement is rejected before commit");}
        chapter=b.getJSONArray("chapters").getJSONObject(0);
        check(chapter.optString("text").endsWith("这次他没有离开。")&&chapter.getJSONObject("autoRecovery").getJSONArray("attempts").length()==0,"invalid repair cannot overwrite saved valid prose");
        check(Book.completed(b)==0&&Book.warnings(b)==0,"invalid output does not falsely count as completed warning chapter");
        b=book(1);f=new Fake(b);f.cancel=true;try{new Engine(f,b,8192,false).run();throw new AssertionError("cancel must stop");}catch(InterruptedException expected){check(f.calls==0,"cancel before request");}
        check(Engine.parse("```json\n{\"a\":1}\n```").getInt("a")==1,"fenced json accepted");
        System.out.println("PASS: "+assertions+" assertions; full-book, single-step, durable resume, invalid plans/JSON, repair limits, cancellation and export.");
    }
}
