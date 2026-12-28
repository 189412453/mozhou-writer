package cn.mozhou.writer;

import org.json.*;

/** Never display raw upstream messages: they can echo credentials and user input. */
public final class ApiErrors {
    static String identifier(String value){return value!=null&&value.matches("[A-Za-z0-9_.:-]{1,100}")?value:"";}
    public static String describe(int status,String body,String requestId){
        String code="";
        try{JSONObject e=new JSONObject(body).optJSONObject("error");if(e!=null)code=identifier(e.optString("code"));}catch(Exception ignored){}
        String msg;
        switch(status){
            case 401:msg="服务端拒绝了身份认证，尚不能判断 Key 是否失效。请确认使用火山方舟 API Key（不是 Access Key / Secret Key），并与 API 地址所属服务匹配；重新粘贴完整 Key 后保存并测试。EP 是模型接入点，不能替代 Key。";break;
            case 403:msg="服务端拒绝访问，请检查账号、API Key 的模型授权及接入点权限。";break;
            case 404:msg="API 地址或模型 ID / EP 不存在，请核对区域、接入点状态与地址。";break;
            case 429:msg="请求限流或余额 / 额度不足，请在服务商控制台查看。";break;
            case 400:msg="请求参数未被接受，请检查模型、输出上限和关闭深度思考选项。";break;
            default:msg=status>=500?"服务端暂时异常，请稍后重试。":"API 请求失败。";
        }
        String id=identifier(requestId);
        return msg+"\nHTTP "+status+(code.isEmpty()?"":"\n服务错误码："+code)+(id.isEmpty()?"":"\n请求编号："+id);
    }
    private ApiErrors(){}
}
