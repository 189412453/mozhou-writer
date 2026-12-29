package cn.mozhou.writer;
import java.util.*;
public final class CoverLayoutTest {
    static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError("封面布局检查 "+checks);}
    public static void main(String[] args){
        check(CoverLayout.clean(" \n檐下\t风铃\r\n ").equals("檐下 风铃"));check(CoverLayout.clean(null).equals(""));
        String title="檐下风铃与旧巷门";List<String> c=CoverLayout.vertical(title,4);check(c.size()==2);check(c.get(0).equals("檐下风铃"));check(c.get(1).equals("与旧巷门"));
        String unicode="甲😀乙𠮷丙";List<String> u=CoverLayout.vertical(unicode,2);check(u.size()==3);check(String.join("",u).equals(unicode));check(u.get(0).codePointCount(0,u.get(0).length())==2);
        for(int length:new int[]{1,2,8,20,40,80,120}){StringBuilder text=new StringBuilder();for(int i=0;i<length;i++)text.appendCodePoint(i%2==0?0x1f600:'书');String s=text.toString();float size=CoverLayout.verticalSize(s);int rows=(int)(1080/(size*1.16f));List<String> parts=CoverLayout.vertical(s,rows);check(parts.size()*size*1.22f<=390);check(String.join("",parts).equals(s));for(String line:parts)check(line.codePointCount(0,line.length())<=rows);}
        check(CoverLayout.vertical("",8).isEmpty());try{CoverLayout.vertical("甲",0);throw new AssertionError();}catch(IllegalArgumentException ok){checks++;}
        System.out.println("Cover layout: "+checks+" checks passed");
    }
}
