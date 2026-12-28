package cn.mozhou.writer;

import org.json.*;
import java.io.*;

public final class ReferenceBoundaryTest {
    static int assertions;
    static void check(boolean value,String reason){assertions++;if(!value)throw new AssertionError(reason);}
    static String repeat(String value,int count){StringBuilder out=new StringBuilder();for(int i=0;i<count;i++)out.append(value);return out.toString();}
    static String join(JSONObject reference)throws Exception {
        StringBuilder out=new StringBuilder();JSONArray chunks=reference.getJSONArray("chunks");
        for(int i=0;i<chunks.length();i++){
            String text=chunks.getString(i);check(text.length()>0&&text.length()<=ReferenceBook.CHUNK,"strict segment limit");
            check(!Character.isHighSurrogate(text.charAt(text.length()-1)),"no trailing half of surrogate pair");
            check(!Character.isLowSurrogate(text.charAt(0)),"no leading half of surrogate pair");out.append(text);
        }
        return out.toString();
    }
    static JSONObject record(String first,String second)throws Exception {
        return new JSONObject().put("name","local-test.txt").put("chars",first.length()+second.length())
            .put("chunks",new JSONArray().put(first).put(second)).put("notes",new JSONArray()).put("profile","");
    }
    static void rejected(JSONObject reference,String reason)throws Exception {
        try{ReferenceBook.validate(reference);throw new AssertionError(reason);}catch(AssertionError e){throw e;}catch(Exception expected){assertions++;}
    }
    public static void main(String[] args)throws Exception {
        for(int offset=-1;offset<=1;offset++){
            String raw=repeat("字",ReferenceBook.CHUNK+offset)+"\n"+repeat("后",ReferenceBook.CHUNK)+"\n"+repeat("文",250);
            JSONObject r=ReferenceBook.load("boundary.txt",new ByteArrayInputStream(raw.getBytes("UTF-8")));
            ReferenceBook.validate(r);check(join(r).equals(raw),"newline boundary preserves all text, offset "+offset);
            JSONObject restored=new JSONObject(r.toString());ReferenceBook.validate(restored);check(join(restored).equals(raw),"JSON restoration preserves text");
        }
        String unicode=repeat("字",ReferenceBook.CHUNK-1)+"\uD83D\uDE00"+repeat("后",250);
        JSONObject r=ReferenceBook.load("unicode.txt",new ByteArrayInputStream(unicode.getBytes("UTF-8")));
        check(join(r).equals(unicode),"surrogate pair preserved at boundary");
        String first=repeat("字",ReferenceBook.CHUNK)+"\n",last=repeat("后",250);
        JSONObject old=record(first,last);ReferenceBook.validate(old);
        check(join(old).equals(first+last),"legacy pending import repaired without text loss");
        check(old.getJSONArray("notes").length()==0&&old.optString("profile").isEmpty(),"no analysis invented by migration");
        String once=old.toString();ReferenceBook.validate(old);check(once.equals(old.toString()),"migration idempotent");
        JSONObject analyzed=record(first,last);analyzed.getJSONArray("notes").put("Previously analyzed segment");
        rejected(analyzed,"analyzed references must not be silently reset");check(analyzed.getJSONArray("notes").length()==1,"existing analysis retained on validation error");
        JSONObject unknown=record(repeat("字",ReferenceBook.CHUNK)+"x",last);rejected(unknown,"unknown oversized segment remains invalid");
        JSONObject excessive=record(repeat("字",ReferenceBook.CHUNK+1)+"\n",last);rejected(excessive,"migration handles only the exact known boundary shape");
        System.out.println("PASS: "+assertions+" reference boundary assertions; newline offsets, Unicode, full-text preservation, legacy draft repair and strict rejection of unrelated invalid records.");
    }
}
