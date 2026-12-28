package cn.mozhou.writer;

import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.net.*;
import java.io.*;
import java.util.Locale;

public final class Api {
    public static final class Failure extends Exception {
        public final boolean retryable;
        public final String detail;
        public final boolean jsonUnsupported,streamUnsupported,streamOverflow,outputTruncated;
        public final long tokens;
        Failure(String message,boolean retryable){this(message,retryable,"");}
        Failure(String message,boolean retryable,String detail){this(message,retryable,detail,false,false);}
        Failure(String message,boolean retryable,String detail,boolean jsonUnsupported,boolean streamUnsupported){this(message,retryable,detail,jsonUnsupported,streamUnsupported,false);}
        private Failure(String message,boolean retryable,String detail,boolean jsonUnsupported,boolean streamUnsupported,boolean streamOverflow){this(message,retryable,detail,jsonUnsupported,streamUnsupported,streamOverflow,false,0);}
        private Failure(String message,boolean retryable,String detail,boolean jsonUnsupported,boolean streamUnsupported,boolean streamOverflow,boolean truncated,long tokens){super(message);this.retryable=retryable;this.detail=detail;this.jsonUnsupported=jsonUnsupported;this.streamUnsupported=streamUnsupported;this.streamOverflow=streamOverflow;this.outputTruncated=truncated;this.tokens=Math.max(0,tokens);}
        static Failure streamLimit(String message){return new Failure(message,true,"",false,false,true);}
        static Failure truncated(long tokens){return new Failure("模型输出达到上限而被截断，当前阶段未提交。",false,"",false,false,false,true,tokens);}
    }
    /** Shared by the writing service and transport tests; no retry or budget is implicit here. */
    public static final class Mode {
        public boolean streaming=true,structured=true;
        public boolean adapt(Failure failure){
            if(!failure.retryable)return false;boolean changed=false;
            if((failure.streamUnsupported||failure.streamOverflow)&&streaming){streaming=false;changed=true;}
            if(failure.jsonUnsupported&&structured){structured=false;changed=true;}
            return changed;
        }
    }
    public static final class Result {
        public final String text;public final long tokens;
        Result(String t,long n){text=t;tokens=n;}
    }
    private volatile HttpsURLConnection active;
    private volatile boolean cancelled;
    public void cancel(){cancelled=true;HttpsURLConnection c=active;if(c!=null)c.disconnect();}
    public Result call(Settings s,String system,String user,int max)throws Exception{return call(s.request(),system,user,max);}
    public Result call(ApiRequest request,String system,String user,int max)throws Exception{return call(request,system,user,max,false,false,null);}
    public Result call(ApiRequest request,String system,String user,int max,boolean stream,boolean json,StreamReply.Observer observer)throws Exception {
        if(cancelled)throw new InterruptedException("已暂停");
        HttpsURLConnection c=(HttpsURLConnection)new URL(request.base+"/chat/completions").openConnection();active=c;
        final long start=System.nanoTime();boolean responseStarted=false;
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(25000);c.setReadTimeout(stream?180000:600000);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=utf-8");c.setRequestProperty("Accept",stream?"text/event-stream":"application/json");c.setRequestProperty("Authorization",request.authorization());
            JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",system)).put(new JSONObject().put("role","user").put("content",user));
            JSONObject payload=new JSONObject().put("model",request.model).put("messages",messages).put("max_tokens",max).put("stream",stream);
            if(json)payload.put("response_format",new JSONObject().put("type","json_object"));
            if(stream)payload.put("stream_options",new JSONObject().put("include_usage",true));
            if(request.disableThinking)payload.put("thinking",new JSONObject().put("type","disabled"));
            byte[] data=payload.toString().getBytes("UTF-8");c.setFixedLengthStreamingMode(data.length);
            if(observer!=null)observer.update(0,0);
            try(OutputStream out=c.getOutputStream()){out.write(data);}
            int code=c.getResponseCode();if(cancelled)throw new InterruptedException("已暂停");
            if(code!=200){
                String body="";try{InputStream err=c.getErrorStream();if(err!=null)body=read(err,64*1024);}catch(IOException ignored){}
                String id=c.getHeaderField("X-Request-Id");if(id==null)id=c.getHeaderField("X-Tt-Logid");
                String lower=body.toLowerCase(Locale.ROOT);
                boolean jsonBad=json&&code==400&&(lower.contains("response_format")||lower.contains("json_object"));
                boolean streamBad=stream&&code==400&&(lower.contains("stream_options")||lower.contains("streaming")||lower.contains("stream"));
                throw new Failure(ApiErrors.describe(code,request.redact(body),request.redact(id)),jsonBad||streamBad||code==429||code>=500,ApiErrors.detail(body,request),jsonBad,streamBad);
            }
            responseStarted=true;String text,finish;long tokens;
            String contentType=c.getContentType();
            boolean streamResponse=stream&&(contentType==null||!contentType.toLowerCase(Locale.ROOT).contains("application/json"));
            if(observer!=null)observer.mode(streamResponse);
            if(streamResponse){
                StreamReply reply;
                try{reply=StreamReply.read(c.getInputStream(),observer,()->{
                    if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedException("已暂停");
                    long remaining=20*60*1000L-(System.nanoTime()-start)/1000000L;
                    if(remaining<=0)throw new Failure("本次请求超过20分钟，已停止；当前阶段未提交。",true);
                    c.setReadTimeout((int)Math.min(180000L,remaining));
                });}catch(JSONException malformed){throw new Failure("流式数据格式异常，当前阶段未提交。",true);}
                text=reply.text.toString();finish=reply.finish;tokens=reply.tokens;
            }else{
                c.setReadTimeout(600000);
                JSONObject response=new JSONObject(read(c.getInputStream(),4*1024*1024));
                JSONObject choice=response.getJSONArray("choices").getJSONObject(0);
                finish=choice.optString("finish_reason");text=choice.getJSONObject("message").optString("content","");
                JSONObject usage=response.optJSONObject("usage");tokens=usage==null?0:usage.optLong("total_tokens",0);
                if(observer!=null)observer.update(text.length(),0);
            }
            if("length".equals(finish))throw Failure.truncated(tokens);
            if(!"stop".equals(finish))throw new Failure("模型未正常完成输出（"+finish+"）。当前阶段未提交，请检查模型与额度。",false);
            if(text.trim().isEmpty())throw new Failure("模型没有返回正文。可尝试关闭深度思考或增加输出上限。",false);
            return new Result(text,tokens);
        }catch(SocketTimeoutException e){if(cancelled)throw new InterruptedException("已暂停");throw new Failure(!responseStarted?"API 连接或等待响应头超时；当前阶段未提交，服务端可能已计费。":stream?"API 流式接收连续3分钟无数据；当前阶段未提交，请检查网络。失败请求可能已计费。":"API 等待完整响应超时（10分钟）；当前阶段未提交，服务端可能已计费。",true);}
        catch(IOException e){if(cancelled)throw new InterruptedException("已暂停");throw new Failure("连接中断，当前阶段未提交，请检查网络和 API 地址。",true);}
        finally{c.disconnect();active=null;}
    }
    public static String read(InputStream in,int limit)throws IOException{
        try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=input.read(buf))!=-1){if(out.size()+n>limit)throw new IOException("响应过大");out.write(buf,0,n);}return out.toString("UTF-8");
        }
    }
}
