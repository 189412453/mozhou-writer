package cn.mozhou.writer;

import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.net.*;
import java.io.*;

public final class Api {
    public static final class Failure extends Exception {
        public final boolean retryable;
        public final String detail;
        Failure(String message,boolean retryable){this(message,retryable,"");}
        Failure(String message,boolean retryable,String detail){super(message);this.retryable=retryable;this.detail=detail;}
    }
    public static final class Result {
        public final String text;public final long tokens;
        Result(String t,long n){text=t;tokens=n;}
    }
    private volatile HttpsURLConnection active;
    private volatile boolean cancelled;
    public void cancel(){cancelled=true;HttpsURLConnection a=active;if(a!=null)a.disconnect();}
    public Result call(Settings s,String system,String user,int max)throws Exception {
        return call(s.request(),system,user,max);
    }
    public Result call(ApiRequest request,String system,String user,int max)throws Exception {
        if(cancelled)throw new InterruptedException("已暂停");
        HttpsURLConnection c=(HttpsURLConnection)new URL(request.base+"/chat/completions").openConnection();active=c;
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(25000);c.setReadTimeout(240000);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=utf-8");c.setRequestProperty("Authorization",request.authorization());
            JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",system)).put(new JSONObject().put("role","user").put("content",user));
            JSONObject payload=new JSONObject().put("model",request.model).put("messages",messages).put("max_tokens",max).put("stream",false);
            if(request.disableThinking)payload.put("thinking",new JSONObject().put("type","disabled"));
            byte[] data=payload.toString().getBytes("UTF-8");c.setFixedLengthStreamingMode(data.length);
            try(OutputStream out=c.getOutputStream()){out.write(data);}
            int code=c.getResponseCode();if(cancelled)throw new InterruptedException("已暂停");
            if(code!=200){
                String body="";try{InputStream err=c.getErrorStream();if(err!=null)body=read(err,64*1024);}catch(IOException ignored){}
                String id=c.getHeaderField("X-Request-Id");if(id==null)id=c.getHeaderField("X-Tt-Logid");
                throw new Failure(ApiErrors.describe(code,request.redact(body),request.redact(id)),code==429||code>=500,ApiErrors.detail(body,request));
            }
            String raw=read(c.getInputStream(),4*1024*1024);JSONObject response=new JSONObject(raw);
            JSONObject choice=response.getJSONArray("choices").getJSONObject(0);
            String finish=choice.optString("finish_reason");
            if("length".equals(finish))throw new Failure("模型输出达到上限而被截断，当前阶段未提交。请提高输出 Token 上限或降低每章字数。",false);
            if(!"stop".equals(finish))throw new Failure("模型未正常完成输出（"+finish+"）。当前进度已保存，请检查题材、模型与额度。",false);
            String text=choice.getJSONObject("message").optString("content","");
            if(text.trim().isEmpty())throw new Failure("模型没有返回正文。可尝试关闭深度思考或增加输出上限。",false);
            JSONObject usage=response.optJSONObject("usage");return new Result(text,usage==null?0:usage.optLong("total_tokens",0));
        }catch(SocketTimeoutException e){throw new Failure("API 请求超时；服务端可能已计费。",true);}
        catch(IOException e){if(cancelled)throw new InterruptedException("已暂停");throw new Failure("连接中断，请检查网络和 API 地址。",true);}
        finally{c.disconnect();active=null;}
    }
    public static String read(InputStream in,int limit)throws IOException{
        try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=input.read(buf))!=-1){if(out.size()+n>limit)throw new IOException("响应过大");out.write(buf,0,n);}return out.toString("UTF-8");
        }
    }
}
