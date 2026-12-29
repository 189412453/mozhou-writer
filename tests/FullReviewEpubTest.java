package cn.mozhou.writer;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;

public final class FullReviewEpubTest {
    static int assertions;
    static void check(boolean value,String why){assertions++;if(!value)throw new AssertionError(why);}
    static final String LEFT="林舟把钥匙放进左口袋。",RIGHT="林舟从右口袋取出钥匙。",FIXED="林舟从左口袋取出钥匙。";
    static String repeat(String s,int n){StringBuilder b=new StringBuilder();for(int i=0;i<n;i++)b.append(s);return b.toString();}
    static JSONObject book()throws Exception{JSONObject b=EngineTest.book(3);b.put("bible","小镇书店规则").put("status","已完结").put("audit","旧版仅检查了摘要");for(int i=0;i<3;i++){String text=(i==0?LEFT:i==1?RIGHT:"姐姐打开旧书店。")+repeat("窗内的灯亮着，街道上传来脚步声。",30);b.getJSONArray("chapters").put(new JSONObject().put("number",i+1).put("title","章节"+i).put("beats","书店见面").put("text",text).put("draft","初稿"+i).put("summary","旧摘要"+i).put("done",true));}return b;}
    static class Host implements Engine.Host {
        JSONObject b,saved;int calls,failAt=-1,scan,review,verify;boolean cancelled,pauseRetry,invalidScan,invalidReview,rejectVerify,invalidVerify,badEvidence;List<String> tasks=new ArrayList<>();
        Host(JSONObject b){this.b=b;}public boolean cancelled(){return cancelled;}
        public void checkpoint(JSONObject book)throws Exception{saved=new JSONObject(book.toString());if(pauseRetry&&book.optString("step").contains("精简重试"))cancelled=true;}
        public String request(String system,String user,int max)throws Exception{
            if(b.optInt("calls")>=b.optInt("budget"))throw new Exception("budget limit");calls++;b.put("calls",b.optInt("calls")+1);checkpoint(b);if(calls==failAt)throw new Exception("network lost");tasks.add(user);
            if(user.contains("【全书复审事实索引】")){scan++;if(invalidScan)return "{}";Matcher m=Pattern.compile("【第(\\d+)章完整正文】").matcher(user);if(!m.find())throw new AssertionError("chapter absent");int n=Integer.parseInt(m.group(1));return new JSONObject().put("facts",new JSONArray().put(new JSONObject().put("entity",n==3?"姐姐":"林舟").put("attribute","位置").put("fact",n==1?"左口袋":n==2?"右口袋":"书店").put("quote",n==1?LEFT:n==2?RIGHT:"姐姐打开旧书店。"))).toString();}
            if(user.contains("【全书复审逐章核查】")){review++;if(invalidReview)return "{broken";Matcher m=Pattern.compile("【当前第(\\d+)章完整正文】").matcher(user);m.find();int n=Integer.parseInt(m.group(1));JSONArray patches=new JSONArray();if(n==2)patches.put(new JSONObject().put("find",RIGHT).put("replace",FIXED).put("reason","前章钥匙在左口袋，未交代转移").put("evidenceChapter",1).put("evidenceQuote",badEvidence?"不在书中的原句":LEFT));return new JSONObject().put("patches",patches).put("unresolved",new JSONArray()).toString();}
            if(user.contains("【全书复审修订验证】")){verify++;if(invalidVerify)return "{}";return new JSONObject().put("ok",!rejectVerify).put("issues",rejectVerify?new JSONArray().put("不能确认是否省略了转移动作"):new JSONArray()).toString();}
            throw new AssertionError("unknown full review prompt");
        }
    }
    static Map<String,byte[]> epub(JSONObject b,byte[] cover)throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();EpubExport.write(b,out,cover);Map<String,byte[]> files=new LinkedHashMap<>();try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))){ZipEntry e;boolean first=true;while((e=zip.getNextEntry())!=null){ByteArrayOutputStream body=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=zip.read(buf))!=-1)body.write(buf,0,n);if(first){check(e.getName().equals("mimetype")&&e.getMethod()==ZipEntry.STORED&&new String(body.toByteArray(),"UTF-8").equals("application/epub+zip"),"EPUB first mimetype stored without compression");first=false;}files.put(e.getName(),body.toByteArray());}}return files;}
    static Document xml(byte[] data)throws Exception{DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);f.setFeature("http://xml.org/sax/features/external-general-entities",false);f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);return f.newDocumentBuilder().parse(new ByteArrayInputStream(data));}
    public static void main(String[] args)throws Exception{
        JSONObject b=book();String original=b.getJSONArray("chapters").getJSONObject(1).getString("text");FullBookReview.prepare(b);Host h=new Host(b);new FullBookReview(h,b,8192,false).run();JSONObject s=b.getJSONObject("fullReview");
        check(h.scan==3&&h.review==3&&h.verify==1&&h.calls==7,"two full prose passes plus one independent patch verification");
        check("done".equals(s.getString("phase"))&&Book.completed(b)==3,"full review completes without rewriting done flags");
        check(b.getJSONArray("chapters").getJSONObject(1).getString("text").contains(FIXED)&&s.getJSONArray("baseline").getJSONObject(1).getString("text").equals(original),"verified minimal patch applied and original fully preserved");
        check(b.getJSONArray("chapters").getJSONObject(1).getString("draft").equals("初稿1")&&"local_excerpt".equals(b.getJSONArray("chapters").getJSONObject(1).optString("summarySource")),"initial draft retained and stale memory replaced explicitly");
        check(h.tasks.stream().filter(x->x.contains("逐章核查")&&x.contains("【当前第2章")).findFirst().get().contains("姐姐打开旧书店。"),"review uses indexed evidence from later chapters");
        check(FullBookReview.report(b).contains("不能保证零漏洞")&&FullBookReview.report(b).contains("修订已验证并应用"),"report states scope and limitations");int calls=h.calls;new FullBookReview(h,b,8192,false).run();check(h.calls==calls,"finished review idempotent");
        FullBookReview.restore(b);check(b.getJSONArray("chapters").getJSONObject(1).getString("text").equals(original)&&b.getJSONArray("chapters").getJSONObject(1).getString("summary").equals("旧摘要1"),"restore returns exact before-review prose and memory");
        FullBookReview.prepare(b);check(b.getJSONArray("fullReviewHistory").length()==1,"new round archives previous backup and report");
        for(int fail=1;fail<=7;fail++){
            b=book();FullBookReview.prepare(b);h=new Host(b);h.failAt=fail;try{new FullBookReview(h,b,8192,false).run();throw new AssertionError("failure expected");}catch(Exception e){check(e.getMessage().equals("network lost"),"transport failure propagated "+fail);}
            b=new JSONObject(h.saved.toString());Host resumed=new Host(b);new FullBookReview(resumed,b,8192,false).run();check("done".equals(b.getJSONObject("fullReview").optString("phase"))&&b.getJSONArray("chapters").getJSONObject(1).getString("text").contains(FIXED),"serialized checkpoint resumes at request boundary "+fail);
        }
        b=book();FullBookReview.prepare(b);h=new Host(b);int iterations=0;while(FullBookReview.active(b)){int before=h.calls;new FullBookReview(h,b,8192,true).run();check(h.calls-before<=1,"single-step one successful index/review/verification");b=new JSONObject(b.toString());h.b=b;if(++iterations>12)throw new AssertionError("loop");}check(h.calls==7,"single-step never repeats completed requests");
        for(String mode:new String[]{"reject","invalidVerify","badEvidence","invalidReview","invalidScan"}){
            b=book();original=b.getJSONArray("chapters").getJSONObject(1).getString("text");FullBookReview.prepare(b);h=new Host(b);h.rejectVerify=mode.equals("reject");h.invalidVerify=mode.equals("invalidVerify");h.badEvidence=mode.equals("badEvidence");h.invalidReview=mode.equals("invalidReview");h.invalidScan=mode.equals("invalidScan");new FullBookReview(h,b,8192,false).run();
            check("done".equals(b.getJSONObject("fullReview").getString("phase")),"invalid model result leaves explicit record and finishes "+mode);
            if(!mode.equals("invalidScan"))check(original.equals(b.getJSONArray("chapters").getJSONObject(1).getString("text")),"unverified or ungrounded patch never alters prose "+mode);
            check(FullBookReview.report(b).contains(mode.equals("invalidScan")?"索引未完成":mode.equals("badEvidence")||mode.equals("invalidReview")?"核查未完成":"原稿未修改"),"report exposes incomplete stage "+mode);
        }
        b=book();FullBookReview.prepare(b);h=new Host(b);h.invalidScan=true;h.pauseRetry=true;try{new FullBookReview(h,b,8192,false).run();throw new AssertionError("pause expected");}catch(InterruptedException e){check(h.calls==1,"pause before second format attempt");}b=new JSONObject(h.saved.toString());Host resume=new Host(b);new FullBookReview(resume,b,8192,false).run();check(resume.calls==7,"saved compact retry does not repeat first invalid request");
        b=book();b.put("budget",3);FullBookReview.prepare(b);h=new Host(b);try{new FullBookReview(h,b,8192,false).run();throw new AssertionError("budget expected");}catch(Exception e){check(e.getMessage().equals("budget limit")&&h.scan==3&&h.review==0,"full review honors shared budget");}b.put("budget",200);new FullBookReview(h,b,8192,false).run();check(h.scan==3&&h.review==3,"budget extension resumes review without rebuilding index");
        b=book();FullBookReview.prepare(b);b.getJSONArray("chapters").getJSONObject(0).put("text","新编辑的正文");h=new Host(b);try{new FullBookReview(h,b,8192,false).run();throw new AssertionError("stale expected");}catch(Exception e){check(e.getMessage().contains("正文已变化")&&h.calls==0,"stale review cannot overwrite new text");}
        JSONObject exported=Book.create("原创","自然",286,1000,10000);exported.put("title","书名 <风铃> & 门").put("apiKey","TEST-PRIVATE-MUST-NOT-EXPORT").put("bible","PRIVATE-SETTING");for(int i=0;i<286;i++)exported.getJSONArray("chapters").put(new JSONObject().put("title","章节 & "+i).put("text","她说：<你好> & 再见。\n第二段😀\r\n末段。").put("done",true));
        Map<String,byte[]> files=epub(exported,null);check(files.containsKey("OEBPS/chapter0286.xhtml")&&!files.containsKey("OEBPS/cover.jpg"),"all 286 real chapters exported without forced cover");
        Document opf=xml(files.get("OEBPS/content.opf")),nav=xml(files.get("OEBPS/nav.xhtml"));check(opf.getElementsByTagNameNS("http://www.idpf.org/2007/opf","itemref").getLength()==286&&nav.getElementsByTagNameNS("http://www.w3.org/1999/xhtml","li").getLength()==286,"spine and navigation cover every chapter in order");
        check(xml(files.get("META-INF/container.xml")).getDocumentElement().getLocalName().equals("container"),"standard EPUB container XML");
        boolean valid=true;for(Map.Entry<String,byte[]> e:files.entrySet())if(e.getKey().endsWith("xhtml")){try{xml(e.getValue());}catch(Exception problem){valid=false;}}check(valid,"every chapter and navigation XML well formed with escaped Chinese, symbols and emoji");
        String all=new String(files.get("OEBPS/chapter0001.xhtml"),"UTF-8")+new String(files.get("OEBPS/content.opf"),"UTF-8");check(all.contains("&lt;你好&gt; &amp;")&&!all.contains("TEST-PRIVATE")&&!all.contains("PRIVATE-SETTING"),"body XML escaped and private settings excluded");
        files=epub(exported,new byte[]{(byte)255,(byte)216,(byte)255,(byte)217});check(files.containsKey("OEBPS/cover.xhtml")&&new String(files.get("OEBPS/content.opf"),"UTF-8").contains("properties=\"cover-image\""),"optional cover declared in manifest and cover page");check(xml(files.get("OEBPS/content.opf")).getElementsByTagNameNS("http://www.idpf.org/2007/opf","itemref").getLength()==287,"cover precedes all chapters in reading order");
        LiveProgress progress=new LiveProgress("id","书名","运行中","全书复审",4,6,7,200,9,true);check(progress.summary("",0,0,0,false,"").contains("复审进度 4 / 6 步"),"notification distinguishes review work from finished chapter count");
        System.out.println("PASS: "+assertions+" full-review/EPUB assertions; evidence, verified patches, original backups, interruptions, shared budgets, 286-chapter EPUB spine and XML. Cover rendering requires Android device validation.");
    }
}
