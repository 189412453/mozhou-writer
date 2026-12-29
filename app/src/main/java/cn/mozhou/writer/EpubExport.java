package cn.mozhou.writer;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.text.SimpleDateFormat;

/** EPUB3 with stored first mimetype, real chapter spine/navigation and optional JPEG cover. */
public final class EpubExport {
    private static String xml(String s){StringBuilder out=new StringBuilder();for(int offset=0;offset<s.length();){int c=s.codePointAt(offset);offset+=Character.charCount(c);if(c!=9&&c!=10&&c!=13&&(c<32||c==0xFFFE||c==0xFFFF||(c>=0xD800&&c<=0xDFFF)))continue;switch(c){case '&':out.append("&amp;");break;case '<':out.append("&lt;");break;case '>':out.append("&gt;");break;case '"':out.append("&quot;");break;default:out.appendCodePoint(c);}}return out.toString();}
    private static void entry(ZipOutputStream zip,String name,String text)throws Exception{entry(zip,name,text.getBytes("UTF-8"));}
    private static void entry(ZipOutputStream zip,String name,byte[] data)throws Exception{zip.putNextEntry(new ZipEntry(name));zip.write(data);zip.closeEntry();}
    private static String page(String title,String body){return "<?xml version=\"1.0\" encoding=\"UTF-8\"?><html xmlns=\"http://www.w3.org/1999/xhtml\" lang=\"zh-CN\"><head><title>"+xml(title)+"</title><meta charset=\"UTF-8\"/><link rel=\"stylesheet\" type=\"text/css\" href=\"style.css\"/></head><body>"+body+"</body></html>";}
    public static void write(JSONObject book,OutputStream stream,byte[] cover)throws Exception{
        String title=book.optString("title","未命名作品");JSONArray chapters=book.getJSONArray("chapters");List<Integer> included=new ArrayList<>();for(int i=0;i<chapters.length();i++)if(!chapters.getJSONObject(i).optString("text").trim().isEmpty())included.add(i);if(included.isEmpty())throw new Exception("尚无正文可导出。");if(cover!=null&&(cover.length<4||cover.length>8*1024*1024))throw new Exception("封面图片大小无效。");
        try(ZipOutputStream zip=new ZipOutputStream(stream)){
            byte[] mime="application/epub+zip".getBytes("US-ASCII");ZipEntry first=new ZipEntry("mimetype");first.setMethod(ZipEntry.STORED);first.setSize(mime.length);first.setCompressedSize(mime.length);CRC32 crc=new CRC32();crc.update(mime);first.setCrc(crc.getValue());zip.putNextEntry(first);zip.write(mime);zip.closeEntry();
            entry(zip,"META-INF/container.xml","<?xml version=\"1.0\"?><container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>");
            entry(zip,"OEBPS/style.css","body{line-height:1.8;font-family:serif}h1{font-size:1.5em;text-align:center}p{margin:0.7em 0;text-indent:2em}.cover{text-align:center;margin:0}.cover img{max-width:100%;max-height:100vh}nav ol{line-height:1.8}");
            StringBuilder manifest=new StringBuilder("<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/><item id=\"css\" href=\"style.css\" media-type=\"text/css\"/>"),spine=new StringBuilder(),toc=new StringBuilder();
            if(cover!=null){entry(zip,"OEBPS/cover.jpg",cover);entry(zip,"OEBPS/cover.xhtml",page(title,"<div class=\"cover\"><img src=\"cover.jpg\" alt=\""+xml(title)+"\"/></div>"));manifest.append("<item id=\"cover-image\" href=\"cover.jpg\" media-type=\"image/jpeg\" properties=\"cover-image\"/><item id=\"cover\" href=\"cover.xhtml\" media-type=\"application/xhtml+xml\"/>");spine.append("<itemref idref=\"cover\"/>");}
            for(int i:included){JSONObject c=chapters.getJSONObject(i);String name=String.format(Locale.ROOT,"chapter%04d.xhtml",i+1),heading="第"+(i+1)+"章 "+c.optString("title")+(!c.optBoolean("done")?"（待完成）":"unchecked".equals(c.optString("qualityStatus"))?"（审校未完成）":"warnings".equals(c.optString("qualityStatus"))?"（留有检查提醒）":"");StringBuilder body=new StringBuilder("<h1>").append(xml(heading)).append("</h1>");for(String paragraph:c.getString("text").split("\\r\\n|\\r|\\n",-1))body.append(paragraph.isEmpty()?"<p><br/></p>":"<p>"+xml(paragraph)+"</p>");entry(zip,"OEBPS/"+name,page(heading,body.toString()));manifest.append("<item id=\"ch").append(i+1).append("\" href=\"").append(name).append("\" media-type=\"application/xhtml+xml\"/>");spine.append("<itemref idref=\"ch").append(i+1).append("\"/>");toc.append("<li><a href=\"").append(name).append("\">").append(xml(heading)).append("</a></li>");}
            entry(zip,"OEBPS/nav.xhtml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" lang=\"zh-CN\"><head><title>目录</title><link rel=\"stylesheet\" href=\"style.css\"/></head><body><nav epub:type=\"toc\" id=\"toc\"><h1>"+xml(title)+"</h1><ol>"+toc+"</ol></nav></body></html>");
            SimpleDateFormat format=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.ROOT);format.setTimeZone(TimeZone.getTimeZone("UTC"));String id=book.optString("id",UUID.randomUUID().toString());
            entry(zip,"OEBPS/content.opf","<?xml version=\"1.0\" encoding=\"UTF-8\"?><package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"bookid\" xml:lang=\"zh-CN\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:identifier id=\"bookid\">urn:uuid:"+xml(id)+"</dc:identifier><dc:title>"+xml(title)+"</dc:title><dc:language>zh-CN</dc:language><meta property=\"dcterms:modified\">"+format.format(new Date())+"</meta>"+(cover==null?"":"<meta name=\"cover\" content=\"cover-image\"/>")+"</metadata><manifest>"+manifest+"</manifest><spine>"+spine+"</spine></package>");
        }
    }
}
