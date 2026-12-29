package cn.mozhou.writer;

import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/** Bounded local import. EPUB text follows the OPF spine, never ZIP entry order. */
public final class ReferenceBook {
    public static final int MAX_BYTES=16*1024*1024, MAX_CHARS=3000000, CHUNK=12000;
    public static byte[] bytes(InputStream input,int limit)throws IOException {
        if(input==null)throw new IOException("无法读取文件。");
        try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>limit)throw new IOException("文件过大，支持最大16 MB、300万字参考书；请拆分后导入。");out.write(buffer,0,n);}return out.toByteArray();
        }
    }
    public static String decode(byte[] data)throws Exception {
        if(data.length>=2&&((data[0]==(byte)0xff&&data[1]==(byte)0xfe)||(data[0]==(byte)0xfe&&data[1]==(byte)0xff)))return new String(data,"UTF-16");
        try{return Charset.forName("UTF-8").newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();}
        catch(CharacterCodingException e){return Charset.forName("GB18030").newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();}
    }
    public static JSONObject load(String name,InputStream in)throws Exception {
        byte[] raw=bytes(in,MAX_BYTES);String value;
        if(name.toLowerCase(Locale.ROOT).endsWith(".epub"))value=epub(raw);
        else if(name.toLowerCase(Locale.ROOT).endsWith(".txt"))value=decode(raw);
        else throw new Exception("请导入 TXT 或无加密 EPUB；PDF、扫描件与 Word 暂不支持。");
        value=value.replace("\uFEFF","").replace("\r\n","\n").replace('\r','\n').trim();
        if(value.length()<200)throw new Exception("参考书正文不足200字，或文件中没有可读取的文字。");
        if(value.length()>MAX_CHARS)throw new Exception("正文超过300万字，请拆分后导入。");
        if(value.indexOf('\u0000')>=0)throw new Exception("文件不是可读取的文本，请转换为 UTF-8 TXT 后导入。");
        JSONObject result=new JSONObject().put("name",name).put("chars",value.length()).put("chunks",split(value)).put("notes",new JSONArray()).put("profile","");
        ReferenceAnalysis.initialize(result);validate(result);return result;
    }
    private static JSONArray split(String value){
        JSONArray chunks=new JSONArray();int start=0;
        while(start<value.length()){
            int end=Math.min(start+CHUNK,value.length());
            if(end<value.length()){
                // end is exclusive: including a newline at end would exceed CHUNK by one.
                int newline=value.lastIndexOf('\n',end-1);if(newline>start+CHUNK*3/4)end=newline+1;
                if(end<value.length()&&Character.isHighSurrogate(value.charAt(end-1))&&Character.isLowSurrogate(value.charAt(end)))end--;
            }
            chunks.put(value.substring(start,end));start=end;
        }
        return chunks;
    }
    /** Upgrade only the known off-by-one shape, before any analysis has started. */
    private static void repairPendingBoundary(JSONObject r)throws Exception {
        JSONArray chunks=r.getJSONArray("chunks"),notes=r.getJSONArray("notes");
        if(notes.length()!=0||!r.optString("profile").isEmpty()||!r.optString("overview").isEmpty()||chunks.length()==0||chunks.length()>400)return;
        boolean legacy=false;int total=0;
        for(int i=0;i<chunks.length();i++){
            Object value=chunks.get(i);if(!(value instanceof String)||((String)value).isEmpty())return;
            String text=(String)value;total+=text.length();if(total>MAX_CHARS)return;
            if(text.length()>CHUNK){if(text.length()!=CHUNK+1||text.charAt(CHUNK)!='\n')return;legacy=true;}
        }
        if(!legacy||total<200)return;
        StringBuilder text=new StringBuilder(total);for(int i=0;i<chunks.length();i++)text.append(chunks.getString(i));
        r.put("chunks",split(text.toString())).put("chars",total);
    }
    public static int remaining(JSONObject r){return r==null?0:Math.max(0,r.optJSONArray("chunks").length()-r.optJSONArray("notes").length())+(r.optString("profile").isEmpty()?1:0);}
    public static void validate(JSONObject r)throws Exception {
        repairPendingBoundary(r);
        JSONArray chunks=r.getJSONArray("chunks"),notes=r.getJSONArray("notes");
        if(chunks.length()==0||chunks.length()>400||notes.length()>chunks.length())throw new Exception("参考书分析进度无效。");
        int total=0;for(int i=0;i<chunks.length();i++){Object o=chunks.get(i);if(!(o instanceof String)||((String)o).isEmpty()||((String)o).length()>CHUNK)throw new Exception("参考书正文分段无效。");total+=((String)o).length();}
        if(total>MAX_CHARS||total<200)throw new Exception("参考书正文长度无效。");
        for(int i=0;i<notes.length();i++)if(!(notes.get(i) instanceof String)||notes.getString(i).length()>1200)throw new Exception("参考书分析数据无效。");
        if(r.optString("overview").length()>5000)throw new Exception("参考书累计分析过长。");
        if(r.optString("profile").length()>6000)throw new Exception("参考书创作特征过长。");
        if(!r.optString("profile").isEmpty()&&notes.length()!=chunks.length())throw new Exception("参考书分析尚未完整。");
        ReferenceAnalysis.validate(r);
    }
    private static Document xml(byte[] data)throws Exception {
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setExpandEntityReferences(false);
        DocumentBuilder b=f.newDocumentBuilder();
        b.setEntityResolver((publicId,systemId)->new InputSource(new StringReader("")));
        b.setErrorHandler(new org.xml.sax.helpers.DefaultHandler(){@Override public void fatalError(org.xml.sax.SAXParseException e)throws org.xml.sax.SAXException{throw e;}});
        return b.parse(new ByteArrayInputStream(data));
    }
    private static byte[] entry(Map<String,byte[]> entries,String name)throws Exception {
        byte[] result=entries.get(name);if(result==null)throw new Exception("EPUB 缺少正文或目录文件："+name);return result;
    }
    private static String resolve(String base,String href)throws Exception {
        URI path=new URI(base).resolve(href).normalize();String p=path.getPath();
        if(path.isAbsolute()||path.getAuthority()!=null||p==null||p.startsWith("/")||p.startsWith("../")||p.contains("\\"))throw new Exception("EPUB 含无效的资源路径。");
        return p;
    }
    private static void content(Node node,StringBuilder out)throws Exception {
        String tag=node.getLocalName();if(tag==null)tag=node.getNodeName();
        if("script".equalsIgnoreCase(tag)||"style".equalsIgnoreCase(tag)||"head".equalsIgnoreCase(tag))return;
        if(node.getNodeType()==Node.TEXT_NODE||node.getNodeType()==Node.CDATA_SECTION_NODE){out.append(node.getNodeValue());if(out.length()>MAX_CHARS)throw new Exception("EPUB 正文超过300万字。");return;}
        for(Node c=node.getFirstChild();c!=null;c=c.getNextSibling())content(c,out);
        if(tag.matches("(?i)p|div|section|h[1-6]|br|li|tr"))out.append('\n');
    }
    private static String epub(byte[] raw)throws Exception {
        Map<String,byte[]> entries=new HashMap<>();int total=0,expanded=0,count=0;
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(raw))){ZipEntry e;
            while((e=zip.getNextEntry())!=null){
                if(++count>4000)throw new Exception("EPUB 文件条目过多。");if(e.isDirectory())continue;
                String n=e.getName(),lower=n.toLowerCase(Locale.ROOT);
                boolean keep=lower.endsWith(".xml")||lower.endsWith(".opf")||lower.endsWith(".xhtml")||lower.endsWith(".html")||lower.endsWith(".htm");
                ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int got;
                while((got=zip.read(buf))!=-1){expanded+=got;if(expanded>96*1024*1024)throw new Exception("EPUB 解压内容过大，请转换成 TXT 后导入。");if(!keep)continue;total+=got;if(total>24*1024*1024||out.size()+got>2*1024*1024)throw new Exception("EPUB 解压正文过大，请拆分后导入。");out.write(buf,0,got);}
                if(keep&&entries.put(n,out.toByteArray())!=null)throw new Exception("EPUB 含重复文件。");
            }
        }
        Document container=xml(entry(entries,"META-INF/container.xml"));NodeList rootfiles=container.getElementsByTagNameNS("*","rootfile");
        if(rootfiles.getLength()==0)throw new Exception("EPUB 目录格式不正确。");
        String opf=resolve("",((Element)rootfiles.item(0)).getAttribute("full-path"));Document packageDoc=xml(entry(entries,opf));
        Map<String,String> items=new HashMap<>();NodeList manifest=packageDoc.getElementsByTagNameNS("*","item");
        for(int i=0;i<manifest.getLength();i++){Element item=(Element)manifest.item(i);items.put(item.getAttribute("id"),item.getAttribute("href"));}
        StringBuilder result=new StringBuilder();NodeList spine=packageDoc.getElementsByTagNameNS("*","itemref");
        for(int i=0;i<spine.getLength();i++){
            Element item=(Element)spine.item(i);if("no".equals(item.getAttribute("linear")))continue;
            String href=items.get(item.getAttribute("idref"));if(href==null)throw new Exception("EPUB 正文索引缺失。");
            Document html=xml(entry(entries,resolve(opf,href)));NodeList bodies=html.getElementsByTagNameNS("*","body");
            if(bodies.getLength()==0)throw new Exception("EPUB 正文格式不正确，可能已加密或损坏。请改用 TXT。");
            content(bodies.item(0),result);result.append("\n\n");
        }
        return result.toString();
    }
    private ReferenceBook(){}
}
