package cn.mozhou.writer;

import org.json.*;
import java.io.*;
import java.util.*;

public final class StreamingRuntimeTest {
    static int assertions;
    static void check(boolean result,String reason){assertions++;if(!result)throw new AssertionError(reason);}
    interface Work {void run()throws Exception;}
    static void fails(Work work,String reason)throws Exception{try{work.run();throw new AssertionError(reason);}catch(AssertionError e){throw e;}catch(Exception expected){assertions++;}}
    static String event(JSONObject object){return "data: "+object+"\n\n";}
    static JSONObject chunk(String content,String reasoning,Object finish)throws Exception {
        JSONObject delta=new JSONObject();if(content!=null)delta.put("content",content);if(reasoning!=null)delta.put("reasoning_content",reasoning);
        return new JSONObject().put("choices",new JSONArray().put(new JSONObject().put("delta",delta).put("finish_reason",finish==null?JSONObject.NULL:finish)));
    }
    static StreamReply read(String s,StreamReply.Observer observer)throws Exception{return StreamReply.read(new ByteArrayInputStream(s.getBytes("UTF-8")),observer,()->{});}
    static String[] power(boolean enable,int initial,boolean active,String uid)throws Exception {
        String mock="w="+initial+"\nid(){ echo "+uid+"; }\n"+
            "cmd(){ [ \"$1\" = deviceidle ] && [ \"$2\" = whitelist ] || return 1; case \"$3\" in +*) w=1;; -*) w=0;; '') if [ \"$w\" = 1 ]; then echo 'user,cn.mozhou.writer,10000'; fi;; esac; return 0; }\n"+
            "am(){ return "+(active?0:1)+"; }\n";
        Process process=new ProcessBuilder("sh","-c",mock+RootPowerScript.build("cn.mozhou.writer",enable)+"\nprintf 'STATE=%s\\n' \"$w\"\n").redirectErrorStream(true).start();
        String out=Api.read(process.getInputStream(),8192);int code=process.waitFor();return new String[]{out,""+code};
    }
    public static void main(String[] args)throws Exception {
        JSONObject value=new JSONObject().put("text","他说：\"{保留括号}\"。\n下一行。").put("nested",new JSONObject().put("ok",true));
        check(JsonOutput.parse("说明文字\n```json\n"+value+"\n```\n结束").getString("text").equals(value.getString("text")),"prefix, fence and escaped braces preserve text");
        check(JsonOutput.parse("<think>非JSON的说明</think>"+value).getJSONObject("nested").getBoolean("ok"),"complete thought wrapper ignored");
        check(JsonOutput.parse("{not json}\n"+value).getString("text").equals(value.getString("text")),"invalid explanation braces skipped");
        fails(()->JsonOutput.parse("{\"outer\":{\"ok\":true},\"text\":\"incomplete"),"incomplete outer object cannot be replaced by nested complete object");
        fails(()->JsonOutput.parse("["+value+"]"),"array is not a complete required object");
        fails(()->JsonOutput.parse("<think>not finished"),"unfinished reasoning not committed");
        int[] observed={0,0,0};
        String stream=": heartbeat\n\n"+event(chunk(null,"思考",null))+event(chunk("{\"text\":\"",null,null))+event(chunk("完整正文\"}",null,null))+event(chunk(null,null,"stop"))+
            event(new JSONObject().put("choices",new JSONArray()).put("usage",new JSONObject().put("total_tokens",123)))+"data: [DONE]\n\n";
        StreamReply reply=read(stream,(text,thinking)->{observed[0]++;observed[1]=text;observed[2]=thinking;});
        check(reply.text.toString().equals("{\"text\":\"完整正文\"}"),"streamed JSON assembled exactly");
        check(reply.tokens==123&&reply.finish.equals("stop"),"terminal finish and usage accepted");
        check(observed[0]>4&&observed[1]==reply.text.length()&&observed[2]==2,"actual text and thinking counts reported while receiving");
        String multiline="data: {\"choices\": [\n"+"data: {\"delta\":{\"content\":\"OK\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n";
        check(read(multiline,null).text.toString().equals("OK"),"multiline SSE event supported");
        fails(()->read(event(chunk("partial",null,null)),null),"disconnect without finish rejected");
        fails(()->read(event(new JSONObject().put("error",new JSONObject().put("message","test"))),null),"stream error rejected");
        fails(()->StreamReply.read(new ByteArrayInputStream(stream.getBytes("UTF-8")),null,()->{throw new InterruptedException();}),"cancel checked before stream read");
        LiveProgress p=new LiveProgress("id","title","运行中","第10章 · 写作",3,20,15,200,900);
        String summary=p.summary("流式接收中",45,345,12,true,"Root 已授权");
        check(summary.contains("45 秒")&&summary.contains("345 / 思考 12 字符"),"notification renders real elapsed and counts");
        check(summary.contains("3 / 20 章")&&summary.contains("15 / 200 次"),"notification renders durable counters");
        check(!p.summary("",45,345,12,false,"Root 未开启").contains("本次请求"),"paused notification does not pretend request is active");
        String[] root=power(true,0,true,"0");check(root[1].equals("0")&&root[0].contains("ADDED")&&root[0].contains("ACTIVE_OK")&&root[0].contains("STATE=1"),"root whitelist added and verified in command simulation");
        root=power(true,1,true,"0");check(root[0].contains("EXISTING")&&!root[0].contains("ADDED"),"preexisting whitelist distinguishable from app-owned addition");
        root=power(false,1,true,"0");check(root[0].contains("REMOVED")&&root[0].contains("STATE=0"),"owned whitelist removal command works");
        root=power(true,0,false,"0");check(root[0].contains("ROOT_OK")&&!root[0].contains("ACTIVE_OK"),"partial power configuration not reported as full success");
        root=power(true,0,true,"1000");check(root[1].equals("20")&&!root[0].contains("ROOT_OK"),"unprivileged root attempt rejected");
        fails(()->RootPowerScript.build("cn.writer; unwanted",true),"package must be a literal safe identifier");
        System.out.println("PASS: "+assertions+" streaming/runtime assertions; framing, partial disconnect, JSON extraction, cancellation, real progress formatting and isolated Root-command simulation. No actual Root or network used.");
    }
}
