package cn.mozhou.writer;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Updater {
    private final Activity a;private final Handler main=new Handler(Looper.getMainLooper());
    private static final AtomicBoolean busy=new AtomicBoolean();
    public Updater(Activity a){this.a=a;}
    private void ui(Runnable r){main.post(()->{if(!a.isFinishing()&&!a.isDestroyed())r.run();});}
    private void info(String text){ui(()->new AlertDialog.Builder(a).setTitle("应用更新").setMessage(text).setPositiveButton("知道了",null).show());}
    private static HttpsURLConnection open(String value)throws Exception{
        cn.mozhou.writer.Settings.https(value);URL u=new URL(value);
        for(int n=0;n<6;n++){
            HttpsURLConnection c=(HttpsURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(20000);c.setReadTimeout(45000);c.setRequestProperty("Accept","application/octet-stream");
            int code=c.getResponseCode();if(code>=300&&code<400){String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new Exception("更新服务器返回空跳转。");u=new URL(u,location);cn.mozhou.writer.Settings.https(u.toString());continue;}
            if(code!=200){c.disconnect();throw new Exception(code==404?"尚未发布更新文件（HTTP 404）。":"更新服务器请求失败（HTTP "+code+"）。");}return c;
        }throw new Exception("更新服务器跳转过多。");
    }
    public void check(){
        if(!busy.compareAndSet(false,true)){info("正在检查或下载更新，请稍候。");return;}
        android.widget.Toast.makeText(a,"正在联网检查更新…",android.widget.Toast.LENGTH_SHORT).show();
        new Thread(()->{
            try{
                String address=new cn.mozhou.writer.Settings(a).update();if(address.isEmpty())throw new Exception("尚未配置更新地址，请先在设置中填写 update.json 的 HTTPS 地址。");
                HttpsURLConnection c=open(address);String raw;try{raw=Api.read(c.getInputStream(),65536);}finally{c.disconnect();}
                JSONObject j=new JSONObject(raw);if(!a.getPackageName().equals(j.getString("packageName")))throw new Exception("更新配置的应用包名不匹配。");
                int version=j.getInt("versionCode");String name=j.getString("versionName");if(version<1||name.isEmpty())throw new Exception("更新版本配置无效。");
                long current=a.getPackageManager().getPackageInfo(a.getPackageName(),0).getLongVersionCode();
                if(version<=current){info("当前已是最新版本（"+a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName+"）。");return;}
                String url=j.getString("apkUrl"),hash=j.getString("sha256").toLowerCase(Locale.ROOT);cn.mozhou.writer.Settings.https(url);
                if(!hash.matches("[a-f0-9]{64}"))throw new Exception("更新配置缺少有效的 SHA-256 校验值。");
                ui(()->new AlertDialog.Builder(a).setTitle("发现新版本 "+name).setMessage(j.optString("changelog","有新版本可用。")+"\n\n下载后将核对文件完整性与应用签名，再打开系统安装界面。")
                  .setNegativeButton("稍后",null).setPositiveButton("下载更新",(d,w)->download(url,hash,version)).show());
            }catch(Exception e){info("检查更新失败："+(e instanceof JSONException?"更新配置格式无效。":e.getMessage())+"\n不会将检查失败显示为已是最新版。");}
            finally{busy.set(false);}
        },"mozhou-update-check").start();
    }
    private void download(String url,String expected,long version){
        if(!busy.compareAndSet(false,true)){info("已有更新任务正在进行。");return;}
        android.widget.Toast.makeText(a,"正在下载，请保持应用打开…",android.widget.Toast.LENGTH_LONG).show();
        new Thread(()->{
            File f=new File(a.getCacheDir(),"update.apk");
            try{
                HttpsURLConnection c=open(url);MessageDigest digest=MessageDigest.getInstance("SHA-256");
                try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(f)){
                    byte[] buf=new byte[32768];int n;long size=0;while((n=in.read(buf))!=-1){size+=n;if(size>150*1024*1024)throw new Exception("安装包超出150MB上限。");digest.update(buf,0,n);out.write(buf,0,n);}out.getFD().sync();
                }finally{c.disconnect();}
                StringBuilder actual=new StringBuilder();for(byte b:digest.digest())actual.append(String.format(Locale.ROOT,"%02x",b&255));
                if(!expected.equals(actual.toString()))throw new Exception("安装包校验不一致，已拒绝安装。");
                verify(f,version);ui(()->install(f));
            }catch(Exception e){f.delete();info("更新下载失败："+e.getMessage());}
            finally{busy.set(false);}
        },"mozhou-update-download").start();
    }
    @SuppressWarnings("deprecation") private void verify(File f,long version)throws Exception{
        PackageManager pm=a.getPackageManager();PackageInfo next=pm.getPackageArchiveInfo(f.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo now=pm.getPackageInfo(a.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
        if(next==null||!a.getPackageName().equals(next.packageName)||next.getLongVersionCode()!=version||version<=now.getLongVersionCode())throw new Exception("安装包包名或版本不匹配。");
        if(next.signingInfo==null||now.signingInfo==null)throw new Exception("无法读取安装包签名。");
        android.content.pm.Signature[] ns=next.signingInfo.getApkContentsSigners(), os=now.signingInfo.getApkContentsSigners();
        if(ns.length!=os.length||ns.length==0)throw new Exception("应用签名不匹配。");
        Set<String> n=new HashSet<>(),o=new HashSet<>();for(android.content.pm.Signature s:ns)n.add(s.toCharsString());for(android.content.pm.Signature s:os)o.add(s.toCharsString());if(!n.equals(o))throw new Exception("应用签名不匹配，已拒绝安装。");
    }
    private void install(File f){
        try{
            if(!a.getPackageManager().canRequestPackageInstalls()){
                new AlertDialog.Builder(a).setTitle("允许安装应用更新").setMessage("需要在系统设置中允许墨舟写作安装应用。开启后返回，点击“安装已下载更新”。")
                  .setNegativeButton("稍后",null).setPositiveButton("打开系统设置",(d,w)->a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())))).show();return;
            }
            Uri uri=Uri.parse("content://"+a.getPackageName()+".updates/update.apk");Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);a.startActivity(i);
        }catch(Exception e){info("无法打开系统安装器："+e.getMessage());}
    }
    public void installDownloaded(){
        new Thread(()->{try{File f=new File(a.getCacheDir(),"update.apk");if(!f.exists())throw new Exception("没有已下载的更新，请先检查更新。");
            PackageInfo p=a.getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(),0);if(p==null)throw new Exception("安装包无法读取。");verify(f,p.getLongVersionCode());ui(()->install(f));
        }catch(Exception e){info(e.getMessage());}},"mozhou-install").start();
    }
}
