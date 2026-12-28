package cn.mozhou.writer;

import org.json.*;
import java.io.*;

/** SSE framing and accumulation, independent of Android and the UI. */
public final class StreamReply {
    static final int MAX_LINE_CHARS=256*1024,MAX_EVENT_CHARS=1024*1024,MAX_TEXT_CHARS=1024*1024,MAX_THINKING_CHARS=4*1024*1024;
    static final long MAX_WIRE_CHARS=64L*1024*1024;
    public interface Observer {void update(int textChars,int thinkingChars);default void mode(boolean streaming){}}
    public interface Control {void check()throws Exception;}
    public final StringBuilder text=new StringBuilder();
    public String finish="";
    public long tokens;
    private int thinking;
    private void event(String data,Observer observer)throws Exception {
        if(data.trim().isEmpty()||"[DONE]".equals(data.trim()))return;
        JSONObject object=new JSONObject(data);
        if(object.optJSONObject("error")!=null)throw new Api.Failure("模型流式接口返回错误，当前阶段未提交。",true);
        JSONObject usage=object.optJSONObject("usage");if(usage!=null)tokens=Math.max(tokens,usage.optLong("total_tokens",0));
        JSONArray choices=object.optJSONArray("choices");
        if(choices!=null&&choices.length()>0){JSONObject choice=choices.getJSONObject(0),delta=choice.optJSONObject("delta");
            if(delta!=null){
                Object content=delta.opt("content");if(content instanceof String){
                    String part=(String)content;if(part.length()>MAX_TEXT_CHARS-text.length())throw new Api.Failure("模型正文超过接收上限（1048576字符），当前阶段未提交。请降低输出上限或每章字数。",false);
                    text.append(part);
                }
                Object reasoning=delta.opt("reasoning_content");if(reasoning instanceof String){
                    int count=((String)reasoning).length();if(count>MAX_THINKING_CHARS-thinking)throw new Api.Failure("模型思考输出超过接收上限，当前阶段未提交。可在支持的模型上关闭深度思考或调整输出上限。",false);
                    thinking+=count;
                }
            }
            if(!choice.isNull("finish_reason"))finish=choice.optString("finish_reason","");
        }
        if(observer!=null)observer.update(text.length(),thinking);
    }
    public static StreamReply read(InputStream input,Observer observer,Control control)throws Exception {
        StreamReply result=new StreamReply();StringBuilder event=new StringBuilder();
        try(Reader reader=new InputStreamReader(input,"UTF-8")){String line;BoundedLines lines=new BoundedLines(reader,control);
            while(true){control.check();line=lines.next();if(line==null)break;
                if(line.isEmpty()){
                    String data=event.toString();event.setLength(0);if("[DONE]".equals(data.trim()))break;
                    result.event(data,observer);
                }else if(line.startsWith("data:")){
                    String data=line.substring(5);if(data.startsWith(" "))data=data.substring(1);
                    int separator=event.length()>0?1:0;
                    if(data.length()>MAX_EVENT_CHARS-event.length()-separator)throw Api.Failure.streamLimit("流式单事件超过接收边界，当前阶段未提交。");
                    if(separator>0)event.append('\n');event.append(data);
                }
            }
            if(event.length()>0)result.event(event.toString(),observer);
        }
        control.check();
        if(result.finish.isEmpty())throw new Api.Failure("流式响应未完整结束，当前阶段未提交；可继续重试。",true);
        return result;
    }
    /** Bounds allocations before a newline arrives; protocol bytes are not novel text. */
    private static final class BoundedLines {
        final Reader reader;final Control control;final char[] buffer=new char[8192];int pos,end;boolean skipLf;long wire;
        BoundedLines(Reader reader,Control control){this.reader=reader;this.control=control;}
        String next()throws Exception{
            StringBuilder line=new StringBuilder();
            while(true){
                if(pos==end){control.check();end=reader.read(buffer);pos=0;if(end<0)return line.length()==0?null:line.toString();if(end==0)continue;}
                char ch=buffer[pos++];
                if(++wire>MAX_WIRE_CHARS)throw Api.Failure.streamLimit("流式累计协议数据超过接收边界，当前阶段未提交。");
                if(skipLf){skipLf=false;if(ch=='\n')continue;}
                if(ch=='\r'){skipLf=true;return line.toString();}
                if(ch=='\n')return line.toString();
                if(line.length()>=MAX_LINE_CHARS)throw Api.Failure.streamLimit("流式单行超过接收边界，当前阶段未提交。");
                line.append(ch);
            }
        }
    }
    private StreamReply(){}
}
