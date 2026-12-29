package cn.mozhou.writer;

import org.json.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/** Exercises malformed-but-parseable model responses through the real persisted workflow. */
public final class SchemaRecoveryTest {
    static int assertions;
    static void check(boolean yes,String message){assertions++;if(!yes)throw new AssertionError(message);}
    interface Work {void run()throws Exception;}
    static void fails(Work work,String message)throws Exception{try{work.run();throw new AssertionError(message);}catch(AssertionError e){throw e;}catch(Exception e){check(e.getMessage().contains(message),"expected failure: "+message);}}
    static JSONObject fixture()throws Exception{
        JSONObject b=EngineTest.book(10);new Engine(new EngineTest.Fake(b),b,8192,false).run();
        b.put("count",20).put("status","需处理").put("audit","").put("budget",600).put("step","规划第11—20章");
        b.getJSONArray("arcs").put(new JSONObject().put("title","第二卷").put("goal","继续追查并完成结局"));
        JSONObject ref=ReferenceBook.load("original-test.txt",new ByteArrayInputStream(EngineTest.paragraph().getBytes("UTF-8")));
        for(int i=0;i<ref.getJSONArray("chunks").length();i++)ref.getJSONArray("notes").put("抽象特征已分析");
        ref.remove("analysisVersion");ref.put("profile","以具体行动推进原创故事").put("overview","原创测试书的节奏特点");
        b.put("reference",ref).put("referenceFocus","叙述节奏");return b;
    }
    static JSONArray plan(int start,int end)throws Exception{
        JSONArray a=new JSONArray();for(int n=start;n<=end;n++)a.put(new JSONObject().put("number",n).put("title","线索"+n).put("beats","调查新线索，人物作出选择，留下后续的因果线索。"));return a;
    }
    static class Model extends EngineTest.Fake {
        int batches,singles,badBatches,failNumber=-1,badSingle=-1;String shape="missing";boolean transportFailure,cancelOnCorrection;
        final List<Integer> generated=new ArrayList<>();
        Model(JSONObject b){super(b);}
        @Override public void checkpoint(JSONObject book)throws Exception{super.checkpoint(book);if(cancelOnCorrection&&book.optString("step").contains("结构纠正"))cancel=true;}
        @Override public String request(String system,String user,int max)throws Exception{
            if(b.optInt("calls")>=b.optInt("budget"))throw new Exception("budget limit");
            b.put("calls",b.optInt("calls")+1);
            Matcher m=Pattern.compile("细化第(\\d+)至(\\d+)章").matcher(user);
            if(!m.find())return super.request(system,user,max);
            calls++;tasks.add(user);int start=Integer.parseInt(m.group(1)),end=Integer.parseInt(m.group(2));
            if(transportFailure)throw new Exception("HTTP 401");
            JSONArray a=plan(start,end);
            if(end>start){batches++;if(batches<=badBatches){
                JSONObject row=a.getJSONObject(a.length()/2);
                if(shape.equals("missing"))row.remove("beats");
                if(shape.equals("empty"))row.put("beats"," \n ");
                if(shape.equals("null"))row.put("beats",JSONObject.NULL);
                if(shape.equals("wrong-type"))row.put("beats",42);
                if(shape.equals("title"))row.remove("title");
                if(shape.equals("number"))row.put("number",1);
                if(shape.equals("count"))a.remove(a.length()-1);
                if(shape.equals("json"))return "{\"chapters\":[";
                if(shape.equals("array"))row.put("beats",new JSONArray().put("抵达码头").put("发现线索并决定追查"));
                if(shape.equals("object"))row.put("beats",new JSONObject().put("场景","旧码头").put("行动",new JSONArray().put("追查线索").put("作出选择")));
                if(shape.equals("alias")){row.remove("beats");row.put("plot","调查线索并作出选择");}
                if(shape.equals("flags"))row.put("done",true).put("summary","伪造进度").put("text","不是正文");
            }}else{
                singles++;if(start==failNumber)throw new Exception("network disconnected");
                if(start==badSingle)a.getJSONObject(0).remove("beats");else generated.add(start);
            }
            return new JSONObject().put("chapters",a).toString();
        }
    }
    public static void main(String[] args)throws Exception{
        JSONObject source=fixture();String old=source.getJSONArray("chapters").toString(),reference=source.getJSONObject("reference").toString();
        for(String shape:new String[]{"missing","empty","null","wrong-type","title","number","count","json"}){
            JSONObject b=new JSONObject(source.toString());Model f=new Model(b);f.badBatches=1;f.shape=shape;
            new Engine(f,b,8192,true).run();
            check(f.batches==2&&f.singles==0,"invalid "+shape+" batch corrected automatically once");
            check(b.getJSONArray("chapters").length()==20&&Book.completed(b)==10,"corrected "+shape+" plan commits without fabricating completion");
            check(f.tasks.get(1).contains("自动纠正响应"),"correction prompt explains failed schema "+shape);
            JSONArray first=new JSONArray();for(int i=0;i<10;i++)first.put(b.getJSONArray("chapters").getJSONObject(i));
            check(first.toString().equals(old)&&b.getJSONObject("reference").toString().equals(reference),"prior prose and reference untouched "+shape);
        }
        for(String shape:new String[]{"array","object","alias","flags"}){
            JSONObject b=new JSONObject(source.toString());Model f=new Model(b);f.badBatches=1;f.shape=shape;new Engine(f,b,8192,true).run();
            JSONObject c=b.getJSONArray("chapters").getJSONObject(15);
            check(f.batches==1&&c.get("beats") instanceof String&&!c.getString("beats").isEmpty(),"safe content normalization needs no retry "+shape);
            check(!c.has("done")&&!c.has("summary")&&!c.has("text"),"model cannot inject workflow state "+shape);
            if(shape.equals("array"))check(c.getString("beats").contains("抵达码头"),"array content preserved");
            if(shape.equals("object"))check(c.getString("beats").contains("旧码头")&&c.getString("beats").contains("追查线索"),"object content preserved");
        }
        JSONObject b=new JSONObject(source.toString());Model f=new Model(b);f.badBatches=2;new Engine(f,b,8192,true).run();
        check(f.batches==2&&f.singles==1&&b.getJSONArray("chapters").length()==11,"failed batch switches to one chapter and saves a checkpoint");
        check(b.has("planningRecovery")&&Book.completed(b)==10,"fallback does not prematurely write or finish planned chapters");
        for(int n=12;n<=20;n++){
            b=new JSONObject(b.toString());f.b=b;int before=f.calls;new Engine(f,b,8192,true).run();
            check(f.calls-before==1&&b.getJSONArray("chapters").length()==n,"serialized single-step resumes exactly next plan "+n);
        }
        check(!b.has("planningRecovery")&&new HashSet<Integer>(f.generated).size()==10,"completed range clears recovery state without duplicate plans");
        String lastTask=f.tasks.get(f.tasks.size()-1);check(lastTask.contains("线索11")&&lastTask.contains("线索19"),"later single plans receive saved earlier plans for continuity");
        int before=f.drafts;new Engine(f,b,8192,false).run();check(Book.completed(b)==20&&f.drafts-before==10,"fallback finishes whole book without regenerating first ten chapters");
        for(int failure=11;failure<=20;failure++){
            b=new JSONObject(source.toString());f=new Model(b);f.badBatches=2;f.failNumber=failure;final JSONObject interrupted=b;final Model model=f;
            fails(()->new Engine(model,interrupted,8192,false).run(),"network disconnected");
            check(b.getJSONArray("chapters").length()==failure-1,"valid earlier single plans durable before disconnect "+failure);
            b=new JSONObject(f.saved.toString());Model resumed=new Model(b);new Engine(resumed,b,8192,false).run();
            check(resumed.batches==0&&resumed.singles==21-failure&&Book.completed(b)==20,"resume generates only missing plans "+failure);
        }
        b=new JSONObject(source.toString());f=new Model(b);f.badBatches=2;f.badSingle=11;final JSONObject invalid=b;final Model invalidModel=f;
        fails(()->new Engine(invalidModel,invalid,8192,false).run(),"连续两次");
        check(f.calls==4&&b.getJSONArray("chapters").length()==10&&b.has("planningRecovery"),"persistent missing field has finite retries and no invented plot");
        f.badSingle=-1;new Engine(f,b,8192,false).run();check(Book.completed(b)==20&&f.batches==2,"later retry starts pending single range rather than another whole batch");
        b=new JSONObject(source.toString());b.put("budget",3);f=new Model(b);f.badBatches=2;final Model limited=f;final JSONObject budget=b;
        fails(()->new Engine(limited,budget,8192,false).run(),"budget limit");check(b.optInt("calls")==3&&b.getJSONArray("chapters").length()==11,"batch and individual attempts all obey original budget");
        b.put("budget",600);new Engine(f,b,8192,false).run();check(Book.completed(b)==20&&f.batches==2,"raising budget resumes missing individual plans");
        b=new JSONObject(source.toString());f=new Model(b);f.transportFailure=true;final JSONObject unauthorized=b;final Model transport=f;
        fails(()->new Engine(transport,unauthorized,8192,false).run(),"HTTP 401");check(f.calls==1&&!b.has("planningRecovery"),"authentication failure is not retried as model schema failure");
        b=new JSONObject(source.toString());f=new Model(b);f.badBatches=1;f.cancelOnCorrection=true;final JSONObject cancelled=b;final Model pausing=f;
        fails(()->new Engine(pausing,cancelled,8192,false).run(),"已暂停");check(f.calls==1&&b.getJSONArray("chapters").length()==10,"pause before correction prevents another charged request");
        b=new JSONObject(source.toString());b.put("count",286);f=new Model(b);new Engine(f,b,8192,true).run();
        check(f.tasks.get(0).contains("本批不是全书结尾")&&!f.tasks.get(0).contains("全书最后一章必须"),"middle batch in 286-chapter book must not be prompted to end the story");
        b=new JSONObject(source.toString());b.put("count",286);JSONArray completed=b.getJSONArray("chapters");
        for(int i=completed.length();i<280;i++)completed.put(new JSONObject(completed.getJSONObject(0).toString()).put("number",i+1));
        f=new Model(b);new Engine(f,b,8192,true).run();
        check(completed.length()==286&&Book.completed(b)==280&&f.calls==1,"final short batch has exactly six new plans and preserves completed chapters");
        check(f.tasks.get(0).contains("全书最后一章必须"),"ending constraint applies to actual final batch");
        // Field validation applies to setting, drafting, audits and memory, beyond chapter planning.
        b=EngineTest.book(1);EngineTest.Fake fields=new EngineTest.Fake(b){Set<String> once=new HashSet<>();
            @Override public String request(String system,String user,int max)throws Exception{
                String response=super.request(system,user,max);JSONObject r=new JSONObject(response);
                for(String key:new String[]{"voice","text","issues","ok","summary","report"})if(r.has(key)&&!once.contains(key)){once.add(key);r.remove(key);break;}
                return r.toString();
            }};
        new Engine(fields,b,8192,false).run();check(Book.completed(b)==1&&"已完结".equals(b.optString("status")),"missing fields across writing stages corrected before commit");
        System.out.println("PASS: "+assertions+" schema recovery assertions; missing beats, content normalization, atomic plans, fallback, budget, cancellation, interruptions and stage validation. No real API used.");
    }
}
