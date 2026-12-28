package cn.mozhou.writer;

/** Input cleanup only; authentication is always performed by the configured service. */
public final class Credentials {
    public static String key(String value)throws Exception {
        String s=value==null?"":value.replace("\uFEFF","").trim();
        if(s.regionMatches(true,0,"Bearer ",0,7))s=s.substring(7).trim();
        if(s.length()>1&&((s.startsWith("\"")&&s.endsWith("\""))||(s.startsWith("'")&&s.endsWith("'"))))s=s.substring(1,s.length()-1).trim();
        if(s.isEmpty())return "";
        if(s.startsWith("ep-"))throw new Exception("这里需要 API Key；ep- 开头的接入点 ID 请填入模型 ID 一栏。");
        for(int i=0;i<s.length();i++)if(s.charAt(i)<=32||s.charAt(i)>126)throw new Exception("API Key 中有换行、空白或非英文字符。请在火山方舟 API Key 管理中重新复制完整密钥。");
        return s;
    }
    public static String mask(String value){
        if(value==null||value.isEmpty())return "未保存 Key";
        return (value.length()>=12?"Key 尾号 ····"+value.substring(value.length()-4):"Key 已隐藏")+"（"+value.length()+"字符）";
    }
    private Credentials(){}
}
