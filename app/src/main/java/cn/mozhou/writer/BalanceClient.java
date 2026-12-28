package cn.mozhou.writer;

import javax.net.ssl.HttpsURLConnection;
import java.net.*;
import java.io.*;
import java.util.*;

public final class BalanceClient {
    private volatile HttpsURLConnection active;private volatile boolean cancelled;
    public void cancel(){cancelled=true;HttpsURLConnection c=active;if(c!=null)c.disconnect();}
    public BalanceSnapshot query(BalanceRequest.Credentials credentials)throws Exception{
        try{return BalanceSnapshot.parse(execute(new BalanceRequest(credentials,System.currentTimeMillis())),System.currentTimeMillis());}
        catch(org.json.JSONException e){throw new Exception("余额响应格式不正确，保留上次结果。");}
    }
    public CallerIdentity identity(BalanceRequest.Credentials credentials)throws Exception{
        try{return CallerIdentity.parse(execute(BalanceRequest.identity(credentials,System.currentTimeMillis())),System.currentTimeMillis());}
        catch(org.json.JSONException e){throw new Exception("身份响应格式不正确，未核验调用账号。");}
    }
    private String execute(BalanceRequest request)throws Exception{
        if(cancelled)throw new InterruptedException();
        HttpsURLConnection c=(HttpsURLConnection)new URL(request.url).openConnection();active=c;
        try{
            if(cancelled)throw new InterruptedException();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(20000);c.setRequestMethod("POST");c.setDoOutput(true);
            for(Map.Entry<String,String> h:request.headers.entrySet())c.setRequestProperty(h.getKey(),h.getValue());
            c.setFixedLengthStreamingMode(request.body.length);if(cancelled)throw new InterruptedException();try(OutputStream out=c.getOutputStream()){out.write(request.body);}
            int status=c.getResponseCode();if(cancelled)throw new InterruptedException();
            if(status!=200)throw new Exception("官方查询失败（HTTP "+status+"），请检查 IAM AK/SK、只读查询权限及设备时间；上次余额未被覆盖。");
            String result=Api.read(c.getInputStream(),128*1024);
            if(cancelled)throw new InterruptedException();return result;
        }catch(InterruptedException e){throw e;}
        catch(SocketTimeoutException e){throw new Exception("官方查询超时，保留上次结果，稍后自动重试。");}
        catch(IOException e){if(cancelled)throw new InterruptedException();throw new Exception("官方查询网络中断，保留上次结果。");}
        finally{c.disconnect();active=null;}
    }
}
