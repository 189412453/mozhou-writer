package cn.mozhou.writer;

import org.json.*;
import java.io.*;
import java.net.*;
import javax.net.ssl.*;
import java.security.cert.Certificate;

public final class BalanceTest {
    static int assertions,status=200,connections;static Connection last;static BalanceClient cancelDuring;
    static String response="{\"ResponseMetadata\":{\"RequestId\":\"test\"},\"Result\":{\"AccountID\":123456,\"AvailableBalance\":\"10.12345678\",\"CashBalance\":\"9.10\",\"CreditLimit\":\"2\",\"ArrearsBalance\":\"0\",\"FreezeAmount\":\"0.50\",\"Currency\":\"CNY\"}}";
    static void check(boolean yes,String message){assertions++;if(!yes)throw new AssertionError(message);}
    interface Work {void run()throws Exception;}
    static void fails(Work action,String message)throws Exception{try{action.run();throw new AssertionError(message);}catch(AssertionError e){throw e;}catch(Exception e){assertions++;}}
    static class Connection extends HttpsURLConnection {
        ByteArrayOutputStream body=new ByteArrayOutputStream();boolean disconnected;
        Connection(URL u){super(u);}public void connect(){}public boolean usingProxy(){return false;}public void disconnect(){disconnected=true;}
        public String getCipherSuite(){return "test";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
        public OutputStream getOutputStream(){return body;}public int getResponseCode(){if(cancelDuring!=null)cancelDuring.cancel();return status;}
        public InputStream getInputStream()throws IOException{return new ByteArrayInputStream(response.getBytes("UTF-8"));}
    }
    public static void main(String[] args)throws Exception{
        BalanceRequest.Credentials credentials=new BalanceRequest.Credentials("TESTACCESSKEY0001","unit-test-secret");BalanceRequest signed=new BalanceRequest(credentials,1798502400000L);
        check(signed.headers.get("Authorization").equals("HMAC-SHA256 Credential=TESTACCESSKEY0001/20261229/cn-beijing/billing/request, SignedHeaders=content-type;host;x-content-sha256;x-date, Signature=b7c46a57039b6e1fa9278ff7d466144ebc7370ba28795b8c153dce6c1960c7dc"),"signature matches official Python SignerV4 fixture at fixed UTC time");
        check(signed.headers.get("X-Date").equals("20261229T000000Z")&&signed.headers.get("X-Content-Sha256").equals("44136fa355b3678a1146ad16f7e8649e94fb4fc21fe77e8310c060f61caaff8a"),"UTC and empty JSON payload hash match official request");
        check(!signed.headers.get("Authorization").contains("unit-test-secret")&&new String(signed.body,"UTF-8").equals("{}"),"SK never sent in headers or body");
        check(!credentials.label().contains("TESTACCESSKEY")&&credentials.label().contains("0001"),"credential preview only reveals tail");
        fails(()->new BalanceRequest.Credentials("ark-model-key","secret"),"model Key is not IAM AK");fails(()->new BalanceRequest.Credentials("AK\nwrapped","secret"),"control characters rejected");fails(()->new BalanceRequest.Credentials("AK",""),"credential pair required");
        BalanceSnapshot snapshot=BalanceSnapshot.parse(response,1798502400000L);check(snapshot.data.getString("AvailableBalance").equals("10.12345678")&&snapshot.data.getString("CashBalance").equals("9.1"),"money parsed as exact decimal rather than float");
        check(BalanceSnapshot.cached(snapshot.cache()).data.toString().equals(snapshot.data.toString()),"cached official balance round-trips with timestamp");
        JSONObject minimal=new JSONObject().put("Result",new JSONObject().put("AvailableBalance","-0.25").put("Currency","USD"));BalanceSnapshot negative=BalanceSnapshot.parse(minimal.toString(),1798502400000L);
        check(negative.display().contains("-0.25 USD")&&negative.display().contains("官方未返回"),"negative balance and missing optional fields not fabricated as zero");
        fails(()->BalanceSnapshot.parse("{\"Result\":{\"Currency\":\"CNY\"}}",1),"missing available balance rejected");
        fails(()->BalanceSnapshot.parse("{\"Result\":{\"AvailableBalance\":\"10\"}}",1),"missing currency rejected");
        for(String bad:new String[]{"NaN","1e100","text","12345678901234567890","0.123456789"}){final String amount=bad;fails(()->BalanceSnapshot.parse(new JSONObject().put("Result",new JSONObject().put("AvailableBalance",amount).put("Currency","CNY")).toString(),1),"bad amount rejected");}
        URL.setURLStreamHandlerFactory(protocol->!protocol.equals("https")?null:new URLStreamHandler(){protected URLConnection openConnection(URL u){connections++;last=new Connection(u);return last;}});
        BalanceSnapshot result=new BalanceClient().query(credentials);
        check(last.getURL().toString().equals("https://billing.volcengineapi.com/?Action=QueryBalanceAcct&Version=2022-01-01")&&last.getRequestMethod().equals("POST"),"real balance transport uses fixed official read-only action and version");
        check(last.body.toString("UTF-8").equals("{}")&&!last.getInstanceFollowRedirects(),"signed body correct and redirects disabled");
        check(last.getRequestProperty("Authorization").startsWith("HMAC-SHA256 Credential=TESTACCESSKEY0001/")&&last.getRequestProperty("Host").equals(BalanceRequest.HOST),"real transport uses IAM signed headers, not model bearer authentication");
        check(result.data.getString("AvailableBalance").equals("10.12345678")&&last.disconnected,"successful query yields verified result and closes connection");
        status=403;response="unit-test-secret echoed by server";try{new BalanceClient().query(credentials);throw new AssertionError("403 must fail");}catch(Exception e){check(e.getMessage().contains("403")&&!e.getMessage().contains("unit-test-secret"),"error body cannot leak credentials or overwrite previous balance");}
        check(snapshot.data.getString("AvailableBalance").equals("10.12345678"),"prior snapshot remains intact after failure");
        status=200;response="{\"ResponseMetadata\":{\"Error\":{\"Code\":\"AccessDenied\",\"Message\":\"unit-test-secret\"}}}";
        try{new BalanceClient().query(credentials);throw new AssertionError("metadata error must fail");}catch(Exception e){check(!e.getMessage().contains("unit-test-secret")&&e.getMessage().contains("拒绝"),"HTTP200 OpenAPI errors are sanitized and rejected");}
        response="not json";fails(()->new BalanceClient().query(credentials),"malformed response rejected");
        BalanceClient cancelled=new BalanceClient();cancelled.cancel();int before=connections;fails(()->cancelled.query(credentials),"cancel before query");check(before==connections,"cancelled query opens no connection");
        cancelDuring=new BalanceClient();fails(()->cancelDuring.query(credentials),"cancel during query");check(last.disconnected,"cancelled request disconnects and produces no snapshot");
        System.out.println("PASS: "+assertions+" balance assertions; official signing interoperability, fixed endpoint, exact money, failure retention, redaction and cancellation. No real credentials or network used.");
    }
}
