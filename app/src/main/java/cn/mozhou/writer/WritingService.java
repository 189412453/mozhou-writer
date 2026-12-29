package cn.mozhou.writer;

import android.app.*;
import android.content.*;
import android.os.*;
import org.json.*;

public final class WritingService extends Service implements Engine.Host {
    public static final String CHANGE="cn.mozhou.writer.CHANGE";
    public static volatile boolean running=false;
    public static volatile String activeId="",liveText="";
    private volatile boolean cancelled,destroyed,closing,requestActive;
    private volatile int received,thinking;
    private volatile long requestStart;
    private volatile String phase="",rootStatus="Root 辅助保活未开启",pauseReason="用户暂停";
    private volatile LiveProgress progress;
    private Thread thread;
    private Api api;
    private Store store;
    private Settings settings;
    private SharedPreferences runtime;
    private JSONObject book;
    private PowerManager.WakeLock wake;
    private long wakeUntil,taskStarted;
    private Boolean rootSetting;
    private boolean foreground;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){@Override public void run(){
        if(destroyed)return;
        if(running){holdWake();updateNotification();notifyChange(false);}
        main.postDelayed(this,1000);
    }};
    @Override public void onCreate(){
        super.onCreate();store=new Store(this);settings=new Settings(this);runtime=getSharedPreferences("runtime",0);
        progress=new LiveProgress(runtime.getString("lastId",""),runtime.getString("title",""),runtime.getString("status","待命"),runtime.getString("step","等待开始写作"),runtime.getInt("completed",0),runtime.getInt("total",0),runtime.getInt("calls",0),runtime.getInt("budget",0),runtime.getLong("tokens",0),runtime.getBoolean("reviewing",false));
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("writing","实时写作进度",NotificationManager.IMPORTANCE_LOW));
        main.post(tick);
    }
    @Override public IBinder onBind(Intent i){return null;}
    private Intent command(String action){return new Intent(this,WritingService.class).setAction(action);}
    private PendingIntent action(String name,int code){return PendingIntent.getService(this,code,command(name),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    private Notification notification(){
        LiveProgress p=progress;long elapsed=requestActive?Math.max(0,(SystemClock.elapsedRealtime()-requestStart)/1000):0;
        liveText=p.summary(phase,elapsed,received,thinking,requestActive,rootStatus);
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        String title=p.title.isEmpty()?"墨舟写作":p.title.substring(0,Math.min(50,p.title.length()));
        Notification.Builder n=new Notification.Builder(this,"writing").setSmallIcon(cn.mozhou.writer.R.drawable.ic_book).setContentTitle(title+" · "+(running?(p.reviewing?"全书复审":"正在创作"):p.status))
            .setContentText(p.step+(requestActive?" · "+elapsed+"秒 · 收到"+received+"字符":""))
            .setStyle(new Notification.BigTextStyle().bigText(liveText)).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_PROGRESS)
            .setProgress(Math.max(1,p.total),p.completed,false).setUsesChronometer(running);
        if(running)n.setWhen(taskStarted).addAction(new Notification.Action.Builder(null,"暂停",action("pause",1)).build());
        else if(!p.id.isEmpty()&&!"已完结".equals(p.status))n.addAction(new Notification.Action.Builder(null,runtime.getBoolean("single",false)?"继续一步":"继续写作",action("resume",2)).build());
        n.addAction(new Notification.Action.Builder(null,running?"停止并关闭通知":"关闭常驻通知",action("close",3)).build());
        if(Build.VERSION.SDK_INT>=31)n.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return n.build();
    }
    private void ensureForeground(){if(!foreground){startForeground(7,notification());foreground=true;}}
    private void updateNotification(){if(!destroyed&&foreground)try{getSystemService(NotificationManager.class).notify(7,notification());}catch(SecurityException ignored){}}
    private void configureRoot(boolean force){
        boolean value=settings.rootKeepAlive();if(!force&&rootSetting!=null&&rootSetting==value)return;rootSetting=value;
        rootStatus=value?"等待 SukiSU / su Root 授权…":"Root 辅助保活未开启";updateNotification();
        RootKeepAlive.apply(this,value,status->main.post(()->{rootStatus=status;if(!destroyed){updateNotification();notifyChange(false);}}));
    }
    private void finishMonitor(){
        stopForeground(STOP_FOREGROUND_REMOVE);foreground=false;getSystemService(NotificationManager.class).cancel(7);stopSelf();
    }
    private void stopTask(String reason,boolean close){
        pauseReason=reason;phase="正在暂停，等待当前请求退出";closing=close;runtime.edit().putBoolean("resume",false).commit();cancelled=true;
        if(api!=null)api.cancel();if(thread!=null)thread.interrupt();
        if(!running){if(close||!settings.persistentNotification())finishMonitor();else updateNotification();}
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        String action=intent==null?"restart":intent.getAction();
        if("close".equals(action)){settings.setPersistentNotification(false);sendBroadcast(new Intent(CHANGE).setPackage(getPackageName()).putExtra("notificationClosed",true));stopTask("用户停止并关闭通知",true);return START_NOT_STICKY;}
        ensureForeground();
        if("pause".equals(action)){stopTask("用户暂停",false);return settings.persistentNotification()?START_STICKY:START_NOT_STICKY;}
        if("monitor".equals(action)||"configure".equals(action)){
            configureRoot("configure".equals(action));updateNotification();if(!running&&!settings.persistentNotification())finishMonitor();
            return settings.persistentNotification()||running?START_STICKY:START_NOT_STICKY;
        }
        if(running)return START_STICKY;
        String id=intent!=null&&intent.hasExtra("id")?intent.getStringExtra("id"):runtime.getString("lastId","");
        boolean restore=intent==null;
        if((restore&&!runtime.getBoolean("resume",false))||id==null||!id.matches("[a-f0-9-]{36}")){
            if(!settings.persistentNotification())finishMonitor();return settings.persistentNotification()?START_STICKY:START_NOT_STICKY;
        }
        boolean single=intent!=null&&intent.hasExtra("single")?intent.getBooleanExtra("single",false):runtime.getBoolean("single",false);
        cancelled=false;closing=false;pauseReason="用户暂停";book=null;mode=new Api.Mode();running=true;activeId=id;api=new Api();phase="准备写作";taskStarted=System.currentTimeMillis();requestActive=false;
        runtime.edit().putString("lastId",id).putBoolean("single",single).putBoolean("resume",true).commit();
        configureRoot(true);holdWake();
        thread=new Thread(()->{
            try{
                book=store.load(id);book.remove("error");book.put("status","运行中");Book.log(book,restore?"系统恢复服务，从已保存阶段继续":single?"用户启动单步执行":"用户启动自动写作");checkpoint(book);
                if(FullBookReview.active(book))new FullBookReview(this,book,settings.maxTokens(),single).run();else new Engine(this,book,settings.maxTokens(),single).run();
                if(!"已完结".equals(book.optString("status")))book.put("status","已暂停");
            }catch(InterruptedException e){try{if(book!=null){book.put("status","已暂停");Book.log(book,e.getMessage()!=null&&e.getMessage().startsWith("本段已保存")?e.getMessage():pauseReason+"；已完成阶段已保存，未完成请求可能已计费。");}}catch(Exception ignored){}}
            catch(Exception e){try{if(book!=null){book.put("status","需处理").put("error",safe(e));Book.log(book,"暂停："+safe(e));}}catch(Exception ignored){}}
            finally{
                requestActive=false;phase="";runtime.edit().putBoolean("resume",false).commit();
                if(book!=null)try{checkpoint(book);}catch(Exception e){getSharedPreferences("health",0).edit().putString("error","进度保存失败，请导出已有正文并检查剩余存储空间。").commit();}
                releaseWake();main.post(()->{running=false;releaseWake();activeId="";thread=null;api=null;notifyChange(true);if(destroyed)return;
                    if(closing||!settings.persistentNotification())finishMonitor();else updateNotification();});
            }
        },"mozhou-writing");thread.start();updateNotification();notifyChange(false);return START_STICKY;
    }
    private synchronized void holdWake(){
        if(!running||destroyed)return;
        if(wake==null){wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"mozhou:writing");wake.setReferenceCounted(false);}
        long now=SystemClock.elapsedRealtime();if(!wake.isHeld()||now>=wakeUntil-60000){wake.acquire(10*60*1000L);wakeUntil=now+10*60*1000L;}
    }
    private synchronized void releaseWake(){if(wake!=null&&wake.isHeld())wake.release();}
    private String safe(Exception e){if(e instanceof JSONException)return "模型返回的数据格式不正确；当前阶段未提交。";return e.getMessage()==null?"写作意外中断，请重试。":e.getMessage();}
    @Override public boolean cancelled(){return cancelled;}
    private Api.Mode mode=new Api.Mode();
    @Override public String request(String system,String user,int max)throws Exception{
        for(int attempt=0;attempt<3;attempt++){
            if(cancelled)throw new InterruptedException();
            if(book.optInt("calls")>=book.optInt("budget"))throw new Exception("已达到本书 API 调用次数上限。请在作品设置中增加上限后继续。次数上限并非金额上限。");
            book.put("calls",book.optInt("calls")+1);requestStart=SystemClock.elapsedRealtime();received=0;thinking=0;requestActive=true;
            phase=mode.streaming?"正在连接（优先流式）":"兼容模式：等待完整响应";checkpoint(book);
            try{
                Api.Result r=api.call(settings.request(),system,user,max,mode.streaming,mode.structured,new StreamReply.Observer(){public void update(int text,int reasoning){received=text;thinking=reasoning;}public void mode(boolean actualStream){phase=actualStream?"流式接收中":"兼容模式：等待完整响应";}});
                requestActive=false;phase="正在校验本阶段输出";book.put("tokens",book.optLong("tokens")+r.tokens);checkpoint(book);return r.text;
            }catch(Api.Failure e){
                if(e.tokens>0){book.put("tokens",book.optLong("tokens")+e.tokens);checkpoint(book);}
                requestActive=false;if(!e.retryable||attempt==2)throw e;
                if(mode.adapt(e)){
                    phase="切换兼容模式后重试";Book.log(book,e.streamOverflow?"流式协议数据超过接收边界，自动切换完整响应模式重试；可能再次计费，计入调用上限。":"模型不支持当前响应参数，切换兼容模式重试；计入调用上限。");checkpoint(book);continue;}
                int delay=attempt==0?3:9;phase=delay+"秒后重试";
                Book.log(book,e.getMessage()+" 将于 "+delay+" 秒后重试；重试计入调用上限。");checkpoint(book);Thread.sleep(delay*1000L);
            }finally{requestActive=false;}
        }
        throw new Exception("请求失败");
    }
    @Override public void checkpoint(JSONObject b)throws Exception{
        store.save(b);
        boolean review=FullBookReview.active(b);LiveProgress p=new LiveProgress(b.optString("id"),b.optString("title"),b.optString("status"),b.optString("step"),review?FullBookReview.workDone(b):Book.completed(b),review?b.optInt("count")*2:b.optInt("count"),b.optInt("calls"),b.optInt("budget"),b.optLong("tokens"),review);progress=p;
        runtime.edit().putString("title",p.title).putString("status",p.status).putString("step",p.step).putInt("completed",p.completed).putInt("total",p.total).putInt("calls",p.calls).putInt("budget",p.budget).putLong("tokens",p.tokens).putBoolean("reviewing",p.reviewing).apply();
        main.post(()->{updateNotification();notifyChange(false);});
    }
    private void notifyChange(boolean refresh){sendBroadcast(new Intent(CHANGE).setPackage(getPackageName()).putExtra("refresh",refresh));}
    @Override public void onTimeout(int startId,int fgsType){stopTask("系统要求停止后台服务",true);}
    @Override public void onDestroy(){destroyed=true;cancelled=true;runtime.edit().putBoolean("resume",false).commit();if(api!=null)api.cancel();if(thread!=null)thread.interrupt();main.removeCallbacks(tick);releaseWake();running=false;activeId="";super.onDestroy();}
}
