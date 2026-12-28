package cn.mozhou.writer;

import org.json.*;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;

public final class BalanceSnapshot {
    public final JSONObject data;public final long receivedAt;public final String requestId;
    private BalanceSnapshot(JSONObject data,long time,String requestId){this.data=data;this.receivedAt=time;this.requestId=requestId;}
    public static BalanceSnapshot parse(String body,long time)throws Exception{
        JSONObject o=new JSONObject(body),meta=o.optJSONObject("ResponseMetadata");
        if(meta!=null&&meta.optJSONObject("Error")!=null)throw new Exception("余额查询被官方接口拒绝，请检查 AK/SK、设备时间及 QueryBalanceAcct 查询权限。");
        JSONObject r=o.optJSONObject("Result");if(r==null)throw new Exception("余额响应缺少 Result，未更新上次余额。");
        Object currency=r.opt("Currency");if(!(currency instanceof String)||!((String)currency).matches("[A-Z]{3}"))throw new Exception("余额响应缺少有效币种，未更新上次余额。");
        JSONObject clean=new JSONObject().put("Currency",currency).put("AvailableBalance",money(r,"AvailableBalance",true));
        for(String key:new String[]{"CashBalance","CreditLimit","ArrearsBalance","FreezeAmount"}){String value=money(r,key,false);if(value!=null)clean.put(key,value);}
        String account=r.optString("AccountID","");if(account.matches("[0-9]{1,24}"))clean.put("AccountID",account);
        return new BalanceSnapshot(clean,time,CallerIdentity.requestId(o));
    }
    private static String money(JSONObject o,String key,boolean required)throws Exception{
        Object raw=o.opt(key);if(raw==null||raw==JSONObject.NULL){if(required)throw new Exception("余额响应缺少可用余额，未更新上次余额。");return null;}
        if(!(raw instanceof String)&&!(raw instanceof Number))throw new Exception("余额金额格式不正确，未更新上次余额。");
        String text=raw.toString();if(!text.matches("-?[0-9]{1,18}(\\.[0-9]{1,8})?"))throw new Exception("余额金额格式不正确，未更新上次余额。");
        return new BigDecimal(text).stripTrailingZeros().toPlainString();
    }
    public JSONObject cache()throws Exception{return new JSONObject().put("receivedAt",receivedAt).put("response",new JSONObject().put("Result",data).put("ResponseMetadata",new JSONObject().put("RequestId",requestId)));}
    public static BalanceSnapshot cached(JSONObject cache)throws Exception{return parse(cache.getJSONObject("response").toString(),cache.getLong("receivedAt"));}
    public String display(){
        StringBuilder s=new StringBuilder("接口返回可用余额：").append(data.optString("AvailableBalance")).append(' ').append(data.optString("Currency"));
        String[] keys={"CashBalance","CreditLimit","ArrearsBalance","FreezeAmount"},names={"现金余额","信用额度","欠费余额","冻结金额"};
        for(int i=0;i<keys.length;i++)s.append('\n').append(names[i]).append("：").append(data.has(keys[i])?data.optString(keys[i])+" "+data.optString("Currency"):"官方未返回");
        if(data.has("AccountID"))s.append("\n余额所属账户：").append(data.optString("AccountID"));
        return s.append("\n上次查询成功：").append(new SimpleDateFormat("MM-dd HH:mm:ss",Locale.CHINA).format(new Date(receivedAt))).toString();
    }
}
