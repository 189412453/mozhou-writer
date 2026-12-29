package cn.mozhou.writer;
import org.json.*;
import java.io.*;
import java.util.*;

public final class ReviewFormatTest {
    static int assertions;
    static void check(boolean value,String why){assertions++;if(!value)throw new AssertionError(why);}
    static JSONObject fixture(String stage)throws Exception{
        JSONObject b=EngineTest.book(87);b.put("bible","书店寻找线索").put("arcs",new JSONArray().put(new JSONObject().put("title","寻找").put("goal","团聚")));
        JSONArray cs=b.getJSONArray("chapters");for(int i=0;i<86;i++)cs.put(new JSONObject().put("number",i+1).put("title","线索"+i).put("beats","寻找").put("draft","初稿"+i).put("text","保留正文"+i).put("summary","线索"+i).put("done",true));
        JSONObject c=new JSONObject().put("number",87).put("title","重逢").put("beats","书店见面").put("draft",EngineTest.paragraph()).put("text",EngineTest.paragraph());cs.put(c);
        if(!stage.equals("initial"))c.put("review",new JSONObject().put("issues",new JSONArray())).put("revised",true);
        if(stage.equals("recheck")||stage.equals("recovery"))c.put("verified",new JSONObject().put("ok",false).put("issues",new JSONArray().put("人物位置前后不符"))).put("repaired",true);
        if(stage.equals("recovery"))c.put("recheck",new JSONObject().put("ok",false).put("issues",new JSONArray().put("仍需修复位置")));
        JSONObject ref=ReferenceBook.load("test-original.txt",new ByteArrayInputStream(EngineTest.paragraph().getBytes("UTF-8")));for(int i=0;i<ref.getJSONArray("chunks").length();i++)ref.getJSONArray("notes").put("已分析");ref.remove("analysisVersion");ref.put("profile","原创叙事节奏");b.put("reference",ref);
        return b;
    }
    static String oldChapters(JSONObject b)throws Exception{JSONArray a=new JSONArray();for(int i=0;i<86;i++)a.put(b.getJSONArray("chapters").get(i));return a.toString();}
    static class Model extends EngineTest.Fake {
        String stage,shape;int special;boolean disconnect;
        Model(JSONObject b,String stage,String shape){super(b);this.stage=stage;this.shape=shape;}
        @Override public String request(String system,String user,int max)throws Exception{
            if(b.optInt("calls")>=b.optInt("budget"))throw new Exception("budget limit");b.put("calls",b.optInt("calls")+1);
            boolean hit=stage.equals("initial")?user.contains("查找人名"):stage.equals("verified")?user.contains("复核以下修订稿"):stage.equals("recheck")?user.contains("复核完整正文是否仍有实质问题"):user.contains("独立检查本次完整正文");
            if(!hit)return super.request(system,user,max);
            special++;calls++;tasks.add(user);if(disconnect)throw new Exception("network lost");
            if(shape.equals("malformed"))return "{broken";
            JSONObject r=new JSONObject().put("ok",false);JSONObject issue=new JSONObject().put("problem","人物位置前后不符").put("quote","他仍在河堤").put("evidence","前文已进入书店").put("suggestion","补充离开书店的动作");
            if(shape.equals("objects"))r.put("issues",new JSONArray().put(issue));
            if(shape.equals("mixed"))r.put("issues",new JSONArray().put("  人物位置前后不符  ").put(issue).put("").put("\n ").put(JSONObject.NULL));
            if(shape.equals("blank"))r.put("ok",true).put("issues",new JSONArray().put("").put(" \n").put(JSONObject.NULL));
            if(shape.equals("nested"))r.put("issues",new JSONArray().put(new JSONArray().put(issue).put("补齐因果动作")));
            if(shape.equals("string"))r.put("issues","人物位置前后不符，补齐因果动作");
            if(shape.equals("object"))r.put("issues",issue.put("details",new JSONArray().put("时间线依据").put(new JSONObject().put("fix","补齐过渡"))));
            if(shape.equals("stringBool"))r.put("ok"," false ").put("issues",new JSONArray().put(issue));
            if(shape.equals("contradiction"))r.put("ok",true).put("issues",new JSONArray().put(issue));
            if(shape.equals("emptyObject"))r.put("issues",new JSONArray().put(new JSONObject()));
            if(shape.equals("primitive"))r.put("issues",new JSONArray().put(123));
            if(shape.equals("falseEmpty"))r.put("issues",new JSONArray().put(" "));
            if(shape.equals("missingOk"))r.remove("ok");
            if(shape.equals("missingIssues"))r.remove("issues");
            if(shape.equals("oversized"))r.put("issues",new JSONArray().put(String.join("",Collections.nCopies(16001,"字"))));
            if(shape.equals("deep")){JSONObject deep=issue;for(int i=0;i<6;i++)deep=new JSONObject().put("details",deep);r.put("issues",new JSONArray().put(deep));}
            return r.toString();
        }
    }
    static JSONObject audit(JSONObject b,String stage)throws Exception{
        JSONObject c=b.getJSONArray("chapters").getJSONObject(86);
        if(stage.equals("recovery"))return c.getJSONObject("autoRecovery").getJSONArray("attempts").getJSONObject(0).getJSONObject("audit");
        return c.getJSONObject(stage.equals("initial")?"review":stage);
    }
    public static void main(String[] args)throws Exception{
        for(String stage:new String[]{"initial","verified","recheck","recovery"})for(String shape:new String[]{"objects","mixed","blank","nested","string","object","stringBool","contradiction"}){
            JSONObject b=fixture(stage);String original=oldChapters(b),reference=b.getJSONObject("reference").toString();Model f=new Model(b,stage,shape);
            new Engine(f,b,8192,false).run();JSONObject a=audit(b,stage);JSONArray issues=a.getJSONArray("issues");
            check(Book.completed(b)==87&&"已完结".equals(b.optString("status")),stage+" "+shape+" completes automatically");
            for(int i=0;i<issues.length();i++)check(issues.get(i) instanceof String&&!issues.getString(i).trim().isEmpty(),"normalized strings for "+shape);
            check(oldChapters(b).equals(original)&&b.getJSONObject("reference").toString().equals(reference),"86 chapters and reference preserved for "+stage+" "+shape);
            if(shape.equals("objects"))check(issues.toString().contains("他仍在河堤")&&issues.toString().contains("补充离开书店的动作"),"quote, evidence and fix retained");
            if(shape.equals("blank"))check(issues.length()==0,"only blank/null padding removed");
            if(shape.equals("contradiction")&&!stage.equals("initial"))check(!a.getBoolean("ok"),"actual issue prevents false pass despite ok:true");
            if(!stage.equals("recovery"))check(f.special==1,"compatible issue format consumes no corrective API request");
        }
        for(String shape:new String[]{"emptyObject","primitive","falseEmpty","missingOk","missingIssues","oversized","deep","malformed"}){
            JSONObject b=fixture("recheck");String original=oldChapters(b),draft=b.getJSONArray("chapters").getJSONObject(86).getString("text");Model f=new Model(b,"recheck",shape);
            new Engine(f,b,8192,false).run();check(f.special==3,"invalid review receives one final compact retry "+shape);
            JSONObject c=b.getJSONArray("chapters").getJSONObject(86);
            check(c.getJSONObject("recheck").optBoolean("incomplete")&&!c.getJSONObject("recheck").getBoolean("ok")&&Book.completed(b)==87&&"unchecked".equals(c.optString("qualityStatus")),"invalid review recorded as incomplete, never passed "+shape);
            check(oldChapters(b).equals(original)&&c.getString("text").equals(draft),"existing text unchanged after rejection "+shape);
            b=new JSONObject(f.saved.toString());Model resumed=new Model(b,"recheck","objects");new Engine(resumed,b,8192,false).run();
            check(Book.completed(b)==87&&resumed.drafts==0&&resumed.revisions==0&&resumed.special==0,"serialized completed chapter does not regenerate a failed review "+shape);
        }
        JSONObject b=fixture("recheck");b.put("budget",1);Model f=new Model(b,"recheck","primitive");
        try{new Engine(f,b,8192,false).run();throw new AssertionError("budget bypassed");}catch(Exception e){check(e.getMessage().equals("budget limit"),"format correction obeys budget");}
        check(b.optInt("calls")==1&&Book.completed(b)==86,"no extra call beyond budget");
        b=fixture("recheck");f=new Model(b,"recheck","objects");f.disconnect=true;
        try{new Engine(f,b,8192,false).run();throw new AssertionError("network bypassed");}catch(Exception e){check(e.getMessage().equals("network lost")&&f.special==1,"network failure is not reclassified as review format");}
        System.out.println("PASS: "+assertions+" review format assertions; structured issues, padding, four audit stages, false-pass guards, 86 chapters, checkpoints, budgets and bounded invalid retries. No real API used.");
    }
}
