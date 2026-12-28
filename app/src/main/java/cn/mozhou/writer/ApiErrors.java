package cn.mozhou.writer;

import org.json.*;

/** General errors omit upstream text; connection tests may show separately redacted details. */
public final class ApiErrors {
    static String identifier(String value){return value!=null&&value.matches("[A-Za-z0-9_.:-]{1,100}")?value:"";}
    public static String describe(int status,String body,String requestId){
        String code="";
        try{JSONObject e=new JSONObject(body).optJSONObject("error");if(e!=null)code=identifier(e.optString("code"));}catch(Exception ignored){}
        String msg;
        switch(status){
            case 401:msg="模型接口拒绝了本次身份认证。智能体调用成功不能单独验证模型直连接口；具体原因请看连接测试的服务端说明。";break;
            case 403:msg="服务端拒绝访问，请检查账号、API Key 的模型授权及接入点权限。";break;
            case 404:msg="API 地址或模型 ID / EP 不存在，请核对区域、接入点状态与地址。";break;
            case 429:msg="请求限流或余额 / 额度不足，请在服务商控制台查看。";break;
            case 400:msg="请求参数未被接受，请检查模型、输出上限和关闭深度思考选项。";break;
            default:msg=status>=500?"服务端暂时异常，请稍后重试。":"API 请求失败。";
        }
        String id=identifier(requestId);
        return msg+"\nHTTP "+status+(code.isEmpty()?"":"\n服务错误码："+code)+(id.isEmpty()?"":"\n请求编号："+id);
    }
    /** Connection-test UI only. Never include this text in work logs or exports. */
    public static String detail(String body,ApiRequest request){
        String message="";
        try{JSONObject error=new JSONObject(body).optJSONObject("error");if(error!=null)message=error.optString("message","");}catch(Exception ignored){}
        message=request.redact(message)
            .replaceAll("(?i)Bearer\\s+\\S+","Bearer [密钥已隐藏]")
            .replaceAll("(?i)(?:ark-|sk-|AKLT)[A-Za-z0-9_-]{8,}","[密钥已隐藏]")
            .replaceAll("[\\p{Cntrl}&&[^\\n\\t]]","").trim();
        if(message.length()>600)message=message.substring(0,600)+"…";
        return message.isEmpty()?"服务端没有返回可读取的进一步说明。":message;
    }
    private ApiErrors(){}
}
