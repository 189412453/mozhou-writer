package cn.mozhou.writer;

import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.text.SimpleDateFormat;
import java.util.*;

/** Fixed read-only OpenAPI request, interoperable with Volcengine SignerV4. */
public final class BalanceRequest {
    public static final String HOST="billing.volcengineapi.com",QUERY="Action=QueryBalanceAcct&Version=2022-01-01",URL="https://"+HOST+"/?"+QUERY;
    public static final String IDENTITY_HOST="sts.cn-beijing.volcengineapi.com",IDENTITY_QUERY="Action=GetCallerIdentity&Version=2018-01-01";
    public static final class Credentials {
        private final String ak,sk;
        public Credentials(String ak,String sk)throws Exception{
            this.ak=clean(ak);this.sk=clean(sk);
            if(this.ak.isEmpty()||this.sk.isEmpty())throw new Exception("请成对填写余额查询的 AccessKey ID 和 SecretAccessKey。");
            if(this.ak.startsWith("ark-")||this.ak.startsWith("ep-")||this.ak.startsWith("Bearer"))throw new Exception("余额查询需要火山 IAM AK/SK，不能填写模型 API Key 或 EP。");
        }
        private static String clean(String s)throws Exception{
            s=s==null?"":s.trim();if(s.length()>512)throw new Exception("余额凭据长度不正确。");
            for(int i=0;i<s.length();i++)if(s.charAt(i)<=32||s.charAt(i)>=127)throw new Exception("余额凭据含空白或非ASCII字符，请重新从控制台复制。");return s;
        }
        String ak(){return ak;}String sk(){return sk;}
        public String label(){return "AK 已配置 · 末尾 "+(ak.length()>4?ak.substring(ak.length()-4):"已隐藏");}
    }
    public final Map<String,String> headers;public final byte[] body;public final String url;
    public BalanceRequest(Credentials credentials,long now)throws Exception{this(credentials,now,false);}
    public static BalanceRequest identity(Credentials credentials,long now)throws Exception{return new BalanceRequest(credentials,now,true);}
    private BalanceRequest(Credentials credentials,long now,boolean identity)throws Exception{
        String host=identity?IDENTITY_HOST:HOST,query=identity?IDENTITY_QUERY:QUERY,service=identity?"sts":"billing",contentType=identity?"application/x-www-form-urlencoded":"application/json";
        url="https://"+host+"/?"+query;body=(identity?"":"{}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        SimpleDateFormat date=new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'",Locale.ROOT);date.setTimeZone(TimeZone.getTimeZone("UTC"));String time=date.format(new Date(now));
        String hash=hex(MessageDigest.getInstance("SHA-256").digest(body));
        String signed="content-type;host;x-content-sha256;x-date";
        String canonical="POST\n/\n"+query+"\ncontent-type:"+contentType+"\nhost:"+host+"\nx-content-sha256:"+hash+"\nx-date:"+time+"\n\n"+signed+"\n"+hash;
        String scope=time.substring(0,8)+"/cn-beijing/"+service+"/request";
        String toSign="HMAC-SHA256\n"+time+"\n"+scope+"\n"+hex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes("UTF-8")));
        byte[] key=hmac(credentials.sk.getBytes("UTF-8"),time.substring(0,8));key=hmac(key,"cn-beijing");key=hmac(key,service);key=hmac(key,"request");
        Map<String,String> values=new LinkedHashMap<>();values.put("Content-Type",contentType);values.put("Host",host);values.put("X-Content-Sha256",hash);values.put("X-Date",time);
        values.put("Authorization","HMAC-SHA256 Credential="+credentials.ak+"/"+scope+", SignedHeaders="+signed+", Signature="+hex(hmac(key,toSign)));headers=Collections.unmodifiableMap(values);
    }
    private static byte[] hmac(byte[] key,String text)throws Exception{Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key,"HmacSHA256"));return mac.doFinal(text.getBytes("UTF-8"));}
    private static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
}
