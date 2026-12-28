package cn.mozhou.writer;

import android.content.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Optional, per-app power exemptions only. No module, daemon or system-wide changes. */
public final class RootKeepAlive {
    private static final Object LOCK=new Object();
    public static void apply(Context context,boolean enable,Consumer<String> callback){
        final Context app=context.getApplicationContext();final SharedPreferences p=app.getSharedPreferences("root-state",0);
        new Thread(()->{synchronized(LOCK){
            String status;Process process=null;
            try{
                boolean owned=p.getBoolean("ownedWhitelist",false);
                if(!enable&&!owned){status="Root 辅助保活未开启";}
                else{
                    String script=RootPowerScript.build(app.getPackageName(),enable);
                    process=new ProcessBuilder("su","-c",script).redirectErrorStream(true).start();
                    if(!process.waitFor(40,TimeUnit.SECONDS)){process.destroyForcibly();throw new Exception();}
                    String result=Api.read(process.getInputStream(),8192);
                    if(process.exitValue()!=0)throw new Exception();
                    if(enable&&result.contains("ROOT_OK")){
                        if(result.contains("ADDED"))p.edit().putBoolean("ownedWhitelist",true).commit();
                        status=result.contains("ACTIVE_OK")?"Root 已授权 · 电池白名单及活跃状态已配置":"Root 已授权 · 电池白名单已配置";
                    }else if(!enable&&result.contains("REMOVED")){p.edit().putBoolean("ownedWhitelist",false).commit();status="Root 辅助保活已关闭，已撤销本应用添加的白名单";}
                    else throw new Exception();
                }
            }catch(Exception e){status=enable?"Root 未授权或配置失败；普通前台保活仍可用":"Root 开关已关闭；本应用添加的白名单需恢复 Root 后移除";}
            finally{if(process!=null)process.destroy();}
            p.edit().putString("status",status).apply();callback.accept(status);
        }},"mozhou-root").start();
    }
    public static String status(Context c){return c.getSharedPreferences("root-state",0).getString("status","Root 辅助保活未开启");}
    private RootKeepAlive(){}
}
