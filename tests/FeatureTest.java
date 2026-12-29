package cn.mozhou.writer;

import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

public final class FeatureTest {
    static int count;
    static void check(boolean value,String message){count++;if(!value)throw new AssertionError(message);}
    interface Work {void run()throws Exception;}
    static void fails(Work action,String message)throws Exception{try{action.run();throw new AssertionError(message);}catch(AssertionError e){throw e;}catch(Exception expected){count++;}}
    static String repeat(String s,int n){StringBuilder b=new StringBuilder();for(int i=0;i<n;i++)b.append(s);return b.toString();}
    static byte[] zip(Map<String,String> entries)throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(out)){for(Map.Entry<String,String> e:entries.entrySet()){z.putNextEntry(new ZipEntry(e.getKey()));z.write(e.getValue().getBytes("UTF-8"));z.closeEntry();}}return out.toByteArray();
    }
    static JSONObject load(String name,byte[] b)throws Exception{return ReferenceBook.load(name,new ByteArrayInputStream(b));}
    static class Model extends EngineTest.Fake {
        int analyses,profiles;boolean badAnalysis;
        Model(JSONObject book){super(book);}
        @Override public String request(String system,String user,int max)throws Exception {
            if(user.contains("独立分析参考书片段")){
                calls++;tasks.add(user);analyses++;
                if(badAnalysis)return "{\"notes\":\"缺少累计特征\"}";
                return "{\"notes\":\"短场景交替，以人物对话推进冲突。\",\"uncertainty\":\"当前片段不能代表全书\",\"facts\":[],\"events\":[],\"characters\":[]}";
            }
            if(user.contains("整理可迁移叙述技巧")){calls++;tasks.add(user);profiles++;return "{\"coverage\":[],\"techniques\":\"保持轻松氛围与对话推进节奏。\",\"directions\":\"创造全新事件。\"}";}
            return super.request(system,user,max);
        }
    }
    public static void main(String[] args)throws Exception {
        check(Credentials.key("  Bearer \"test-example-key\"\n").equals("test-example-key"),"strip prefix quotes and exterior whitespace");
        check(Credentials.key("").isEmpty(),"blank retains saved key");
        fails(()->Credentials.key("ep-example"),"EP is not a credential");fails(()->Credentials.key("key\nwrapped"),"line break rejected");fails(()->Credentials.key("key\u200bhidden"),"invisible character rejected");
        String err=ApiErrors.describe(401,"{\"error\":{\"code\":\"AuthenticationError\",\"message\":\"SECRET_KEY user prompt\"}}","request-001");
        check(err.contains("HTTP 401")&&err.contains("AuthenticationError")&&err.contains("request-001"),"diagnostics keep safe metadata");
        check(!err.contains("SECRET_KEY")&&!err.contains("user prompt")&&!err.contains("API Key 无效或已失效"),"no raw error or false expiry claim");
        check(ApiErrors.describe(401,"not json","bad\nrequest").contains("HTTP 401"),"non JSON error supported");
        check(!ApiErrors.describe(403,"{\"error\":{\"code\":\"bad <script>\"}}","").contains("script"),"unsafe identifiers omitted");
        String original=repeat("第一章：风从河岸吹来。\n他们沿着街道走向旧码头。\n",1000)+"最后一页。";
        JSONObject r=load("测试.TXT",original.getBytes("UTF-8"));ReferenceBook.validate(r);
        JSONArray chunks=r.getJSONArray("chunks");StringBuilder joined=new StringBuilder();for(int i=0;i<chunks.length();i++){joined.append(chunks.getString(i));check(chunks.getString(i).length()<=ReferenceBook.CHUNK,"bounded chunk");}
        check(joined.toString().equals(original),"all imported text preserved in order");check(ReferenceBook.remaining(r)==chunks.length()+1,"analysis estimate includes final synthesis");
        String chinese=repeat("这是采用国标编码的中文小说。",30);
        check(load("国标.txt",chinese.getBytes("GB18030")).getJSONArray("chunks").getString(0).equals(chinese),"GB18030 Chinese supported");
        check(load("unicode.txt",chinese.getBytes("UTF-16")).getJSONArray("chunks").getString(0).equals(chinese),"UTF16 BOM supported");
        fails(()->load("test.pdf",original.getBytes("UTF-8")),"unsupported formats rejected");fails(()->load("empty.txt",new byte[0]),"empty import rejected");
        Map<String,String> epub=new LinkedHashMap<>();
        epub.put("META-INF/container.xml","<container xmlns='urn:oasis:names:tc:opendocument:xmlns:container'><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>");
        epub.put("OPS/book.opf","<package xmlns='http://www.idpf.org/2007/opf'><manifest><item id='a' href='part/a.xhtml'/><item id='b' href='part/b.xhtml'/></manifest><spine><itemref idref='a'/><itemref idref='b'/></spine></package>");
        epub.put("OPS/part/b.xhtml","<html xmlns='http://www.w3.org/1999/xhtml'><head><title>不应成为正文</title></head><body><p>第二章"+repeat("迟到的客人。",40)+"</p></body></html>");
        epub.put("OPS/part/a.xhtml","<html xmlns='http://www.w3.org/1999/xhtml'><body><p>第一章"+repeat("河边的灯。",40)+"</p><script>不应包含脚本</script></body></html>");
        JSONObject er=load("小说.epub",zip(epub));String et=er.getJSONArray("chunks").getString(0);
        check(et.indexOf("第一章")<et.indexOf("第二章"),"EPUB uses spine order despite ZIP order");check(!et.contains("不应"),"EPUB excludes scripts and metadata");
        epub.put("OPS/part/a.xhtml","<!DOCTYPE html [<!ENTITY xxe SYSTEM 'file:///etc/passwd'>]><html xmlns='http://www.w3.org/1999/xhtml'><body><p>&xxe;"+repeat("安全正文。",50)+"</p></body></html>");
        check(!load("entity.epub",zip(epub)).toString().contains("root:"),"external entity not read");
        epub.put("OPS/book.opf","<package xmlns='http://www.idpf.org/2007/opf'><manifest><item id='a' href='https://example.invalid/chapter.xhtml'/></manifest><spine><itemref idref='a'/></spine></package>");
        fails(()->load("external.epub",zip(epub)),"external EPUB resources rejected");
        JSONObject b=EngineTest.book(1);b.put("reference",r).put("referenceFocus","节奏与氛围");Model m=new Model(b);
        new Engine(m,b,8192,true).run();check(m.calls==1&&r.getJSONArray("notes").length()==1&&b.getString("bible").isEmpty(),"single step analyzes one reference chunk before writing");
        b=new JSONObject(b.toString());r=b.getJSONObject("reference");m=new Model(b);new Engine(m,b,8192,false).run();
        check(m.analyses==chunks.length()-1&&m.profiles==1,"resume skips completed reference chunk after JSON restore");
        check(Book.completed(b)==1&&!r.getString("profile").isEmpty(),"reference flow completes book");
        boolean inherited=false;for(String task:m.tasks)if(task.contains("写完整一章正文")){inherited=task.contains("【参考书的抽象创作特征】")&&task.contains("用户新书要求优先")&&!task.contains(original);}
        check(inherited,"draft prompt uses derived features rather than reference full text");
        int calls=m.calls;new Engine(m,b,8192,false).run();check(m.calls==calls,"completed reference analysis is idempotent");
        JSONObject bad=EngineTest.book(1);bad.put("reference",load("test.txt",original.getBytes("UTF-8")));Model badModel=new Model(bad);badModel.badAnalysis=true;
        fails(()->new Engine(badModel,bad,8192,false).run(),"invalid analysis stops");check(bad.getJSONObject("reference").getJSONArray("notes").length()==0,"invalid analysis cannot advance checkpoint");
        badModel.badAnalysis=false;badModel.cancel=true;int previous=badModel.calls;
        fails(()->new Engine(badModel,bad,8192,false).run(),"cancelled reference stops");check(badModel.calls==previous,"cancel does not consume another call");
        System.out.println("PASS: "+count+" feature assertions; credential cleanup, HTTP errors, text encoding, EPUB spine/entities, reference analysis, durable resume and prompt propagation.");
    }
}
