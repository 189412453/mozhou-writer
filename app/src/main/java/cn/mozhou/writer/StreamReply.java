package cn.mozhou.writer;

import org.json.*;
import java.io.*;

/** SSE framing and accumulation, independent of Android and the UI. */
public final class StreamReply {
    public interface Observer {void update(int textChars,int thinkingChars);default void mode(boolean streaming){}}
    public interface Control {void check()throws Exception;}
    public final StringBuilder text=new StringBuilder();
    public String finish="";
    public long tokens;
    private int thinking,received;
    private void event(String data,Observer observer)throws Exception {
        if(data.trim().isEmpty()||"[DONE]".equals(data.trim()))return;
        JSONObject object=new JSONObject(data);
        if(object.optJSONObject("error")!=null)throw new Api.Failure("模型流式接口返回错误，当前阶段未提交。",true);
        JSONObject usage=object.optJSONObject("usage");if(usage!=null)tokens=Math.max(tokens,usage.optLong("total_tokens",0));
        JSONArray choices=object.optJSONArray("choices");
        if(choices!=null&&choices.length()>0){JSONObject choice=choices.getJSONObject(0),delta=choice.optJSONObject("delta");
            if(delta!=null){
                Object content=delta.opt("content");if(content instanceof String)text.append((String)content);
                thinking+=delta.optString("reasoning_content","").length();
            }
            if(!choice.isNull("finish_reason"))finish=choice.optString("finish_reason","");
        }
        if(observer!=null)observer.update(text.length(),thinking);
    }
    public static StreamReply read(InputStream input,Observer observer,Control control)throws Exception {
        StreamReply result=new StreamReply();StringBuilder event=new StringBuilder();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(input,"UTF-8"))){String line;
            while(true){control.check();line=reader.readLine();if(line==null)break;
                result.received+=line.length();if(result.received>4*1024*1024)throw new Api.Failure("流式响应过大，当前阶段未提交。",false);
                if(observer!=null)observer.update(result.text.length(),result.thinking);
                if(line.isEmpty()){
                    String data=event.toString();event.setLength(0);if("[DONE]".equals(data.trim()))break;
                    result.event(data,observer);
                }else if(line.startsWith("data:")){
                    if(event.length()>0)event.append('\n');String data=line.substring(5);if(data.startsWith(" "))data=data.substring(1);event.append(data);
                }
            }
            if(event.length()>0)result.event(event.toString(),observer);
        }
        control.check();
        if(result.finish.isEmpty())throw new Api.Failure("流式响应未完整结束，当前阶段未提交；可继续重试。",true);
        return result;
    }
    private StreamReply(){}
}
