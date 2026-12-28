package cn.mozhou.writer;

import android.content.*;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.util.*;

public final class Store {
    private final File root;
    private static final Object LOCK=new Object();
    public Store(Context c){root=new File(c.getFilesDir(),"books");root.mkdirs();}
    private File path(String id){if(id==null||!id.matches("[a-f0-9-]{36}"))throw new IllegalArgumentException("无效作品编号");return new File(root,id+".json");}
    public void save(JSONObject b)throws Exception {synchronized(LOCK){
        b.put("updated",System.currentTimeMillis());AtomicFile f=new AtomicFile(path(b.getString("id")));FileOutputStream out=null;
        try{out=f.startWrite();out.write(b.toString().getBytes("UTF-8"));f.finishWrite(out);}catch(Exception e){if(out!=null)f.failWrite(out);throw e;}
    }}
    public JSONObject load(String id)throws Exception {synchronized(LOCK){
        AtomicFile f=new AtomicFile(path(id));return new JSONObject(new String(f.readFully(),"UTF-8"));
    }}
    public List<JSONObject> list()throws Exception{synchronized(LOCK){
        List<JSONObject> result=new ArrayList<>();File[] fs=root.listFiles((d,n)->n.endsWith(".json")||n.endsWith(".json.bak"));
        Set<String> ids=new HashSet<>();if(fs!=null)for(File f:fs){String n=f.getName();String id=n.substring(0,n.indexOf('.'));if(ids.add(id))result.add(load(id));}
        Collections.sort(result,(a,b)->Long.compare(b.optLong("updated"),a.optLong("updated")));return result;
    }}
}
