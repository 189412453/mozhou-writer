package cn.mozhou.writer;

import org.json.*;

/** Only allowlisted identity fields and request IDs enter the local diagnostics. */
public final class CallerIdentity {
    public final String accountId,identityId,type,requestId;public final long receivedAt;
    private CallerIdentity(String account,String id,String type,String requestId,long time){this.accountId=account;this.identityId=id;this.type=type;this.requestId=requestId;this.receivedAt=time;}
    public static CallerIdentity parse(String body,long time)throws Exception{
        JSONObject o=new JSONObject(body),meta=o.optJSONObject("ResponseMetadata"),r=o.optJSONObject("Result");
        if(meta!=null&&meta.optJSONObject("Error")!=null)throw new Exception("官方身份查询被拒绝，请检查 GetCallerIdentity 权限及设备时间；未读取服务端原始错误内容。");
        if(r==null)throw new Exception("身份查询缺少 Result，未核验调用账号。");
        String account=r.optString("AccountId","");if(!account.matches("[0-9]{1,24}"))throw new Exception("身份查询未返回有效的 AccountId。");
        String id=r.optString("IdentityId",""),type=r.optString("IdentityType","");
        if(!id.matches("[A-Za-z0-9_.:@/-]{1,180}"))id="未返回";if(!type.matches("[A-Za-z_-]{1,40}"))type="未返回";
        return new CallerIdentity(account,id,type,requestId(o),time);
    }
    public static String requestId(JSONObject o){JSONObject meta=o.optJSONObject("ResponseMetadata");String value=meta==null?"":meta.optString("RequestId","");return value.matches("[A-Za-z0-9_-]{8,128}")?value:"未返回";}
    public JSONObject cache()throws Exception{return new JSONObject().put("receivedAt",receivedAt).put("response",new JSONObject().put("Result",new JSONObject().put("AccountId",accountId).put("IdentityId",identityId).put("IdentityType",type)).put("ResponseMetadata",new JSONObject().put("RequestId",requestId)));}
    public static CallerIdentity cached(JSONObject c)throws Exception{return parse(c.getJSONObject("response").toString(),c.getLong("receivedAt"));}
    public static String check(BalanceSnapshot balance,CallerIdentity identity,String expected){
        String actual=balance==null?"":balance.data.optString("AccountID","");
        if(expected.isEmpty())return "账户未核对：请在下方填写官网账号 ID；当前金额仅表示接口返回账户的余额。";
        if(balance==null)return "等待查询后核对官网账号 ID。";
        if(!expected.equals(actual))return "账户 ID 不一致：官网填写 "+expected+"，余额接口返回 "+(actual.isEmpty()?"未返回":actual)+"。此金额暂不能作为官网账号的余额，需核对调用身份及资金归属。";
        if(identity==null)return "余额账户与官网填写 ID 一致；调用身份尚未核验。";
        if(!identity.accountId.equals(actual))return "调用身份所属账号与余额所属账号不同，尚不能确认资金归属。";
        return "官网填写 ID、调用身份所属账号和余额账户一致；这只核对账号，不保证余额与控制台实时一致。";
    }
    public static String diagnostic(BalanceSnapshot balance,CallerIdentity identity,String expected){
        StringBuilder s=new StringBuilder("墨舟余额诊断（不含 AK/SK、认证头或模型内容）\n官网填写账号：").append(expected.isEmpty()?"未填写":expected);
        s.append("\n余额端点：").append(BalanceRequest.URL).append("\n身份端点：https://").append(BalanceRequest.IDENTITY_HOST).append("/?").append(BalanceRequest.IDENTITY_QUERY);
        if(identity!=null)s.append("\n调用身份所属账号：").append(identity.accountId).append("\n身份 ID：").append(identity.identityId).append("\n身份类型：").append(identity.type).append("\n身份请求编号：").append(identity.requestId).append("\n身份查询时间戳：").append(identity.receivedAt);
        else s.append("\n调用身份：尚未查询成功");
        if(balance!=null)s.append("\n余额账户：").append(balance.data.optString("AccountID","未返回")).append("\n接口可用余额：").append(balance.data.optString("AvailableBalance")).append(' ').append(balance.data.optString("Currency")).append("\n余额请求编号：").append(balance.requestId).append("\n余额查询时间戳：").append(balance.receivedAt);
        else s.append("\n余额：尚未查询成功");
        return s.append("\n核对结果：").append(check(balance,identity,expected)).toString();
    }
}
