package cn.mozhou.writer;

import android.app.*;
import android.content.*;
import android.os.*;
import org.json.*;

public final class WritingService extends Service implements Engine.Host {
    public static final String CHANGE="cn.mozhou.writer.CHANGE";
    public static volatile boolean running=false;
    public static volatile String activeId="";
    private volatile boolean cancelled;
    private Thread thread;
    private Api api;
    private Store store;
    private Settings settings;
    private JSONObject book;
    private PowerManager.WakeLock wake;
    private final Handler main=new Handler(Looper.getMainLooper());
    @Override public void onCreate(){super.onCreate();store=new Store(this);settings=new Settings(this);getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("writing","小说写作进度",NotificationManager.IMPORTANCE_LOW));}
    @Override public IBinder onBind(Intent i){return null;}
    private Notification notification(String text){
        Intent open=new Intent(this,MainActivity.class);PendingIntent go=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent pause=PendingIntent.getService(this,1,new Intent(this,WritingService.class).setAction("pause"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"writing").setSmallIcon(cn.mozhou.writer.R.drawable.ic_book).setContentTitle("墨舟写作 · 正在创作")
          .setContentText(text).setContentIntent(go).setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null,"暂停",pause).build()).build();
    }
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(i!=null&&"pause".equals(i.getAction())){cancelled=true;if(api!=null)api.cancel();if(thread!=null)thread.interrupt();if(!running)stopSelf();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        startForeground(7,notification("准备写作"));
        String id=i==null?null:i.getStringExtra("id");boolean single=i!=null&&i.getBooleanExtra("single",false);
        cancelled=false;running=true;activeId=id==null?"":id;api=new Api();
        wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"mozhou:writing");wake.setReferenceCounted(false);wake.acquire(15*60*1000L);
        thread=new Thread(()->{
            try{
                book=store.load(id);book.remove("error");Book.log(book,single?"用户启动单步执行":"用户启动自动写作");
                new Engine(this,book,settings.maxTokens(),single).run();
                if(!"已完结".equals(book.optString("status")))book.put("status","已暂停");
            }catch(InterruptedException e){try{if(book!=null){book.put("status","已暂停");Book.log(book,"用户暂停；已完成阶段已保存，未完成请求可能已计费。");}}catch(Exception ignored){}}
            catch(Exception e){try{if(book!=null){book.put("status","需处理");book.put("error",safe(e));Book.log(book,"暂停："+safe(e));}}catch(Exception ignored){}}
            finally{
                if(book!=null)try{store.save(book);}catch(Exception e){getSharedPreferences("health",0).edit().putString("error","进度保存失败，请立即导出已有正文并检查剩余存储空间。").commit();}
                if(wake!=null&&wake.isHeld())wake.release();
                main.post(()->{running=false;activeId="";notifyChange();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();});
            }
        },"mozhou-writing");thread.start();notifyChange();return START_NOT_STICKY;
    }
    private String safe(Exception e){if(e instanceof JSONException)return "模型返回的数据格式不正确；可重试当前阶段或更换模型。";String m=e.getMessage();return m==null?"写作意外中断，请重试。":m;}
    @Override public boolean cancelled(){return cancelled;}
    @Override public String request(String system,String user,int max)throws Exception{
        for(int attempt=0;attempt<3;attempt++){
            if(cancelled)throw new InterruptedException();
            if(book.optInt("calls")>=book.optInt("budget"))throw new Exception("已达到本书 API 调用次数上限。请在作品设置中增加上限后继续。次数上限并非金额上限。");
            book.put("calls",book.optInt("calls")+1);checkpoint(book);
            try{
                Api.Result r=api.call(settings,system,user,max);book.put("tokens",book.optLong("tokens")+r.tokens);checkpoint(book);return r.text;
            }catch(Api.Failure e){
                if(!e.retryable||attempt==2)throw e;
                Book.log(book,e.getMessage()+" 将于 "+(attempt==0?3:9)+" 秒后重试；重试计入调用上限。");checkpoint(book);Thread.sleep(attempt==0?3000:9000);
            }
        }
        throw new Exception("请求失败");
    }
    @Override public void checkpoint(JSONObject b)throws Exception {
        store.save(b);if(wake!=null){if(wake.isHeld())wake.release();wake.acquire(15*60*1000L);}
        String step=b.optString("step");main.post(()->getSystemService(NotificationManager.class).notify(7,notification(step)));notifyChange();
    }
    private void notifyChange(){sendBroadcast(new Intent(CHANGE).setPackage(getPackageName()));}
    @Override public void onDestroy(){cancelled=true;if(api!=null)api.cancel();if(thread!=null&&thread.isAlive())thread.interrupt();if(wake!=null&&wake.isHeld())wake.release();super.onDestroy();}
}
