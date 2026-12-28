package cn.mozhou.writer;

import org.json.*;

/** Extract a complete outer object without inventing missing braces or nested results. */
public final class JsonOutput {
    public static JSONObject parse(String value)throws Exception {
        if(value==null)throw new Exception("模型没有返回 JSON。");
        String s=value.replace("\uFEFF","").trim();
        if(s.startsWith("<think>")){int end=s.indexOf("</think>");if(end<0)throw new Exception("模型未完成输出。");s=s.substring(end+8).trim();}
        if(s.startsWith("```")){int begin=s.indexOf('\n'),end=s.lastIndexOf("```");if(begin>=0&&end>begin)s=s.substring(begin+1,end).trim();}
        if(s.startsWith("["))throw new Exception("模型返回了数组，需要单个 JSON 对象。");
        int start=-1,depth=0;boolean quoted=false,escaped=false;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(start<0){if(c=='{'){start=i;depth=1;}continue;}
            if(quoted){if(escaped)escaped=false;else if(c=='\\')escaped=true;else if(c=='\"')quoted=false;continue;}
            if(c=='\"')quoted=true;else if(c=='{')depth++;else if(c=='}'&&--depth==0){
                try{return new JSONObject(s.substring(start,i+1));}catch(JSONException invalid){start=-1;quoted=false;escaped=false;}
            }
        }
        throw new Exception(start>=0?"模型返回的 JSON 不完整，当前阶段未提交。":"模型未返回有效 JSON 对象，当前阶段未提交。");
    }
    private JsonOutput(){}
}
