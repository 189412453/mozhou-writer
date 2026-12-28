package cn.mozhou.writer;
import java.io.*;
import java.net.*;
import javax.net.ssl.*;
import java.security.cert.Certificate;
import org.json.*;
public final class TransportTest {
    static Connection last;static int status=200,assertions;static boolean timeoutHeaders;
    static String contentType="application/json",response="{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"OK\"}}],\"usage\":{\"total_tokens\":4}}",error="{\"error\":{\"code\":\"AuthenticationError\",\"message\":\"rejected unit-test-only-key\"}}";
    static void check(boolean result,String message){assertions++;if(!result)throw new AssertionError(message);}
    static class Connection extends HttpsURLConnection {
        final ByteArrayOutputStream body=new ByteArrayOutputStream();
        Connection(URL url){super(url);}
        public void connect(){}public void disconnect(){}public boolean usingProxy(){return false;}
        public String getCipherSuite(){return "test";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
        public OutputStream getOutputStream(){return body;}
        public int getResponseCode()throws IOException{if(timeoutHeaders)throw new SocketTimeoutException();return status;}
        public InputStream getInputStream()throws IOException{return new ByteArrayInputStream(response.getBytes("UTF-8"));}
        public InputStream getErrorStream(){return new ByteArrayInputStream(error.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        public String getContentType(){return contentType;}
        public String getHeaderField(String name){return "X-Request-Id".equals(name)?"test-request-id":null;}
    }
    public static void main(String[] args)throws Exception{
        URL.setURLStreamHandlerFactory(protocol->!protocol.equals("https")?null:new URLStreamHandler(){protected URLConnection openConnection(URL url){last=new Connection(url);return last;}});
        Api.Result result=new Api().call(new Settings("unit-test-only-key"),"connection test","reply OK",256);
        check(result.text.equals("OK"),"success response");
        check(last.getURL().toString().equals("https://ark.cn-beijing.volces.com/api/v3/chat/completions"),"exact endpoint");
        check(last.getRequestMethod().equals("POST"),"POST method");
        check(last.getRequestProperty("Authorization").equals("Bearer unit-test-only-key"),"complete credential with one Bearer prefix");
        JSONObject payload=new JSONObject(last.body.toString("UTF-8"));
        check(payload.getString("model").equals("ep-transport-test"),"EP sent as model");
        check(!payload.toString().contains("unit-test-only-key"),"credential not mixed into payload");
        check(!last.getInstanceFollowRedirects(),"credential-bearing redirects disabled");
        new Api().call(new Settings(" Bearer \"unit-test-only-key\" "),"test","OK",256);
        check(last.getRequestProperty("Authorization").equals("Bearer unit-test-only-key"),"pasted prefix and quotes normalized");
        Settings changing=new Settings("first-unit-key-001");ApiRequest frozen=changing.request();changing.credential="second-unit-key-002";
        new Api().call(frozen,"test","OK",256);check(last.getRequestProperty("Authorization").equals("Bearer first-unit-key-001"),"later settings edits do not replace request credential");
        check(frozen.keyLabel().contains("-001")&&!frozen.description().contains("first-unit-key-001"),"actual request preview is masked");
        ApiRequest probe=new ApiRequest("https://ark.cn-beijing.volces.com/api/v3/","ep-unit","ark-local-only-secret-0000",false);
        String safe=ApiErrors.detail(new JSONObject().put("error",new JSONObject().put("message","Invalid API key ark-local-only-secret-0000; Bearer hidden-other-token "+"x")).toString(),probe);
        check(!safe.contains("ark-local-only-secret-0000")&&!safe.contains("hidden-other-token")&&safe.contains("Invalid API key"),"detail masks exact key and authorization tokens");
        check(Credentials.mask("tiny").equals("Key 已隐藏（4字符）"),"short keys never revealed");
        try{new ApiRequest("https://ark.cn-beijing.volces.com/api/v3","agent-example","unit-test-only-key",false);throw new AssertionError("agent target must fail");}catch(Exception expected){check(expected.getMessage().contains("直接调用模型"),"agent target rejected before network");}
        status=401;
        try{new Api().call(new Settings("unit-test-only-key"),"test","OK",256);throw new AssertionError("must fail");}
        catch(Api.Failure f){check(!f.retryable,"no retry on authentication failure");check(f.getMessage().contains("AuthenticationError"),"upstream error code retained");check(!f.getMessage().contains("unit-test-only-key")&&!f.detail.contains("unit-test-only-key"),"upstream echoed credential hidden");check(f.detail.contains("rejected"),"test detail retains useful service reason");}
        status=200;contentType="text/event-stream";
        response="data: {\"choices\":[{\"delta\":{\"content\":\"{\\\"ok\\\":true}\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n";
        int[] seen={0};ApiRequest request=new Settings("unit-test-only-key").request();
        Api.Result stream=new Api().call(request,"Return JSON","JSON please",256,true,true,(text,thinking)->seen[0]=text);
        check(new JSONObject(stream.text).getBoolean("ok")&&seen[0]==stream.text.length(),"advanced request receives SSE with real progress");
        payload=new JSONObject(last.body.toString("UTF-8"));check(payload.getBoolean("stream")&&payload.getJSONObject("response_format").getString("type").equals("json_object"),"structured streaming request payload");
        check(last.getRequestProperty("Accept").equals("text/event-stream"),"SSE accept header");
        response="data: {\"choices\":[{\"delta\":{\"content\":\"partial\"},\"finish_reason\":null}]}\n\n";
        try{new Api().call(request,"JSON","JSON",256,true,true,null);throw new AssertionError("partial stream must fail");}catch(Api.Failure f){check(f.retryable,"partial stream retryable without committing");}
        status=400;contentType="application/json";error="{\"error\":{\"message\":\"unsupported response_format\"}}";
        try{new Api().call(request,"JSON","JSON",256,true,true,null);throw new AssertionError("unsupported format must fail");}catch(Api.Failure f){check(f.jsonUnsupported&&f.retryable,"format compatibility signal");}
        error="{\"error\":{\"message\":\"stream_options not supported\"}}";
        try{new Api().call(request,"JSON","JSON",256,true,false,null);throw new AssertionError("unsupported stream must fail");}catch(Api.Failure f){check(f.streamUnsupported&&f.retryable,"stream compatibility signal");}
        status=200;contentType="application/json";response="{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"ok\\\":true}\"}}]}";
        boolean[] actualStream={true};new Api().call(request,"JSON","JSON",256,true,true,new StreamReply.Observer(){public void update(int text,int thinking){}public void mode(boolean value){actualStream[0]=value;}});
        check(!actualStream[0],"provider non-stream response reported honestly");check(last.getReadTimeout()==600000,"non-stream compatibility response gets full-response timeout");
        timeoutHeaders=true;
        try{new Api().call(request,"JSON","JSON",256,true,true,null);throw new AssertionError("header timeout must fail");}catch(Api.Failure f){check(f.retryable&&f.getMessage().contains("响应头超时")&&!f.getMessage().contains("连续3分钟"),"connect/header timeout distinguished from streaming idle");}
        timeoutHeaders=false;
        contentType="text/event-stream";response="data: "+StreamLimitsTest.repeat("x",StreamReply.MAX_LINE_CHARS)+"\n\n";
        Api.Mode mode=new Api.Mode();Api transport=new Api();
        try{transport.call(request,"JSON","JSON",8192,mode.streaming,mode.structured,null);throw new AssertionError("oversized SSE line must fail");}
        catch(Api.Failure f){check(f.streamOverflow&&f.retryable,"real Api exposes bounded SSE protocol overflow for fallback");check(mode.adapt(f),"writing mode accepts transport fallback signal");}
        contentType="application/json";response="{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"text\\\":\\\"完整新响应\\\"}\"}}],\"usage\":{\"total_tokens\":8}}";
        actualStream[0]=true;result=transport.call(request,"JSON","JSON",8192,mode.streaming,mode.structured,new StreamReply.Observer(){public void update(int text,int thinking){}public void mode(boolean value){actualStream[0]=value;}});
        payload=new JSONObject(last.body.toString("UTF-8"));
        check(!payload.getBoolean("stream")&&payload.getJSONObject("response_format").getString("type").equals("json_object"),"compatibility request disables SSE while preserving structured JSON");
        check(payload.getInt("max_tokens")==8192&&last.getRequestProperty("Authorization").equals("Bearer unit-test-only-key"),"fallback preserves output limit and authorization");
        check(new JSONObject(result.text).getString("text").equals("完整新响应")&&result.tokens==8&&!actualStream[0],"fallback returns only a complete new response with honest mode and usage");
        check(last.getReadTimeout()==600000,"compatibility fallback retains full-response timeout");
        contentType="text/event-stream";response="data: "+StreamingRuntimeTest.chunk(StreamLimitsTest.repeat("x",65536),null,null)+"\n\n";response=StreamLimitsTest.repeat(response,17)+"data: [DONE]\n\n";
        try{new Api().call(request,"JSON","JSON",8192,true,true,null);throw new AssertionError("actual excess text must fail");}
        catch(Api.Failure f){check(!f.streamOverflow&&!f.retryable,"real output overflow is never mistaken for protocol overhead");}
        response=StreamingRuntimeTest.event(StreamingRuntimeTest.chunk("{\"text\":\"unfinished",null,"length"))+StreamingRuntimeTest.event(new JSONObject().put("choices",new JSONArray()).put("usage",new JSONObject().put("total_tokens",19)))+"data: [DONE]\n\n";
        try{new Api().call(request,"JSON","JSON",8192,true,true,null);throw new AssertionError("length finish must not return partial text");}
        catch(Api.Failure f){check(f.outputTruncated&&!f.retryable&&!f.streamOverflow&&f.tokens==19,"stream truncation exposes known usage and a dedicated recovery signal without partial commit");}
        contentType="application/json";response="{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"partial\"}}],\"usage\":{\"total_tokens\":23}}";
        try{new Api().call(request,"JSON","JSON",8192,false,true,null);throw new AssertionError("complete envelope with truncated output must fail");}
        catch(Api.Failure f){check(f.outputTruncated&&f.tokens==23&&!new Api.Mode().adapt(f),"non-stream truncation uses same stage recovery, preserving usage and response mode");}
        System.out.println("PASS: "+assertions+" transport assertions against the actual Api.java; exact HTTPS endpoint, POST, Authorization header, payload and HTTP401 handling. No network request or real credential used.");
    }
}

// Transport fixture: no Android storage or real credentials; production Settings is compiled in APK builds.
final class Settings {
    String credential;
    Settings(String credential){this.credential=credential;}
    public ApiRequest request()throws Exception{return new ApiRequest("https://ark.cn-beijing.volces.com/api/v3","ep-transport-test",credential,false);}
}
