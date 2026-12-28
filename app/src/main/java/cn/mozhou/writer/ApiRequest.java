package cn.mozhou.writer;

import java.net.URL;

/** Immutable settings for one request; later UI edits cannot replace its credential. */
public final class ApiRequest {
    public final String base,model;
    public final boolean disableThinking;
    private final String credential;
    public ApiRequest(String base,String model,String credential,boolean disableThinking)throws Exception {
        this.base=base.trim().replaceAll("/+$","");this.model=model.trim();
        URL url=new URL(this.base);
        if(!"https".equals(url.getProtocol())||url.getHost().isEmpty()||url.getUserInfo()!=null||url.getQuery()!=null||url.getRef()!=null)throw new Exception("请使用有效的 HTTPS API 地址。");
        if(this.base.endsWith("/chat/completions"))throw new Exception("API 地址不要重复追加 /chat/completions。");
        this.credential=Credentials.key(credential);this.disableThinking=disableThinking;
        if(this.credential.isEmpty())throw new Exception("请先填写并保存 API Key。");
        if(this.model.isEmpty())throw new Exception("请填写模型 ID / EP。");
        if(this.model.startsWith("agent-")||this.model.startsWith("bot-")||this.model.startsWith("env-"))throw new Exception("墨舟直接调用模型，请填写 ep- 接入点或模型 ID；智能体与环境 ID 不适用于此接口。");
    }
    public String authorization(){return "Bearer "+credential;}
    public String keyLabel(){return Credentials.mask(credential);}
    public String redact(String text){return text==null?"":text.replace(credential,"[密钥已隐藏]");}
    public String description(){return "接口："+base+"/chat/completions\n模型："+model+"\n本次实际使用："+keyLabel();}
}
