package cn.mozhou.writer;
import org.json.*;
import java.util.*;
import java.security.MessageDigest;

/** Evidence survives every chunk; original-book observations are separate from new-book choices. */
public final class ReferenceAnalysis {
    public static final int VERSION=2;
    private static final String[] ERAS={"古代","近代","现代","未来","架空或年代不明","无法确定"};
    private static final String[] WORLDS={"现实","超自然","科幻","历史幻想","其他","无法确定"};
    private static final String[] SCOPES={"实际场景","回忆或往事","传说或引用","仅提及","不确定"};
    private static boolean member(String s,String[] values){return Arrays.asList(values).contains(s);}
    private static String field(JSONObject o,String k,int max)throws Exception{Object v=o.opt(k);if(!(v instanceof String)||((String)v).trim().isEmpty()||((String)v).length()>max)throw new Exception("参考书字段无效："+k);return ((String)v).trim();}
    private static String hash(String s)throws Exception{byte[] digest=MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));StringBuilder out=new StringBuilder();for(byte b:digest)out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return out.toString();}
    private static String head(String s,int max){int end=Math.min(max,s.length());if(end<s.length()&&end>0&&Character.isHighSurrogate(s.charAt(end-1)))end--;return s.substring(0,end);}
    public static void initialize(JSONObject r)throws Exception{r.put("analysisVersion",VERSION).put("segments",new JSONArray());}
    public static JSONObject normalize(JSONObject response,String chunk,int index)throws Exception{
        String note=field(response,"notes",1200),uncertainty=field(response,"uncertainty",400);JSONArray facts=response.optJSONArray("facts");
        if(facts==null||facts.length()>12)throw new Exception("参考书facts必须为最多12项的数组");JSONArray clean=new JSONArray();Set<String> seen=new HashSet<>();
        for(int i=0;i<facts.length();i++){
            JSONObject f=facts.optJSONObject(i);if(f==null)throw new Exception("参考书证据必须为对象");String axis=field(f,"dimension",10),label=field(f,"label",30),scope=field(f,"scope",20),quote=field(f,"quote",100),reason=field(f,"explanation",180);
            if(!(axis.equals("时代")&&member(label,ERAS)||axis.equals("世界类型")&&member(label,WORLDS))||!member(scope,SCOPES))throw new Exception("参考书时代、世界类型或语境分类无效");
            if(quote.length()<8||!chunk.contains(quote))throw new Exception("参考书证据原句不存在于本段，不能提交推测");
            String key=axis+label+scope+quote;if(seen.add(key))clean.put(new JSONObject().put("dimension",axis).put("label",label).put("scope",scope).put("quote",quote).put("explanation",reason));
        }
        JSONArray events=response.optJSONArray("events"),people=response.optJSONArray("characters");
        if(events==null||events.length()>8||people==null||people.length()>8)throw new Exception("参考书events和characters必须是最多8项的数组");
        JSONArray plot=new JSONArray(),characters=new JSONArray();
        for(int i=0;i<events.length();i++){JSONObject e=events.getJSONObject(i);String event=field(e,"event",180),cause=field(e,"cause",120),effect=field(e,"consequence",120),quote=field(e,"quote",100),scope=field(e,"scope",20);if(quote.length()<8||!chunk.contains(quote)||!member(scope,SCOPES))throw new Exception("剧情事件缺少本段原句或语境无效");plot.put(new JSONObject().put("event",event).put("cause",cause).put("consequence",effect).put("scope",scope).put("quote",quote));}
        for(int i=0;i<people.length();i++){JSONObject c=people.getJSONObject(i);String name=field(c,"name",40),status=field(c,"state",180),quote=field(c,"quote",100);if(quote.length()<8||!chunk.contains(quote))throw new Exception("人物状态缺少本段原句");characters.put(new JSONObject().put("name",name).put("state",status).put("quote",quote));}
        return new JSONObject().put("events",plot).put("characters",characters).put("segment",index+1).put("sourceHash",hash(chunk)).put("notes",note).put("uncertainty",uncertainty).put("facts",clean);
    }
    public static void validate(JSONObject r)throws Exception{
        if(r.optInt("analysisVersion")!=VERSION)return;JSONArray records=r.optJSONArray("segments"),notes=r.getJSONArray("notes"),chunks=r.getJSONArray("chunks");
        if(records==null||records.length()!=notes.length())throw new Exception("参考书证据与分段进度不一致，请保留备份后重新分析。");
        for(int i=0;i<records.length();i++){JSONObject row=records.getJSONObject(i);JSONObject clean=normalize(row,chunks.getString(i),i);if(row.optInt("segment")!=i+1||!clean.getString("sourceHash").equals(row.optString("sourceHash"))||!clean.getString("notes").equals(notes.getString(i)))throw new Exception("参考书证据与原片段不匹配。");}
        if(!r.optString("profile").isEmpty()){validateCoverage(r,r.optJSONArray("coverage"));if(!(r.opt("techniques") instanceof String)||!(r.opt("directions") instanceof String))throw new Exception("参考书创作指南缺少独立字段。");}
    }
    private static LinkedHashMap<String,JSONObject> groups(JSONObject r)throws Exception{
        LinkedHashMap<String,JSONObject> groups=new LinkedHashMap<>();JSONArray rows=r.optJSONArray("segments");if(rows==null)return groups;
        for(int i=0;i<rows.length();i++){JSONArray facts=rows.getJSONObject(i).getJSONArray("facts");for(int j=0;j<facts.length();j++){JSONObject f=facts.getJSONObject(j);String key=f.getString("dimension")+"/"+f.getString("label")+"/"+f.getString("scope");JSONObject group=groups.get(key);
            if(group==null){group=new JSONObject().put("key",key).put("segment",i+1).put("lastSegment",i+1).put("occurrences",0).put("quote",f.getString("quote"));groups.put(key,group);}group.put("occurrences",group.getInt("occurrences")+1).put("lastSegment",i+1);
        }}return groups;
    }
    public static JSONArray coverage(JSONObject r)throws Exception{return new JSONArray(groups(r).keySet());}
    public static void validateCoverage(JSONObject r,JSONArray coverage)throws Exception{
        Set<String> expected=groups(r).keySet(),got=new HashSet<>();if(coverage==null||coverage.length()!=expected.size())throw new Exception("汇总必须保留全部时代与世界类型证据分组，不得漏掉少数线索");
        for(int i=0;i<coverage.length();i++){Object key=coverage.get(i);if(!(key instanceof String)||!got.add((String)key)||!expected.contains(key))throw new Exception("汇总覆盖清单与原段证据不一致");}
    }
    public static String context(JSONObject r)throws Exception{
        if(r.optJSONArray("segments")==null)return "旧版分析仅有累计摘要，缺少原句剧情证据："+r.optString("overview")+"\n不能据此断言原作完整剧情；需重新分析建立索引。";
        StringBuilder s=new StringBuilder("【全书各段的证据分组，每组保留一条原句；未按出现次数删除少数类别】\n");
        for(JSONObject g:groups(r).values())s.append(g.toString()).append('\n');
        s.append("【全部已分析段的抽象笔记，每段仅展示前32字符；完整记录已保存在本机】\n");JSONArray rows=r.getJSONArray("segments");for(int i=0;i<rows.length();i++)s.append(i+1).append("：").append(head(rows.getJSONObject(i).getString("notes"),32)).append('\n');
        s.append(storyContext(r,""));
        s.append("【必须逐项原样返回的coverage】\n").append(coverage(r));return s.toString();
    }
    public static String summary(JSONObject r)throws Exception{
        if(r.optInt("analysisVersion")!=VERSION)return "旧版累计摘要分析，尚无逐段时代证据清单。旧结论可能遗漏跨时代情节，可重新分析；不会自动改写已有正文。";
        StringBuilder s=new StringBuilder("参考书原文证据记录（模型提取，原句存在已由本机核对；语义分类仍可能误判）\n");JSONArray rows=r.getJSONArray("segments");s.append("已分析 ").append(rows.length()).append('/').append(r.getJSONArray("chunks").length()).append(" 段。未分析片段未知，不能以未发现推断不存在。\n");
        LinkedHashMap<String,JSONObject> groups=groups(r);if(groups.isEmpty())s.append("暂无可核对的时代或世界类型证据，不判定为单一时代。\n");
        for(JSONObject g:groups.values())s.append(g.getString("key")).append("：第").append(g.getInt("segment")).append("段").append(g.getInt("lastSegment")==g.getInt("segment")?"":"至第"+g.getInt("lastSegment")+"段").append("有记录；原句：").append(g.getString("quote")).append('\n');
        return s.append("实际场景、回忆、引用、仅提及分开记录；出现古代词汇本身不能证明古代主线，古代与现代证据也不能互相覆盖。\n").toString();
    }
    public static String segmentReport(JSONObject row)throws Exception{
        StringBuilder out=new StringBuilder("第"+row.getInt("segment")+"段\n\n片段笔记："+row.getString("notes")+"\n判断范围："+row.getString("uncertainty")+"\n\n时代与世界类型证据\n");JSONArray facts=row.getJSONArray("facts");if(facts.length()==0)out.append("暂无明确证据，不推断为单一时代。\n");for(int i=0;i<facts.length();i++){JSONObject f=facts.getJSONObject(i);out.append(f.getString("dimension")).append(" · ").append(f.getString("label")).append(" · ").append(f.getString("scope")).append("\n原句：").append(f.getString("quote")).append("\n说明：").append(f.getString("explanation")).append("\n\n");}
        out.append("剧情事件（按本段记录顺序，可能遗漏支线）\n");JSONArray events=row.getJSONArray("events");for(int i=0;i<events.length();i++){JSONObject e=events.getJSONObject(i);out.append(i+1).append(". ").append(e.getString("event")).append("（").append(e.getString("scope")).append("）\n前因：").append(e.getString("cause")).append("\n后果：").append(e.getString("consequence")).append("\n原句：").append(e.getString("quote")).append("\n\n");}
        out.append("人物状态\n");JSONArray people=row.getJSONArray("characters");for(int i=0;i<people.length();i++){JSONObject c=people.getJSONObject(i);out.append(c.getString("name")).append("：").append(c.getString("state")).append("\n原句：").append(c.getString("quote")).append("\n\n");}return out.append("以上是模型分析，原句可定位不等于语义判断一定正确。完整导入原文保存在本机。").toString();
    }
    public static String comparisonReport(JSONObject b)throws Exception{JSONObject c=b.getJSONObject("referenceComparison");StringBuilder out=new StringBuilder(c.getString("overview"));JSONArray entries=c.getJSONArray("comparisons");if(entries.length()==0)out.append("\n没有保存可定位的具体对照，不能视为两份资料没有差异。");for(int i=0;i<entries.length();i++){JSONObject e=entries.getJSONObject(i);out.append("\n\n").append(i+1).append(". ").append(e.getString("kind")).append("：").append(e.getString("statement"));for(String key:new String[]{"original","fanfic"}){JSONObject loc=e.optJSONObject(key);out.append("\n").append(key.equals("original")?"原作":"参考同人文").append(loc==null?"：无可定位依据，不代表不存在。":"第"+loc.getInt("segment")+"段原句："+loc.getString("quote"));}}return out.append("\n\n原句存在不等于语义判定正确；以上是对照候选，不是最终正史判定。").toString();}
    public static void validateGuide(JSONObject r,JSONObject response)throws Exception{validateCoverage(r,response.optJSONArray("coverage"));field(response,"techniques",2500);field(response,"directions",2500);}
    public static void finish(JSONObject r,JSONObject response)throws Exception{
        validateGuide(r,response);String techniques=field(response,"techniques",2500),directions=field(response,"directions",2500);
        r.put("techniques",techniques).put("directions",directions).put("coverage",response.getJSONArray("coverage"));
        // Do not let a free-form source summary replace the complete local evidence index.
        r.put("profile","【可迁移的叙述技巧】\n"+techniques+"\n【新书原创方向，并非原书事实】\n"+directions);
    }
    public static String storyContext(JSONObject r,String task)throws Exception{
        JSONArray rows=r.optJSONArray("segments");if(rows==null)return "旧分析无剧情事件索引，不可凭文件名补造剧情。";StringBuilder out=new StringBuilder("\n【全段剧情顺序索引，每段仅展示首项缩略；可能遗漏支线，完整事件与人物记录在本机】\n");
        for(int i=0;i<rows.length();i++){JSONArray events=rows.getJSONObject(i).getJSONArray("events");out.append(i+1).append("：");if(events.length()==0)out.append("无明确事件记录");else out.append(head(events.getJSONObject(0).getString("event"),40));out.append('\n');}
        out.append("【与本次任务人物名称匹配的事件及状态，最多16条；未匹配不等于不存在】\n");int count=0;
        for(int i=0;i<rows.length()&&count<16;i++){JSONObject row=rows.getJSONObject(i);JSONArray people=row.getJSONArray("characters");boolean match=false;for(int j=0;j<people.length();j++){String name=people.getJSONObject(j).getString("name");if(!task.isEmpty()&&task.contains(name)){match=true;break;}}
            if(match){out.append("第").append(i+1).append("段：");JSONArray events=row.getJSONArray("events");for(int j=0;j<events.length()&&count<16;j++){out.append(events.getJSONObject(j)).append('\n');count++;}if(count<16){out.append(people).append('\n');count++;}}
        }return out.toString();
    }
    public static void restart(JSONObject b)throws Exception{
        for(String key:new String[]{"referenceOriginal","reference"}){JSONObject r=b.optJSONObject(key);if(r==null)continue;JSONObject raw=new JSONObject(r.toString());raw.remove("analysisVersion");ReferenceBook.validate(raw);
            JSONObject previous=new JSONObject(r.toString());previous.remove("chunks");previous.remove("previousAnalysis");r.put("previousAnalysis",previous);
            r.put("notes",new JSONArray()).put("profile","").put("overview","");r.remove("coverage");r.remove("techniques");r.remove("directions");initialize(r);
        }
        if(b.has("referenceComparison"))b.put("previousReferenceComparison",b.get("referenceComparison"));b.remove("referenceComparison");
        b.put("referenceAnalysisOnly",true).put("step","等待重新分析原作与参考书").put("status","已暂停");b.remove("error");Book.log(b,"用户重新分析导入资料，原正文、设定与规划保留；仅运行资料分析，不自动续写正文。仅保留最近一轮旧分析。");
    }
    public static int remaining(JSONObject b){int n=0;for(String key:new String[]{"referenceOriginal","reference"}){JSONObject r=b.optJSONObject(key);if(r!=null)n+=ReferenceBook.remaining(r);}if(b.has("referenceOriginal")&&b.has("reference")&&!b.has("referenceComparison"))n++;return n;}
    public static String pairHash(JSONObject b)throws Exception{MessageDigest digest=MessageDigest.getInstance("SHA-256");for(String key:new String[]{"referenceOriginal","reference"}){JSONObject r=b.getJSONObject(key);JSONArray chunks=r.getJSONArray("chunks");for(int i=0;i<=chunks.length();i++){byte[] bytes=(i==chunks.length()?r.optString("profile"):chunks.getString(i)).getBytes("UTF-8");digest.update((bytes.length+":").getBytes("UTF-8"));digest.update(bytes);}digest.update((byte)0);}StringBuilder out=new StringBuilder();for(byte v:digest.digest())out.append(String.format(java.util.Locale.ROOT,"%02x",v&255));return out.toString();}
    public static String comparisonEvidence(JSONObject r)throws Exception{
        JSONArray rows=r.optJSONArray("segments");if(rows==null)return "旧版无原句证据";ArrayList<JSONObject> events=new ArrayList<>();
        for(int i=0;i<rows.length();i++){JSONArray es=rows.getJSONObject(i).getJSONArray("events");for(int j=0;j<es.length();j++)events.add(new JSONObject().put("segment",i+1).put("event",es.getJSONObject(j)));}
        StringBuilder out=new StringBuilder("\n【全书均匀抽取最多12条剧情原句，供有依据的对照；抽样不能证明不存在其他情节】\n");for(int i=0;i<Math.min(12,events.size());i++){int at=events.size()<=12?i:(int)((long)i*(events.size()-1)/11);out.append(events.get(at)).append('\n');}return out.toString();
    }
    public static void validateSavedComparison(JSONObject b)throws Exception{JSONObject c=b.optJSONObject("referenceComparison");if(c==null)return;if(!b.has("referenceOriginal")||!b.has("reference")||!pairHash(b).equals(c.optString("sourceHash")))throw new Exception("导入资料已变化，原作对照过时，请重新分析。");validateComparison(b,c);}
    public static void validateComparison(JSONObject b,JSONObject result)throws Exception{
        field(result,"overview",2000);JSONArray entries=result.optJSONArray("comparisons");if(entries==null||entries.length()>12)throw new Exception("原作对照comparisons须为最多12项的数组");
        for(int i=0;i<entries.length();i++){JSONObject item=entries.getJSONObject(i);String kind=field(item,"kind",20);if(!member(kind,new String[]{"对应关系","差异候选","同人可见","无法确认"}))throw new Exception("对照类型无效");field(item,"statement",250);
            boolean original=checkLocation(b.getJSONObject("referenceOriginal"),item.optJSONObject("original")),fanfic=checkLocation(b.getJSONObject("reference"),item.optJSONObject("fanfic"));
            if(!fanfic||((kind.equals("对应关系")||kind.equals("差异候选"))&&!original))throw new Exception("原作对照缺少双方实际原句依据");
        }
    }
    private static boolean checkLocation(JSONObject r,JSONObject loc)throws Exception{if(loc==null)return false;Object index=loc.opt("segment");if(!(index instanceof Number)||((Number)index).doubleValue()!=((Number)index).intValue())throw new Exception("对照片段编号无效");int n=((Number)index).intValue();String quote=field(loc,"quote",100);JSONArray chunks=r.getJSONArray("chunks");if(n<1||n>chunks.length()||quote.length()<8||!chunks.getString(n-1).contains(quote))throw new Exception("对照原句不存在于所标资料片段");return true;}
    private ReferenceAnalysis(){}
}
