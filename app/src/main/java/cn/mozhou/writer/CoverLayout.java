package cn.mozhou.writer;
import java.util.*;
/** Deterministic, Unicode-safe title layout shared by preview and export. */
public final class CoverLayout {
    public static String clean(String s){return s==null?"":s.replaceAll("[\\r\\n\\t]+"," ").trim();}
    public static List<String> vertical(String text,int perColumn){
        if(perColumn<1)throw new IllegalArgumentException("每列字数无效");
        List<String> out=new ArrayList<>();StringBuilder line=new StringBuilder();int count=0;
        for(int i=0;i<text.length();){int cp=text.codePointAt(i);i+=Character.charCount(cp);if(count==perColumn){out.add(line.toString());line.setLength(0);count=0;}line.appendCodePoint(cp);count++;}
        if(count>0)out.add(line.toString());return out;
    }
    public static float verticalSize(String text){int n=text.codePointCount(0,text.length());if(n==0)return 116;for(int size=116;size>=36;size-=2){int rows=(int)(1080/(size*1.16f));int cols=(n+rows-1)/rows;if(cols*size*1.22f<=390)return size;}throw new IllegalArgumentException("书名过长，请缩短后预览。");}
}
