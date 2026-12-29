package cn.mozhou.writer;
import org.json.*;
import java.util.*;

public final class AuditRecoveryTest {
    static int assertions;
    static void check(boolean yes,String why){assertions++;if(!yes)throw new AssertionError(why);}
    static JSONObject fixture(String stage)throws Exception{
        JSONObject b=EngineTest.book(252);b.put("budget",4600).put("bible","原创小镇书店设定").put("arcs",new JSONArray().put(new JSONObject().put("title","终卷").put("goal","线索收束")));
        JSONArray cs=b.getJSONArray("chapters");for(int i=0;i<251;i++)cs.put(new JSONObject().put("number",i+1).put("title","既有章节"+i).put("beats","已有规划").put("draft","已有初稿"+i).put("text","已有正文"+i).put("summary","已有记忆"+i).put("done",true));
        JSONObject c=new JSONObject().put("number",252).put("title","书店重逢").put("beats","沿河到书店").put("draft",EngineTest.paragraph()).put("text",EngineTest.paragraph()+"BASE候选");cs.put(c);
        if(!stage.equals("review")&&!stage.equals("all"))c.put("review",new JSONObject().put("issues",new JSONArray())).put("revised",true);
        if(stage.equals("recheck")||stage.equals("extra"))c.put("verified",new JSONObject().put("ok",false).put("issues",new JSONArray().put("钥匙位置前后不符"))).put("repaired",true);
        if(stage.equals("extra"))c.put("recheck",new JSONObject().put("ok",false).put("issues",new JSONArray().put("仍需补齐钥匙去向")));
        if(stage.equals("ending"))c.put("verified",new JSONObject().put("ok",true).put("issues",new JSONArray())).put("finalReview",new JSONObject().put("ok",true).put("issues",new JSONArray())).put("qualityStatus","passed").put("summary","书店重逢").put("done",true);
        return b;
    }
    static String previous(JSONObject b)throws Exception{JSONArray a=new JSONArray();for(int i=0;i<251;i++)a.put(b.getJSONArray("chapters").get(i));return a.toString();}
    static class Model extends EngineTest.Fake {
        String stage,kind;int full,compact,special;boolean pauseCompact,stopInitial,sawUnexpectedMax;
        Model(JSONObject b,String stage,String kind){super(b);this.stage=stage;this.kind=kind;}
        @Override public void checkpoint(JSONObject book)throws Exception{super.checkpoint(book);if(pauseCompact&&book.optString("step").contains("精简审校恢复"))cancel=true;if(stopInitial&&book.getJSONArray("chapters").getJSONObject(251).has("review")&&book.optString("step").equals("本章审校已保存"))cancel=true;}
        @Override public String request(String system,String user,int max)throws Exception{
            if(b.optInt("calls")>=b.optInt("budget"))throw new Exception("budget limit");b.put("calls",b.optInt("calls")+1);if(max!=8192)sawUnexpectedMax=true;
            boolean initial=user.contains("查找人名"),verified=user.contains("复核以下修订稿"),recheck=user.contains("复核完整正文是否仍有实质问题"),extra=user.contains("独立检查本次完整正文"),ending=user.contains("列出可能遗漏的伏笔和矛盾");
            boolean hit=stage.equals("review")?initial:stage.equals("verified")?verified:stage.equals("recheck")?recheck:stage.equals("extra")?extra:stage.equals("ending")?ending:initial||verified||recheck||extra;
            if(!hit)return super.request(system,user,max);
            calls++;tasks.add(user);special++;boolean shortRequest=user.contains("【精简审校响应】")||user.contains("【精简完结报告】");if(shortRequest)compact++;else full++;
            if(kind.equals("network")||(kind.equals("compactNetwork")&&shortRequest))throw new Exception("network lost");
            if(kind.equals("invalid"))return "{\"issues\":123}";
            if(kind.equals("always")||!shortRequest)throw Api.Failure.truncated(11);
            if(ending)return "{\"report\":\"仅检查了可见摘要和结尾；未逐字审阅全文。\"}";
            return "{\"ok\":true,\"issues\":[],\"incomplete\":true,\"reviewWarning\":\"model spoof\"}";
        }
    }
    public static void main(String[] args)throws Exception{
        for(String stage:new String[]{"review","verified","recheck","extra"})for(String kind:new String[]{"once","always"}){
            JSONObject b=fixture(stage);String prior=previous(b),draft=b.getJSONArray("chapters").getJSONObject(251).getString("draft"),base=b.getJSONArray("chapters").getJSONObject(251).getString("text");Model f=new Model(b,stage,kind);
            new Engine(f,b,8192,false).run();JSONObject c=b.getJSONArray("chapters").getJSONObject(251);
            check(Book.completed(b)==252&&"已完结".equals(b.optString("status")),"automatically finish after "+stage+" "+kind);
            check(prior.equals(previous(b))&&draft.equals(c.getString("draft")),"251 chapters and original draft preserved "+stage+" "+kind);
            check(f.full==1&&f.compact==1&&!f.sawUnexpectedMax,"one compact retry and unchanged output-token setting "+stage+" "+kind);
            check(!c.has("auditRecovery"),"completed recovery state cleared "+stage+" "+kind);
            if(kind.equals("once"))check("passed".equals(c.getString("qualityStatus"))&&!c.getJSONObject("finalReview").optBoolean("incomplete")&&Book.reviewLimitations(b)==0,"real compact success accepted; model cannot spoof incomplete flag "+stage);
            else {
                check(Book.reviewLimitations(b)==1&&b.getString("audit").contains("未完成"),"incomplete audit remains visible "+stage);
                if(stage.equals("review"))check(c.getJSONObject("review").optBoolean("incomplete")&&c.getJSONObject("review").getJSONArray("issues").length()==0,"initial failure records no invented story issue");
                if(stage.equals("verified"))check(f.extraRepairs==0&&c.has("recheck")&&"passed".equals(c.getString("qualityStatus")),"unknown audit skips speculative repair and uses independent recheck");
                if(stage.equals("recheck"))check("unchecked".equals(c.getString("qualityStatus"))&&!c.getJSONObject("finalReview").getBoolean("ok")&&Book.warnings(b)==1&&Book.export(b,false).contains("审校未完成"),"final unknown recheck never marked passed");
                if(stage.equals("extra"))check(base.equals(c.getString("text"))&&c.getJSONObject("autoRecovery").getInt("selectedRound")==0&&c.getJSONObject("finalReview").getJSONArray("issues").length()==1,"unknown audit with empty issues cannot beat checked baseline candidate");
            }
        }
        JSONObject b=fixture("all");Model f=new Model(b,"all","always");new Engine(f,b,8192,false).run();JSONObject c=b.getJSONArray("chapters").getJSONObject(251);
        check(f.special==6&&f.extraRepairs==0&&f.rewrites==0&&Book.completed(b)==252,"all chapter audits unavailable has finite calls and no speculative repair loop");
        check("unchecked".equals(c.optString("qualityStatus"))&&!c.getJSONObject("finalReview").getBoolean("ok"),"all unavailable never becomes a false pass");
        for(String stage:new String[]{"review","verified","recheck","extra"}){
            b=fixture(stage);f=new Model(b,stage,"once");f.pauseCompact=true;
            try{new Engine(f,b,8192,false).run();throw new AssertionError("pause required");}catch(InterruptedException expected){check(f.full==1&&f.compact==0,"pause before compact request "+stage);}
            b=new JSONObject(f.saved.toString());check(b.getJSONArray("chapters").getJSONObject(251).has("auditRecovery"),"compact checkpoint durable "+stage);
            Model resumed=new Model(b,stage,"once");new Engine(resumed,b,8192,false).run();check(resumed.full==0&&resumed.compact==1&&Book.completed(b)==252,"resume only compact pending audit "+stage);
        }
        b=fixture("review");b.put("budget",1);f=new Model(b,"review","once");
        try{new Engine(f,b,8192,false).run();throw new AssertionError("budget required");}catch(Exception expected){check(expected.getMessage().equals("budget limit")&&f.full==1&&f.compact==0,"compact retry obeys original budget");}
        check(Book.completed(b)==251&&!b.getJSONArray("chapters").getJSONObject(251).has("review"),"budget is not disguised as an incomplete review");
        b.put("budget",4600);Model resumed=new Model(b,"review","once");new Engine(resumed,b,8192,false).run();check(resumed.full==0&&resumed.compact==1,"raising budget resumes saved compact request");
        for(String kind:new String[]{"network","compactNetwork"}){
            b=fixture("review");f=new Model(b,"review",kind);try{new Engine(f,b,8192,false).run();throw new AssertionError("network required");}catch(Exception expected){check(expected.getMessage().equals("network lost"),"network propagated "+kind);}
            c=b.getJSONArray("chapters").getJSONObject(251);check(!c.has("review")&&!c.has("reviewLimitations")&&Book.completed(b)==251,"network never becomes review fallback "+kind);
        }
        b=fixture("recheck");f=new Model(b,"recheck","invalid");new Engine(f,b,8192,false).run();
        check(f.full==2&&f.compact==1&&"unchecked".equals(b.getJSONArray("chapters").getJSONObject(251).optString("qualityStatus")),"two malformed responses plus one compact attempt are bounded and explicit");
        b=fixture("review");f=new Model(b,"review","always");new Engine(f,b,8192,true).run();
        check(f.special==2&&Book.completed(b)==251&&b.getJSONArray("chapters").getJSONObject(251).getJSONObject("review").optBoolean("incomplete"),"single-step saves exactly one audit stage including compact retry");
        for(String kind:new String[]{"once","always"}){
            b=fixture("ending");f=new Model(b,"ending",kind);new Engine(f,b,8192,false).run();
            check(f.full==1&&f.compact==1&&"已完结".equals(b.optString("status")),"ending review has bounded compact recovery "+kind);
            check((kind.equals("always")?"local_notice":"model").equals(b.optString("auditSource")),"ending report source explicit "+kind);
            if(kind.equals("always"))check(b.has("auditWarning")&&b.getString("audit").contains("不能据此声称"),"missing final report not called a successful full-book audit");
            int calls=f.calls;new Engine(f,b,8192,false).run();check(f.calls==calls,"completed ending fallback idempotent "+kind);
        }
        System.out.println("PASS: "+assertions+" audit recovery assertions; all four audit stages, compact checkpoints, 251 chapters, no false passes, candidate selection, budgets, network and final reports. No real API used.");
    }
}
