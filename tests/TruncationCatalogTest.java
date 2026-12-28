package cn.mozhou.writer;

import org.json.*;
import java.util.*;
import java.util.regex.*;

public final class TruncationCatalogTest {
    static int assertions;
    static void check(boolean yes,String message){assertions++;if(!yes)throw new AssertionError(message);}
    static class Model extends EngineTest.Fake {
        String trigger="写完整一章正文";boolean truncated,pauseAfterPart;int failAt=-1,truncatePart=-1;final List<Integer> parts=new ArrayList<>();int fullTruncations;
        Model(JSONObject b){super(b);}
        @Override public void checkpoint(JSONObject book)throws Exception{super.checkpoint(book);if(pauseAfterPart&&book.optString("step").contains("2/5已保存"))cancel=true;}
        @Override public String request(String system,String user,int max)throws Exception{
            if(b.optInt("calls")>=b.optInt("budget"))throw new Exception("budget limit");b.put("calls",b.optInt("calls")+1);
            if(user.contains("【分段生成完整正文】")){
                calls++;tasks.add(user);Matcher m=Pattern.compile("当前只返回第(\\d+)部分").matcher(user);if(!m.find())throw new AssertionError("part number absent");int part=Integer.parseInt(m.group(1));
                if(part==failAt)throw new Exception("connection lost");if(part==truncatePart)throw Api.Failure.truncated(8);
                parts.add(part);StringBuilder text=new StringBuilder("第"+part+"段：");for(int i=0;i<158;i++)text.append("场景继续。");return new JSONObject().put("text",text.toString()).toString();
            }
            if(!truncated&&user.contains(trigger)){calls++;tasks.add(user);truncated=true;fullTruncations++;throw Api.Failure.truncated(9);}
            return super.request(system,user,max);
        }
    }
    static JSONObject book()throws Exception{JSONObject b=EngineTest.book(1);b.put("words",4000);return b;}
    public static void main(String[] args)throws Exception{
        JSONObject b=book();Model f=new Model(b);new Engine(f,b,8192,false).run();
        JSONObject c=b.getJSONArray("chapters").getJSONObject(0);String draft=c.getString("draft");
        check(f.fullTruncations==1&&f.parts.equals(Arrays.asList(1,2,3,4,5)),"truncated whole chapter becomes five complete JSON parts");
        check(Book.completed(b)==1&&!b.has("textRecovery"),"whole assembled chapter commits and recovery checkpoint clears");
        check(draft.contains("第1段")&&draft.contains("第5段")&&!draft.contains("{\"text\""),"partial JSON is never mixed into prose");
        check(f.tasks.stream().filter(t->t.contains("当前只返回第3部分")).findFirst().get().contains("第2段"),"part context contains previously saved prose");
        int calls=f.calls;new Engine(f,b,8192,false).run();check(f.calls==calls,"completed recovery is idempotent");
        for(String trigger:new String[]{"根据具体问题修订","必须修复：","自动定向修复："}){
            b=book();f=new Model(b);f.trigger=trigger;if(!trigger.equals("根据具体问题修订")){f.badReview=true;if(trigger.equals("自动定向修复："))f.repairFails=true;}
            new Engine(f,b,8192,false).run();c=b.getJSONArray("chapters").getJSONObject(0);
            check(f.fullTruncations==1&&f.parts.size()==5&&Book.completed(b)==1,"truncation recovery applies to stage "+trigger);
            check(!b.has("textRecovery")&&!c.optString("draft").isEmpty(),"stage recovery retains initial draft "+trigger);
        }
        for(int fail=1;fail<=5;fail++){
            b=book();f=new Model(b);f.failAt=fail;
            try{new Engine(f,b,8192,false).run();throw new AssertionError("failure required");}catch(Exception e){check(e.getMessage().contains("connection lost"),"injected part failure "+fail);}
            check(b.getJSONObject("textRecovery").getJSONArray("parts").length()==fail-1&&Book.completed(b)==0,"only completed parts durable "+fail);
            b=new JSONObject(f.saved.toString());Model resumed=new Model(b);new Engine(resumed,b,8192,false).run();
            check(resumed.fullTruncations==0&&resumed.parts.size()==6-fail&&Book.completed(b)==1,"resume skips whole request and saved parts "+fail);
        }
        b=book();f=new Model(b);int iterations=0;
        while(!"已完结".equals(b.optString("status"))){int before=f.calls;try{new Engine(f,b,8192,true).run();}catch(InterruptedException expected){check(expected.getMessage().contains("单步执行"),"single-step part checkpoint pauses intentionally");}
            check(f.calls-before<=2,"single step performs one part plus possible initial truncation");b=new JSONObject(b.toString());f.b=b;if(++iterations>30)throw new AssertionError("single recovery loops");}
        check(new HashSet<Integer>(f.parts).size()==5&&f.parts.size()==5,"single-step never duplicates parts after JSON restore");
        b=book();b.put("budget",8);f=new Model(b);
        try{new Engine(f,b,8192,false).run();throw new AssertionError("budget required");}catch(Exception e){check(e.getMessage().equals("budget limit"),"parts honor original request budget");}
        check(b.optInt("calls")==8&&b.getJSONObject("textRecovery").getJSONArray("parts").length()==4,"budget saves first four parts without committing partial chapter");
        b.put("budget",200);new Engine(f,b,8192,false).run();check(Book.completed(b)==1&&f.parts.size()==5,"budget increase resumes only remaining part");
        b=book();f=new Model(b);f.pauseAfterPart=true;
        try{new Engine(f,b,8192,false).run();throw new AssertionError("pause required");}catch(InterruptedException expected){check(b.getJSONObject("textRecovery").getJSONArray("parts").length()==2,"pause keeps completed parts");}
        b=new JSONObject(f.saved.toString());Model resumed=new Model(b);new Engine(resumed,b,8192,false).run();check(resumed.parts.equals(Arrays.asList(3,4,5)),"user pause resumes exactly missing parts");
        b=book();f=new Model(b);f.truncatePart=2;
        try{new Engine(f,b,8192,false).run();throw new AssertionError("part must stop after finite truncations");}catch(Api.Failure expected){check(expected.outputTruncated&&b.getJSONObject("textRecovery").getJSONArray("parts").length()==1,"repeated truncated part preserves old progress and has finite retry");}
        check(f.tasks.stream().filter(t->t.contains("当前只返回第2部分")).count()==2,"a truncated part gets one shorter retry");
        JSONObject catalog=EngineTest.book(286);JSONArray plans=catalog.getJSONArray("chapters");for(int i=0;i<50;i++)plans.put(new JSONObject().put("number",i+1).put("title","计划"+(i+1)).put("beats","推进剧情").put("done",i<42).put("text",i<42?"已完成正文":""));
        String original=catalog.toString();check(ChapterCatalog.pages(286)==15&&ChapterCatalog.page(286,286)==14,"286 chapters span fifteen pages and last chapter is reachable");
        int rows=0;for(int p=0;p<ChapterCatalog.pages(286);p++)for(int i=ChapterCatalog.start(p,286);i<ChapterCatalog.end(p,286);i++){rows++;String state=ChapterCatalog.state(catalog,i);if(i==285)check(state.contains("尚未规划"),"future chapter 286 remains honest unplanned row");}
        check(rows==286&&original.equals(catalog.toString()),"catalog renders every target row without mutating saved plans");
        check(ChapterCatalog.state(catalog,41).contains("已完成")&&ChapterCatalog.state(catalog,42).contains("已规划")&&ChapterCatalog.state(catalog,50).contains("尚未规划"),"42 completed and 50 planned are distinct from total 286");
        check(ChapterCatalog.start(-3,286)==0&&ChapterCatalog.end(999,286)==286,"catalog page bounds are clamped");
        System.out.println("PASS: "+assertions+" truncation/catalog assertions; staged full and revised prose, interruptions, cancellation, budgets, single steps and all 286 catalog rows. No real API used.");
    }
}
