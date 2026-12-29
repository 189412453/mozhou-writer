package cn.mozhou.writer;
import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Regression for the 437--1750 validation failure after shortening a segment. */
public final class SegmentRecoveryTest {
    static int assertions;
    static void check(boolean v,String why){assertions++;if(!v)throw new AssertionError(why);}
    static String text(int n){StringBuilder s=new StringBuilder();while(s.length()<n)s.append("她沿河走到书店，推开门。\n");return s.substring(0,n);}
    static JSONObject book(int count)throws Exception{
        JSONObject b=EngineTest.book(count);b.put("words",3500).put("bible","河边小镇的书店").put("arcs",new JSONArray().put(new JSONObject().put("title","寻找").put("goal","重逢")));
        for(int i=0;i<count;i++){JSONObject c=new JSONObject().put("number",i+1).put("title","书店"+i).put("beats","沿河找到旧书店");if(i<count-1)c.put("done",true).put("draft","旧稿"+i).put("text","保留正文"+i).put("summary","找到线索"+i);b.getJSONArray("chapters").put(c);}
        return b;
    }
    static class Model extends EngineTest.Fake {
        boolean wholeTruncated,partTruncated,shorten=true,badJson,alwaysTruncate;
        int length=300,pauseAt=-1,failAt=-1,wholeRequests,partRequests;
        List<Integer> received=new ArrayList<>();JSONObject lastRecovery;
        Model(JSONObject b){super(b);}
        @Override public void checkpoint(JSONObject book)throws Exception{
            super.checkpoint(book);JSONObject r=book.optJSONObject("textRecovery");if(r!=null)lastRecovery=new JSONObject(r.toString());
            if(r!=null&&r.getJSONArray("parts").length()==pauseAt&&book.optString("step").endsWith("已保存"))cancel=true;
        }
        @Override public String request(String system,String user,int max)throws Exception{
            if(b.optInt("calls")>=b.optInt("budget"))throw new Exception("budget limit");b.put("calls",b.optInt("calls")+1);
            if(user.contains("【分段生成完整正文】")){
                calls++;tasks.add(user);partRequests++;Matcher m=Pattern.compile("当前只返回第(\\d+)部分").matcher(user);if(!m.find())throw new AssertionError("missing part");int part=Integer.parseInt(m.group(1));
                if(part==failAt)throw new Exception("connection lost");
                if(alwaysTruncate||(shorten&&part==2&&!partTruncated)){partTruncated=true;throw Api.Failure.truncated(1);}
                received.add(part);if(badJson)return "{broken";
                return new JSONObject().put("text",text(shorten&&part==1?850:length)).toString();
            }
            if(user.contains("写完整一章正文")&&!wholeTruncated){calls++;tasks.add(user);wholeTruncated=true;wholeRequests++;throw Api.Failure.truncated(1);}
            return super.request(system,user,max);
        }
    }
    public static void main(String[] args)throws Exception{
        JSONObject b=book(63);String old=b.getJSONArray("chapters").getJSONObject(0).toString();Model f=new Model(b);f.pauseAt=2;
        try{new Engine(f,b,8192,false).run();throw new AssertionError("pause required");}catch(InterruptedException e){check(true,"pause after shortened part");}
        JSONObject recovery=b.getJSONObject("textRecovery");
        check(recovery.getInt("segmentWords")==437,"shortened target persisted");
        check(recovery.getJSONArray("parts").length()==2&&recovery.getJSONArray("parts").getString(1).length()==300,"300-character complete part accepted with shortened target");
        check(recovery.getJSONArray("partGoals").getInt(0)==875&&recovery.getJSONArray("partGoals").getInt(1)==437,"each saved part retains its own validation target");
        check(recovery.getInt("count")>4&&recovery.getInt("count")<=12,"shortening redistributes remaining chapter to bounded parts");
        check(f.tasks.stream().anyMatch(x->x.contains("约437字，允许145—1311字")),"retry prompt and validator use matching reduced bounds");
        check(f.partRequests==3,"shortened valid JSON does not trigger unnecessary structure retry");
        check(Book.completed(b)==62&&old.equals(b.getJSONArray("chapters").getJSONObject(0).toString()),"62 completed chapters unchanged during recovery");
        b=new JSONObject(f.saved.toString());Model resumed=new Model(b);new Engine(resumed,b,8192,false).run();
        check(resumed.wholeRequests==0&&resumed.received.get(0)==3,"JSON restore skips whole request and saved parts");
        check(Book.completed(b)==63&&!b.has("textRecovery"),"remaining parts assemble and full workflow finishes");
        check(old.equals(b.getJSONArray("chapters").getJSONObject(0).toString()),"completed chapter survives full continuation exactly");
        check(b.getJSONArray("chapters").getJSONObject(62).getString("draft").startsWith(text(850)+"\n\n"+text(300)),"assembled prose keeps saved parts without trimming");
        b=book(1);f=new Model(b);f.shorten=false;new Engine(f,b,8192,false).run();
        check(f.partRequests==4&&Book.completed(b)==1,"valid 300-character parts below old 437 minimum continue automatically");
        check(b.getJSONArray("chapters").getJSONObject(0).getString("draft").length()>=3500/3,"assembled chapter still passes whole-chapter minimum");
        b=book(1);f=new Model(b);f.pauseAt=1;try{new Engine(f,b,8192,false).run();}catch(InterruptedException expected){}
        recovery=b.getJSONObject("textRecovery");recovery.remove("segmentWords");recovery.remove("partGoals");recovery.remove("version");
        String legacy=recovery.getJSONArray("parts").getString(0);resumed=new Model(b);new Engine(resumed,b,8192,false).run();
        check(resumed.wholeRequests==0&&resumed.received.get(0)==2&&Book.completed(b)==1,"legacy 1.3.1 checkpoint migrates and resumes");
        check(b.getJSONArray("chapters").getJSONObject(0).getString("draft").startsWith(legacy),"legacy saved prose kept exactly");
        for(boolean malformed:new boolean[]{false,true}){
            b=book(1);f=new Model(b);f.shorten=false;f.length=20;f.badJson=malformed;
            try{new Engine(f,b,8192,false).run();throw new AssertionError("invalid response must fail");}catch(Exception e){
                check(e.getMessage().contains(malformed?"JSON 格式":"实际20字"),"malformed JSON and length mismatch distinguished");
                if(!malformed)check(!e.getMessage().contains("完整 JSON"),"valid JSON length error no longer mislabeled JSON failure");
            }
            check(f.partRequests==2&&b.getJSONObject("textRecovery").getJSONArray("parts").length()==0,"invalid parts have bounded retries and never commit");
        }
        b=book(1);f=new Model(b);f.alwaysTruncate=true;
        try{new Engine(f,b,8192,false).run();throw new AssertionError("truncation required");}catch(Api.Failure e){check(e.outputTruncated,"repeated truncation preserves transport classification");}
        check(f.partRequests==2&&b.getJSONObject("textRecovery").getInt("segmentWords")==437,"failed shortened retry keeps new goal for next resume");
        resumed=new Model(b);resumed.shorten=false;new Engine(resumed,b,8192,false).run();
        check(resumed.tasks.stream().filter(x->x.contains("【分段生成完整正文】")).findFirst().get().contains("约437字"),"restart does not reset shortened segment to 875");
        check(Book.completed(b)==1,"truncated part resumes from saved reduced goal");
        b=book(1);b.put("budget",3);f=new Model(b);
        try{new Engine(f,b,8192,false).run();throw new AssertionError("budget required");}catch(Exception e){check(e.getMessage().equals("budget limit"),"budget still stops adaptive recovery");}
        check(b.optInt("calls")==3&&b.getJSONObject("textRecovery").getJSONArray("parts").length()==1,"budget preserves completed segment only");
        System.out.println("PASS: "+assertions+" segment recovery assertions; actual shortened bounds, old checkpoints, 62 completed chapters, durable goals, restart, budget and finite failures. No real API used.");
    }
}
