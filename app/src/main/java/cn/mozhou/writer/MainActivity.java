package cn.mozhou.writer;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int BG=0xFFF6F7F0, INK=0xFF23392F, GREEN=0xFF356954, MUTED=0xFF6C7D70, CARD=0xFFE9EFE4;
    private LinearLayout shell,body,nav;
    private ScrollView scroll;
    private Store store;private Settings settings;
    private String tab="作品";private String page="";
    private TextView live,rootInfo;
    private java.util.function.Supplier<String[]> settingsFields;
    private String[] savedSettingsFields;
    private EditText settingsKeyInput;
    private CheckBox persistentInput;
    private BillingStore billing;private TextView balanceInfo,balanceStatus,balanceIdentity;private EditText billingAk,billingSk,billingExpected;
    private final Handler feeHandler=new Handler();private BalanceClient balanceClient;private int feeEpoch;private boolean feesBusy,foreground;
    private final Runnable feeTick=new Runnable(){public void run(){if(foreground&&"fees".equals(page)){refreshBalance(false);feeHandler.postDelayed(this,60000);}}};
    private int chapterIndex=-1,chapterPage;private String catalogBook="";
    private boolean received;private volatile boolean testing;
    private String pendingExport;private String epubBookId;private String epubCoverUri;private String originalTargetId;
    private volatile JSONObject referenceDraft,originalDraft;private TextView referenceInfo,originalInfo;private static volatile boolean importing;
    private JSONObject selected()throws Exception {String id=settings.selected();if(id.isEmpty())throw new Exception("请先选择或创建一部作品。");return store.load(id);}
    private final BroadcastReceiver receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){
        if(i.getBooleanExtra("referenceImported",false)&&"new".equals(page))try{boolean original=i.getBooleanExtra("original",false);JSONObject draft=new JSONObject(Api.read(new FileInputStream(new File(getFilesDir(),original?"reference-original-draft.json":"reference-draft.json")),24*1024*1024));if(original){originalDraft=draft;if(originalInfo!=null)originalInfo.setText(originalLabel());}else{referenceDraft=draft;if(referenceInfo!=null)referenceInfo.setText(referenceLabel());}}catch(Exception ignored){}
        if(rootInfo!=null)rootInfo.setText(RootKeepAlive.status(MainActivity.this));
        if(i.getBooleanExtra("notificationClosed",false)&&persistentInput!=null){persistentInput.setChecked(false);if(savedSettingsFields!=null&&savedSettingsFields.length>5)savedSettingsFields[5]="false";}
        if(live!=null){try{if(WritingService.running&&WritingService.activeId.equals(settings.selected())&&!WritingService.liveText.isEmpty())live.setText(WritingService.liveText);else live.setText(status(selected()));}catch(Exception ignored){}}
        if(i.getBooleanExtra("refresh",false)&&!WritingService.running&&page.isEmpty()&&"工作台".equals(tab))show();
    }};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);store=new Store(this);settings=new Settings(this);billing=new BillingStore(this);
        if(state!=null){tab=state.getString("tab","作品");originalTargetId=state.getString("originalTargetId");pendingExport=state.getString("pendingExport");epubBookId=state.getString("epubBookId");epubCoverUri=state.getString("epubCoverUri");chapterPage=state.getInt("chapterPage",0);catalogBook=state.getString("catalogBook","");}
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        IntentFilter f=new IntentFilter(WritingService.CHANGE);if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,f);received=true;
        String restore=state==null?"":state.getString("page","");chapterIndex=state==null?-1:state.getInt("chapterIndex",-1);
        if("new".equals(restore))newBook();else if("edit".equals(restore)&&chapterIndex>=0)editChapter(chapterIndex);else if("chapter".equals(restore)&&chapterIndex>=0)chapter(chapterIndex);else if("details".equals(restore))details();else show();String warning=getSharedPreferences("health",0).getString("error","");if(!warning.isEmpty())alert("存储提醒",warning);startMonitor(true);if(epubCoverUri!=null&&epubBookId!=null)new Handler().post(()->previewEpubCover(Uri.parse(epubCoverUri)));
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("tab",tab);if(originalTargetId!=null)b.putString("originalTargetId",originalTargetId);b.putString("page",page);b.putInt("chapterIndex",chapterIndex);b.putInt("chapterPage",chapterPage);b.putString("catalogBook",catalogBook);if(pendingExport!=null)b.putString("pendingExport",pendingExport);if(epubBookId!=null)b.putString("epubBookId",epubBookId);if(epubCoverUri!=null)b.putString("epubCoverUri",epubCoverUri);}
    @Override public void onDestroy(){stopFees();if(received)unregisterReceiver(receiver);super.onDestroy();}
    private int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    private GradientDrawable bg(int color,int radius,boolean border){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(border)d.setStroke(dp(1),0xFFCED8C7);return d;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(LinearLayout parent,String value,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(4),1.05f);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(10);parent.addView(t,p);return t;}
    private void label(String s){text(body,s,15,MUTED,false);}
    private LinearLayout card(){LinearLayout l=column();l.setPadding(dp(18),dp(18),dp(18),dp(14));l.setBackground(bg(CARD,18,true));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(16);body.addView(l,p);return l;}
    private Button button(LinearLayout parent,String value,boolean primary,Runnable action){
        Button b=new Button(this);b.setText(value);b.setTextSize(15);b.setAllCaps(false);b.setMinHeight(dp(48));b.setTextColor(primary?Color.WHITE:GREEN);
        b.setBackgroundTintList(ColorStateList.valueOf(primary?GREEN:0xFFDDE7D8));b.setPadding(dp(12),dp(8),dp(12),dp(8));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(4);p.bottomMargin=dp(6);parent.addView(b,p);b.setOnClickListener(v->{try{action.run();}catch(Exception e){error(e);}});return b;
    }
    private EditText field(LinearLayout parent,String label,String value,String hint,boolean multiline,boolean numeric){
        text(parent,label,14,INK,true);EditText e=new EditText(this);e.setId(0x01000000|(label.hashCode()&0x00FFFFFF));e.setTextSize(16);e.setTextColor(INK);e.setHintTextColor(MUTED);e.setHint(hint);e.setText(value);
        e.setInputType(numeric?InputType.TYPE_CLASS_NUMBER:InputType.TYPE_CLASS_TEXT|(multiline?InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES:InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));
        e.setSingleLine(!multiline);e.setGravity(Gravity.TOP);if(multiline){e.setMinLines(4);e.setMaxLines(10);}e.setPadding(dp(12),dp(12),dp(12),dp(12));e.setBackground(bg(Color.WHITE,10,true));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(18);parent.addView(e,p);return e;
    }
    private String value(EditText e){return e.getText().toString().trim();}
    private int number(EditText e,int min,int max)throws Exception{try{int n=Integer.parseInt(value(e));if(n>=min&&n<=max)return n;}catch(Exception ignored){}throw new Exception("数值需在 "+min+"—"+max+" 之间。");}
    private void error(Exception e){alert("需要处理",e instanceof JSONException?"作品或模型返回的数据格式不正确。请保留备份后重试。":e.getMessage()==null?"操作未完成。":e.getMessage());}
    private void alert(String title,String msg){new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("知道了",null).show();}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private boolean idle(){if(WritingService.running){toast("请先暂停写作，等待当前任务结束。");return false;}return true;}
    private void go(String t){tab=t;page="";show();}
    private boolean hasUnsavedInput(){
        if("fees".equals(page))return billingAk!=null&&(!value(billingAk).isEmpty()||!value(billingSk).isEmpty()||(billingExpected!=null&&!value(billingExpected).equals(billing.expectedAccount())));
        if("config".equals(page))return settingsFields!=null&&(!Arrays.equals(savedSettingsFields,settingsFields.get())||(settingsKeyInput!=null&&!value(settingsKeyInput).isEmpty()));
        return "new".equals(page)||"edit".equals(page);
    }
    private void settingsSaved(){if(settingsFields!=null)savedSettingsFields=settingsFields.get();}
    private void frame(String title,String eyebrow){
        stopFees();
        balanceInfo=null;balanceStatus=null;balanceIdentity=null;billingAk=null;billingSk=null;billingExpected=null;
        settingsFields=null;savedSettingsFields=null;settingsKeyInput=null;rootInfo=null;persistentInput=null;
        live=null;shell=column();shell.setBackgroundColor(BG);setContentView(shell);
        shell.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets edge=Build.VERSION.SDK_INT>=30?insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()):null;
            int top=edge==null?insets.getSystemWindowInsetTop():edge.top,bottom=edge==null?insets.getSystemWindowInsetBottom():edge.bottom;
            if(Build.VERSION.SDK_INT>=30&&insets.isVisible(WindowInsets.Type.ime()))bottom=Math.max(bottom,insets.getInsets(WindowInsets.Type.ime()).bottom);
            v.setPadding(0,top,0,bottom);return insets;});
        LinearLayout header=column();header.setPadding(dp(22),dp(18),dp(22),dp(2));shell.addView(header);
        text(header,eyebrow,11,GREEN,true).setLetterSpacing(.13f);text(header,title,28,INK,true);
        scroll=new ScrollView(this);scroll.setFillViewport(true);shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=column();body.setPadding(dp(20),dp(12),dp(20),dp(28));scroll.addView(body);
        nav=new LinearLayout(this);nav.setPadding(dp(6),dp(8),dp(6),dp(6));nav.setBackgroundColor(0xFFEDF2E8);shell.addView(nav);
        for(String name:new String[]{"作品","工作台","费用","说明","设置"}){
            TextView t=new TextView(this);t.setText(name);t.setTextSize(15);t.setGravity(Gravity.CENTER);t.setPadding(0,dp(12),0,dp(12));t.setTextColor(name.equals(tab)?GREEN:MUTED);if(name.equals(tab))t.setTypeface(null,Typeface.BOLD);
            nav.addView(t,new LinearLayout.LayoutParams(0,-2,1));t.setOnClickListener(v->{
                if(name.equals(tab)&&(page.isEmpty()||"config".equals(page)||"fees".equals(page)))return;
                if(hasUnsavedInput())new AlertDialog.Builder(this).setTitle("离开编辑页？").setMessage("尚未保存的输入会丢失，请先保存。")
                .setNegativeButton("继续编辑",null).setPositiveButton("离开",(d,w)->go(name)).show();else go(name);});
        }
    }
    private void show(){page="";try{switch(tab){case "工作台":workspace();break;case "设置":settingsPage();break;case "费用":fees();break;case "说明":guide();break;default:books();}}catch(Exception e){frame("墨舟写作","MOZHOU / WRITE A WORLD");label(e.getMessage());button(body,"回到作品",false,()->go("作品"));}}
    private void books()throws Exception{
        frame("让故事，一直往前。","MOZHOU / YOUR WRITING DESK");
        label("从一个念头，到一本完整的小说。\n由你定方向，让 AI 逐章写作、检查与修订。");
        button(body,"＋  开始新作品",true,()->{if(idle())newBook();});
        List<JSONObject> all=store.list();if(all.isEmpty()){
            LinearLayout c=card();text(c,"第一本故事，从这里开始",21,INK,true);text(c,"先在「设置」填写 API Key 和模型 ID，再写下题材、人物、冲突与想要的结局。",15,MUTED,false);
            button(c,"配置豆包 API",false,()->go("设置"));
        }
        for(JSONObject b:all){LinearLayout c=card();text(c,b.optString("title"),21,INK,true);
            text(c,Book.completed(b)+" / "+b.optInt("count")+" 章  ·  "+Book.chars(b)+" 字  ·  "+displayStatus(b),13,MUTED,false);
            String p=b.optString("premise");text(c,p.length()>95?p.substring(0,95)+"…":p,15,INK,false);
            button(c,"打开作品",false,()->{settings.select(b.optString("id"));go("工作台");});}
        button(body,"导入作品备份（JSON）",false,()->{if(idle()){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,102);}});
    }
    private String displayStatus(JSONObject b){String s=b.optString("status");return "运行中".equals(s)&&!WritingService.running?"已中断，可继续":s;}
    private String status(JSONObject b){return displayStatus(b)+"\n"+b.optString("step")+"\n完成 "+Book.completed(b)+" / "+b.optInt("count")+" 章 · "+Book.chars(b)+" 字\n已用 API 调用 "+b.optInt("calls")+" / "+b.optInt("budget")+" 次 · 已回报 Token "+b.optLong("tokens");}
    private void newBook(){
        page="new";frame("开始新作品","A NEW STORY / 01");
        if(referenceDraft==null)try{File f=new File(getFilesDir(),"reference-draft.json");if(f.exists())referenceDraft=new JSONObject(Api.read(new FileInputStream(f),24*1024*1024));}catch(Exception e){label("未恢复上次参考书，请重新导入。");}
        if(originalDraft==null)try{File f=new File(getFilesDir(),"reference-original-draft.json");if(f.exists())originalDraft=new JSONObject(Api.read(new FileInputStream(f),24*1024*1024));}catch(Exception e){label("未恢复上次原作，请重新导入。");}
        LinearLayout originalCard=card();text(originalCard,"原作（可选，TXT / EPUB）",19,INK,true);originalInfo=text(originalCard,originalLabel(),14,MUTED,false);
        button(originalCard,"导入 / 更换原作",false,()->{if(!importing&&idle())startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),106);});
        button(originalCard,"移除原作",false,()->{if(importing){toast("请等待导入完成。");return;}originalDraft=null;new File(getFilesDir(),"reference-original-draft.json").delete();originalInfo.setText(originalLabel());});
        LinearLayout referenceCard=card();text(referenceCard,"参考同人文 / 参考书（可单独导入）",19,INK,true);
        referenceInfo=text(referenceCard,referenceLabel(),14,MUTED,false);
        button(referenceCard,"导入 / 更换参考书（TXT / EPUB）",false,()->{if(!importing&&idle()){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,103);}});
        button(referenceCard,"移除参考书",false,()->{if(importing){toast("请等待导入完成。");return;}referenceDraft=null;new File(getFilesDir(),"reference-draft.json").delete();referenceInfo.setText(referenceLabel());});
        EditText referenceFocus=field(body,"希望借鉴哪些方面？","剧情结构、题材氛围、人物关系、叙述视角、节奏与对话习惯；说明想保留哪些原作元素，具体章节重新创作，不照抄段落或台词。","例如：保留轻松的修仙氛围，改成女主经营宗门。",true,false);
        label("支持 UTF-8 / GB18030 TXT 和无加密 EPUB，最大16 MB、300万字。可只导入参考同人文，也可另加原作。导入仅在本机读取；启动后分别逐段发送两份全文分析剧情、人物与时代证据，再进行来源对照，另计API费用。每段摘要与检索都有容量限制，不能保证全部情节理解无误。作品JSON备份会包含原作与参考同人文全文、剧情及原句分析。新书借鉴题材、节奏等特点，重新设计人物、事件和设定。");
        EditText premise=field(body,"你想写一个怎样的故事？","","题材、主角、主要冲突、时代背景、想要的结局……越具体越好。",true,false);
        EditText style=field(body,"文风与避雷要求","自然、清楚的中文；用动作和对话呈现人物；减少空泛议论、机械排比和重复套话。","可以补充叙述视角、节奏、对话习惯、不要出现的设定。",true,false);
        EditText count=field(body,"总章节数（1—300）","20","20",false,true);
        EditText words=field(body,"每章目标字数（500—5000，实际会浮动）","2000","2000",false,true);
        EditText budget=field(body,"API 调用次数上限（包含重试，不是金额上限）","200","200",false,true);
        label("通常每章需要 5 次请求；审校有问题会自动修复、必要时重写，最多 13 次（另计网络和格式重试）。达到修复上限会保留检查提醒并继续，不要求人工确认。另有设定、大纲与完结检查，所有调用仍受本书上限限制。小说与设定会发送给你配置的 API 服务。");
        button(body,"创建作品",true,()->{try{
            if(value(premise).length()<10)throw new Exception("请至少写10个字，说明小说的主要要求。");
            int n=number(count,1,300),w=number(words,500,5000),budgetValue=number(budget,5,10000);
            if(importing)throw new Exception("参考书正在导入，请稍候。");
            JSONObject b=Book.create(value(premise),value(style),n,w,budgetValue);
            if(referenceDraft!=null){ReferenceBook.validate(referenceDraft);b.put("reference",referenceDraft);}
            if(originalDraft!=null){ReferenceBook.validate(originalDraft);b.put("referenceOriginal",originalDraft);}
            if(referenceDraft!=null||originalDraft!=null){int needed=ReferenceAnalysis.remaining(b);if(budgetValue<needed+8)throw new Exception("当前资料分析约需 "+needed+" 次调用，请提高调用上限，并为正文生成保留足够次数。");b.put("referenceFocus",value(referenceFocus)).put("step","等待分析原作与参考资料");}
            store.save(b);referenceDraft=null;originalDraft=null;new File(getFilesDir(),"reference-original-draft.json").delete();new File(getFilesDir(),"reference-draft.json").delete();settings.select(b.getString("id"));go("工作台");
        }catch(Exception e){error(e);}});
        button(body,"返回作品",false,()->go("作品"));
    }
    private void workspace()throws Exception{
        JSONObject b=selected();frame(b.optString("title"),"STORY IN PROGRESS / WORKSPACE");
        LinearLayout c=card();live=text(c,status(b),16,INK,true);
        ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(FullBookReview.active(b)?b.optInt("count")*2:b.optInt("count"));progress.setProgress(FullBookReview.active(b)?FullBookReview.workDone(b):Book.completed(b));progress.setProgressTintList(ColorStateList.valueOf(GREEN));c.addView(progress,new LinearLayout.LayoutParams(-1,dp(12)));
        if(b.has("error"))text(c,b.optString("error"),14,0xFF9A4A33,false);
        if(b.has("auditWarning"))text(c,b.optString("auditWarning"),14,0xFF9A4A33,false);
        if(Book.reviewLimitations(b)>0)text(c,Book.reviewNote(b),14,0xFF9A4A33,false);
        if(ChapterMemory.excerpts(b)>0)text(c,ChapterMemory.note(b),14,0xFF9A4A33,false);
        if(Book.warnings(b)>0)text(c,Book.warnings(b)+" 章已自动完成并保留检查提醒，可在章节记录中查看，不影响继续写作。",14,0xFF9A4A33,false);
        if(WritingService.running){button(c,"暂停写作",true,()->{startService(new Intent(this,WritingService.class).setAction("pause"));toast("正在暂停，已完成阶段会保留。");});}
        else if(!"已完结".equals(b.optString("status"))&&!b.optBoolean("referenceAnalysisOnly")){
            if(!FullBookReview.active(b)){button(c,"自动写到全书结束",true,()->start(false));button(c,"只执行下一步",false,()->start(true));}
        }
        if(Book.completed(b)==b.optInt("count")||b.has("fullReview")){
            LinearLayout full=card();text(full,"完结后全书复审",20,INK,true);text(full,FullBookReview.progress(b),15,INK,false);
            label("两遍逐章读取实际正文并核对跨章原句。自动修改只限有依据的小范围补丁，独立验证通过后应用；不能保证零漏洞。原稿与修改记录保留。");
            if(!WritingService.running){if(FullBookReview.active(b)){button(full,"继续全书复审",true,()->startFullReview(false));button(full,"只复审下一步",false,()->startFullReview(true));}
                else if(Book.completed(b)==b.optInt("count")&&!b.optBoolean("referenceAnalysisOnly"))button(full,b.has("fullReview")?"新一轮全书复审":"开始全书复审",true,()->prepareFullReview());}
            if(b.has("fullReview")){button(full,"查看全书复审报告与修改记录",false,()->{try{alert("全书复审记录",FullBookReview.report(selected()));}catch(Exception e){error(e);}});
                if(!WritingService.running)button(full,"结束本轮并恢复复审前原稿",false,()->restoreFullReview());}
        }
        if(b.has("reference")||b.has("referenceOriginal")){LinearLayout rc=card();for(String key:new String[]{"referenceOriginal","reference"}){JSONObject ref=b.optJSONObject(key);if(ref==null)continue;text(rc,(key.equals("referenceOriginal")?"原作 · ":"参考同人文/参考书 · ")+ref.optString("name"),18,INK,true);text(rc,"已分析 "+ref.getJSONArray("notes").length()+" / "+ref.getJSONArray("chunks").length()+" 段 · "+(ref.optInt("analysisVersion")==2?"逐段剧情与原句证据":"旧版累计摘要，缺少剧情证据索引")+" · "+(ref.optString("profile").isEmpty()?"待完成":"指南已保存"),14,MUTED,false);}
            button(rc,"查看资料剧情、时代证据与原作对照",false,()->referenceReports());
            if(!WritingService.running&&!b.has("referenceOriginal"))button(rc,"为此作品添加原作（可选）",false,()->addOriginal());
            if(b.optBoolean("referenceAnalysisOnly"))text(rc,referenceConsent(b),14,MUTED,false);
            if(!WritingService.running){if(b.optBoolean("referenceAnalysisOnly")){button(rc,"继续资料分析（保留已写正文）",true,()->continueReference());}else button(rc,"重新分析导入资料（保留已写正文）",false,()->restartReference());}}
        button(body,"作品要求与设定",false,()->details());
        button(body,"调整本书调用上限",false,()->budget());
        button(body,"实时费用中心 / 账户余额",false,()->go("费用"));
        button(body,"导出正文 / 备份作品",false,()->exports());
        JSONArray cs=b.getJSONArray("chapters");int total=b.optInt("count");
        if(!catalogBook.equals(b.optString("id"))){catalogBook=b.optString("id");chapterPage=ChapterCatalog.page(Book.completed(b)+1,total);}
        chapterPage=Math.max(0,Math.min(ChapterCatalog.pages(total)-1,chapterPage));
        text(body,"全部 "+total+" 章 · 已规划 "+cs.length()+" · 已完成 "+Book.completed(b),20,INK,true);
        label("章节按每批最多10章逐步规划；尚未规划的目录位置不代表正文已经生成。");
        LinearLayout catalog=card();text(catalog,"目录第 "+(chapterPage+1)+" / "+ChapterCatalog.pages(total)+" 页",16,INK,true);
        EditText jump=field(catalog,"跳转到章节","","1—"+total,false,true);
        button(catalog,"跳转",false,()->{try{chapterPage=ChapterCatalog.page(number(jump,1,total),total);show();}catch(Exception e){error(e);}});
        button(catalog,"定位当前进度",false,()->{chapterPage=ChapterCatalog.page(Book.completed(b)+1,total);show();});
        button(catalog,"刷新本页目录",false,()->show());
        if(chapterPage>0)button(catalog,"上一页",false,()->{chapterPage--;show();});
        if(chapterPage+1<ChapterCatalog.pages(total))button(catalog,"下一页",false,()->{chapterPage++;show();});
        for(int i=ChapterCatalog.start(chapterPage,total);i<ChapterCatalog.end(chapterPage,total);i++){
            final int index=i;JSONObject chapter=cs.optJSONObject(i);LinearLayout card=card();
            text(card,"第"+(i+1)+"章  "+(chapter==null?"待规划":chapter.optString("title")),17,INK,true);
            text(card,ChapterCatalog.state(b,i),13,MUTED,false);
            if(chapter!=null)button(card,"阅读与检查记录",false,()->chapter(index));
        }
        if(!b.optString("audit").isEmpty()){LinearLayout report=card();text(report,b.has("fullReview")?"生成阶段的完结报告（非本次全书复审）":"完结检查报告",20,INK,true);text(report,b.optString("audit"),15,INK,false).setTextIsSelectable(true);}
        JSONArray logs=b.optJSONArray("log");if(logs!=null&&logs.length()>0){LinearLayout l=card();text(l,"最近记录",18,INK,true);
            SimpleDateFormat f=new SimpleDateFormat("MM-dd HH:mm",Locale.CHINA);for(int i=logs.length()-1;i>=Math.max(0,logs.length()-6);i--){JSONObject row=logs.getJSONObject(i);text(l,f.format(new Date(row.optLong("time")))+"  "+row.optString("message"),13,MUTED,false);}}
    }
    private void start(boolean single){
        try{
            if(!idle())return;if(importing)throw new Exception("请等待资料导入完成。");JSONObject b=selected();if(settings.model().isEmpty()||settings.key().isEmpty())throw new Exception("请先在设置中保存 API Key 和模型 ID，并测试连接。");
            if(!notificationsAllowed())toast("通知权限未开启，可在设置中开启实时进度通知。");
            new AlertDialog.Builder(this).setTitle(single?"执行下一步":"开始自动写作")
             .setMessage((single?"执行一个生成或检查阶段后暂停。":"将自动生成设定、大纲和全部章节，逐章检查、修复，必要时重写。达到修复上限会保留检查提醒并继续，无需人工确认。")+
                referenceConsent(b)+"\n\n本书最多调用 "+b.optInt("budget")+" 次，目前已调用 "+b.optInt("calls")+" 次。每次按你的 API 账号计费，次数上限不等于费用上限。首次写作建议先试写。\n\n锁屏后能否持续运行取决于系统后台限制；强制停止或重启后需手动继续。")
             .setNegativeButton("取消",null).setPositiveButton("开始",(d,w)->{Intent i=new Intent(this,WritingService.class).putExtra("id",b.optString("id")).putExtra("single",single);startForegroundService(i);toast("写作任务已启动。");new Handler().postDelayed(()->{if(!isFinishing()&&page.isEmpty())show();},500);}).show();
        }catch(Exception e){error(e);}
    }
    private void addOriginal(){if(!idle()||importing)return;try{JSONObject b=selected();if(FullBookReview.active(b))throw new Exception("请先完成或结束全书复审，再添加原作。");new AlertDialog.Builder(this).setTitle("给此作品添加原作")
        .setMessage("选择TXT或EPUB原作文件，导入后将原作与参考同人文设为待重新分析，并保留最近一轮参考分析。已有正文、设定和章节进度不改动。\n\n选文件仅在本机导入，不调用API；随后点击继续资料分析，才会把两份全文分段发送到当前API并产生费用。不根据书名联网补齐原作。")
        .setNegativeButton("取消",null).setPositiveButton("选择原作文件",(d,w)->{originalTargetId=b.optString("id");startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),107);}).show();}catch(Exception e){error(e);}}
    private void importOriginalForBook(String id,Uri uri){if(importing||!idle()||uri==null)return;importing=true;toast("正在本机读取原作…");new Thread(()->{try{String name="";try(android.database.Cursor cursor=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);}if(name==null||name.isEmpty())throw new Exception("无法识别原作文件名。");JSONObject original=ReferenceBook.load(name,getContentResolver().openInputStream(uri));runOnUiThread(()->{try{JSONObject book=store.load(id);if(WritingService.running||FullBookReview.active(book))throw new Exception("任务正在运行，请暂停后重新导入原作。");if(book.has("referenceOriginal"))throw new Exception("此作品已有原作，未覆盖原文件。");ReferenceAnalysis.restart(book);book.put("referenceOriginal",original);store.save(book);toast("原作已导入；点击继续资料分析后才会产生API费用。");if(!isFinishing()&&!isDestroyed()&&id.equals(settings.selected()))go("工作台");}catch(Exception e){if(!isFinishing()&&!isDestroyed())error(e);}});}catch(Exception e){runOnUiThread(()->error(e));}finally{importing=false;}},"mozhou-original-import").start();}
    private void referenceReports(){try{JSONObject b=selected();ArrayList<String> labels=new ArrayList<>();ArrayList<String> keys=new ArrayList<>();for(String key:new String[]{"referenceOriginal","reference"})if(b.has(key)){labels.add(key.equals("referenceOriginal")?"原作剧情与时代证据":"参考同人文/参考书剧情与时代证据");keys.add(key);}if(b.has("referenceComparison")){labels.add("原作与参考同人文对照（候选，非最终正史判定）");keys.add("comparison");}new AlertDialog.Builder(this).setTitle("资料来源与剧情记录").setItems(labels.toArray(new String[0]),(d,w)->{try{String key=keys.get(w);JSONObject latest=selected();if(key.equals("comparison")){alert("原作对照候选",ReferenceAnalysis.comparisonReport(latest));return;}JSONObject r=latest.getJSONObject(key);JSONArray rows=r.optJSONArray("segments");String[] items=new String[1+(rows==null?0:rows.length())];items[0]="资料概览与全部时代证据";for(int i=1;i<items.length;i++)items[i]="第"+i+"段 · 剧情、人物状态与原句";new AlertDialog.Builder(this).setTitle(r.optString("name")).setItems(items,(dd,n)->{try{alert(items[n],n==0?ReferenceAnalysis.summary(r)+"\n【新书方向】\n"+r.optString("profile"):ReferenceAnalysis.segmentReport(rows.getJSONObject(n-1)));}catch(Exception e){error(e);}}).show();}catch(Exception e){error(e);}}).show();}catch(Exception e){error(e);}}
    private void restartReference(){if(!idle())return;try{if(importing)throw new Exception("请等待资料导入完成。");JSONObject b=selected();if(FullBookReview.active(b))throw new Exception("请先完成或结束当前全书复审，再重新分析资料。");int expected=0;for(String key:new String[]{"referenceOriginal","reference"})if(b.has(key))expected+=b.getJSONObject(key).getJSONArray("chunks").length()+1;if(b.has("referenceOriginal")&&b.has("reference"))expected++;new AlertDialog.Builder(this).setTitle("重新分析原作与参考资料")
        .setMessage("将重新分段发送两份已导入的资料全文到当前API，逐段保存剧情、人物、时代证据，再生成指南与对照。约需 "+expected+" 次请求，失败重试另计，共用本书上限与API费用；已用 "+b.optInt("calls")+" / "+b.optInt("budget")+" 次，不自动增加上限。\n\n保留已写正文、设定与规划，不自动重写或续写；保存最近一轮旧分析，新的分析可能仍有遗漏。")
        .setNegativeButton("取消",null).setPositiveButton("重新分析并保留正文",(d,w)->{try{JSONObject current=selected();ReferenceAnalysis.restart(current);store.save(current);show();continueReference();}catch(Exception e){error(e);}}).show();}catch(Exception e){error(e);}}
    private void continueReference(){if(!idle())return;try{if(importing)throw new Exception("请等待资料导入完成。");JSONObject b=selected();if(!b.optBoolean("referenceAnalysisOnly"))throw new Exception("没有待继续的独立资料分析。");if(settings.model().isEmpty()||settings.key().isEmpty())throw new Exception("请先配置模型与API Key。");startForegroundService(new Intent(this,WritingService.class).putExtra("id",b.optString("id")).putExtra("single",false));toast("正在分析导入资料，已写正文会保留。");}catch(Exception e){error(e);}}
    private void prepareFullReview(){if(!idle())return;try{if(importing)throw new Exception("请等待资料导入完成。");JSONObject b=selected();if(b.optBoolean("referenceAnalysisOnly"))throw new Exception("请先完成当前资料分析。");new AlertDialog.Builder(this).setTitle("开始完结后全书复审")
        .setMessage("将两遍逐章发送本书实际正文及必要设定到你配置的API。完整流程预计至少约 "+(b.optInt("count")*2)+" 次请求，修订验证及重试另计；共用本书调用上限，已用 "+b.optInt("calls")+" / "+b.optInt("budget")+" 次，按API账号计费。\n\n自动修改仅限有证据的小范围补丁，验证失败保留原稿。开始前在本机保留复审前正文与记忆，作品备份包含这些记录。不能保证零遗漏。")
        .setNegativeButton("取消",null).setPositiveButton("建立备份并开始",(d,w)->{try{JSONObject current=selected();FullBookReview.prepare(current);store.save(current);show();startFullReview(false);}catch(Exception e){error(e);}}).show();}catch(Exception e){error(e);}}
    private void startFullReview(boolean single){if(!idle())return;try{if(importing)throw new Exception("请等待资料导入完成。");JSONObject b=selected();if(!FullBookReview.active(b))throw new Exception("没有待继续的全书复审。");if(settings.model().isEmpty()||settings.key().isEmpty())throw new Exception("请先配置模型和API Key。");startForegroundService(new Intent(this,WritingService.class).putExtra("id",b.optString("id")).putExtra("single",single));toast("全书复审已启动，共用本书API调用上限。");}catch(Exception e){error(e);}}
    private void restoreFullReview(){if(!idle())return;new AlertDialog.Builder(this).setTitle("恢复复审前原稿")
        .setMessage("将结束本轮复审，并用本轮开始前的备份恢复全部正文与故事记忆。复审后的正文修改会被替换，复审记录仍保留；如需保留两个版本，请先导出当前作品备份。")
        .setNegativeButton("取消",null).setPositiveButton("恢复",(d,w)->{try{JSONObject b=selected();FullBookReview.cancelAndRestore(b);store.save(b);show();}catch(Exception e){error(e);}}).show();}
    private void budget(){if(!idle())return;try{JSONObject b=selected();EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_NUMBER);e.setText(""+b.optInt("budget"));
        AlertDialog d=new AlertDialog.Builder(this).setTitle("本书调用次数上限").setMessage("含重试；已用 "+b.optInt("calls")+" 次。这不是金额上限。请同时在火山方舟设置预算提醒或限额。").setView(e).setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        d.setOnShowListener(v->d.getButton(-1).setOnClickListener(w->{try{int n=number(e,5,10000);if(n<b.optInt("calls"))throw new Exception("不能小于已使用次数。");b.put("budget",n);store.save(b);d.dismiss();show();}catch(Exception ex){error(ex);}}));d.show();
    }catch(Exception e){error(e);}}
    private void details(){try{
        JSONObject b=selected();page="details";frame("作品要求与设定","STORY BIBLE / CONTINUITY");
        text(body,"创作要求",20,INK,true);text(body,b.optString("premise"),16,INK,false).setTextIsSelectable(true);
        text(body,"文风约束",20,INK,true);text(body,b.optString("style"),16,INK,false).setTextIsSelectable(true);
        for(String key:new String[]{"referenceOriginal","reference"}){JSONObject ref=b.optJSONObject(key);if(ref==null)continue;text(body,(key.equals("referenceOriginal")?"原作：":"参考同人文/参考书：")+ref.optString("name"),20,INK,true);text(body,ReferenceAnalysis.summary(ref),15,INK,false).setTextIsSelectable(true);text(body,"以下是新书创作指南，不是原书剧情结论：\n"+ref.optString("profile","尚未完成"),15,INK,false).setTextIsSelectable(true);}if(b.has("reference")||b.has("referenceOriginal"))button(body,"查看每段剧情与原句证据",false,()->referenceReports());
        text(body,"设定",20,INK,true);text(body,b.optString("bible").isEmpty()?"尚未生成":b.optString("bible"),15,INK,false).setTextIsSelectable(true);
        text(body,"全书分卷",20,INK,true);JSONArray arcs=b.getJSONArray("arcs");for(int i=0;i<arcs.length();i++){JSONObject a=arcs.getJSONObject(i);LinearLayout c=card();text(c,"第"+(i+1)+"卷  "+a.optString("title"),18,INK,true);text(c,a.optString("goal"),15,INK,false);}
        button(body,"返回工作台",false,()->go("工作台"));
    }catch(Exception e){error(e);}}
    private void chapter(int index){chapterIndex=index;try{
        JSONObject b=selected();JSONObject c=b.getJSONArray("chapters").getJSONObject(index);page="chapter";frame("第"+(index+1)+"章 "+c.optString("title"),"READ / REVIEW / REVISE");
        label(c.optString("beats"));TextView t=text(body,c.optString("text").isEmpty()?"本章尚未生成正文。":c.optString("text"),18,INK,false);t.setLineSpacing(dp(9),1.15f);t.setTextIsSelectable(true);
        if(c.has("qualityWarning"))label(c.optString("qualityWarning"));
        if(c.has("summaryWarning"))label(c.optString("summaryWarning"));
        button(body,"查看本章检查与记忆",false,()->{String extra="";try{JSONObject full=b.optJSONObject("fullReview");if(full!=null&&full.getJSONArray("records").length()>index)extra="\n\n全书复审记录（含未应用的修订方案）：\n"+full.getJSONArray("records").getJSONObject(index).toString(2);}catch(Exception ignored){}alert("检查记录",chapterChecks(c)+extra);});
        int last=-1;JSONArray all=b.getJSONArray("chapters");for(int i=0;i<all.length();i++)if(!all.getJSONObject(i).optString("text").isEmpty())last=i;
        if(last==index)button(body,"编辑本章",false,()->{if(idle())editChapter(index);});
        else if(!c.optString("text").isEmpty())label("已有后续正文，本章提供阅读。为保持后文连贯，请在备份后整理修订；当前编辑入口用于最近生成的一章。");
        button(body,"返回工作台",false,()->go("工作台"));
    }catch(Exception e){error(e);}}
    private String chapterChecks(JSONObject c){try{
        StringBuilder s=new StringBuilder();
        for(String key:new String[]{"review","verified","recheck","finalReview"})if(c.has(key))s.append(key.equals("review")?"初次审校":key.equals("verified")?"复核":key.equals("recheck")?"二次复核":"最终保留稿的复核").append("：\n").append(c.getJSONObject(key)).append("\n\n");
        JSONObject recovery=c.optJSONObject("autoRecovery");if(recovery!=null){JSONArray attempts=recovery.getJSONArray("attempts");
            for(int i=0;i<attempts.length();i++){JSONObject a=attempts.getJSONObject(i);s.append("自动追加第").append(i+1).append("轮（").append("rewrite".equals(a.optString("mode"))?"重写":"定向修复").append("）：\n").append(a.has("audit")?a.getJSONObject("audit"):"稿件已保存，等待复检").append("\n\n");}
            if(recovery.has("selectedRound"))s.append("保留候选：").append(recovery.optInt("selectedRound")==0?"二次修订稿":"自动追加第"+recovery.optInt("selectedRound")+"轮稿件").append("\n\n");
        }
        if(c.optBoolean("fullReviewApplied"))s.append("本章已应用全书复审的验证补丁；下方初检/复核记录针对复审前正文。全书复审验证：\n").append(c.optJSONObject("fullReviewCheck")).append("\n\n");
        if(c.has("qualityWarning"))s.append(c.optString("qualityWarning")).append("\n\n");
        if(c.has("reviewLimitations"))s.append("审校未完成记录：\n").append(c.optJSONObject("reviewLimitations")).append("\n\n");
        if(c.has("summaryWarning"))s.append(c.optString("summaryWarning")).append("\n\n");
        return s.append("人物与故事记忆：\n").append(c.optString("summary","尚未生成")).toString();
    }catch(Exception e){return "检查记录读取失败，请备份作品后重试。";}}
    private void editChapter(int index){chapterIndex=index;try{
        JSONObject b=selected();JSONObject c=b.getJSONArray("chapters").getJSONObject(index);page="edit";frame("修订第"+(index+1)+"章","MANUAL EDIT / KEEP YOUR VOICE");
        label("保存后会重新检查本章并更新故事记忆。初稿会保留。若你已逐字检查，也可选择“人工确认通过”。");
        EditText e=field(body,"正文",c.optString("text"),"输入完整正文",true,false);e.setMaxLines(25);e.setMinLines(12);
        button(body,"保存，并让 AI 重新检查",true,()->saveChapter(b,c,e,false));
        button(body,"保存，并标记人工确认通过",false,()->new AlertDialog.Builder(this).setTitle("人工确认本章").setMessage("请确认你已经检查了正文、人物和时间线。继续后会跳过本章 AI 审校，重新生成故事记忆；这不代表自动检查通过。")
            .setNegativeButton("继续编辑",null).setPositiveButton("我已检查",(d,w)->saveChapter(b,c,e,true)).show());
        button(body,"取消编辑",false,()->chapter(index));
    }catch(Exception ex){error(ex);}}
    private void saveChapter(JSONObject b,JSONObject c,EditText e,boolean approved){try{
        if(!idle())return;if(value(e).length()<200)throw new Exception("正文至少200字。");
        c.put("text",value(e)).put("done",false);c.remove("summary");c.remove("summarySource");c.remove("summaryWarning");c.remove("summaryFormatNormalized");c.remove("review");c.remove("verified");c.remove("recheck");c.remove("repaired");c.remove("revised");
        c.remove("autoRecovery");c.remove("auditRecovery");c.remove("reviewLimitations");c.remove("finalReview");c.remove("qualityStatus");c.remove("qualityWarning");
        b.remove("textRecovery");
        if(approved)c.put("review",new JSONObject().put("issues",new JSONArray()).put("human",true)).put("revised",true).put("verified",new JSONObject().put("ok",true).put("issues",new JSONArray()).put("human",true));
        FullBookReview.invalidate(b);b.put("status","已暂停").put("audit","");b.remove("reportRecovery");b.remove("auditSource");b.remove("auditWarning");b.remove("error");Book.log(b,approved?"用户人工确认最近章节":"用户修改最近章节，等待重新审校");store.save(b);go("工作台");
    }catch(Exception ex){error(ex);}}
    private void exports(){try{
        JSONObject b=selected();new AlertDialog.Builder(this).setTitle("导出与备份").setItems(new String[]{"导出 TXT 正文","导出 Markdown 正文","备份整个作品（含设定与进度 JSON）","导出 EPUB（可选图片封面，自动添加书名）"},(d,which)->{
            try{if(which==3){chooseEpubCover();return;}JSONObject latest=selected();if(which==2&&WritingService.running){toast("请先暂停，再备份完整作品。");return;}
                String name=latest.optString("title").replaceAll("[\\\\/:*?\"<>|]","_");if(name.length()>60)name=name.substring(0,60);
                // Keep potentially large documents off savedInstanceState/Binder.
                File file=new File(getCacheDir(),"export-"+UUID.randomUUID()+".tmp");String data=which==2?latest.toString(2):Book.export(latest,which==1);
                try(FileOutputStream out=new FileOutputStream(file)){out.write(data.getBytes("UTF-8"));}pendingExport=file.getAbsolutePath();
                Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(which==2?"application/json":"text/plain").putExtra(Intent.EXTRA_TITLE,name+(which==2?"-作品备份.json":which==1?".md":".txt"));startActivityForResult(i,101);
            }catch(Exception e){error(e);}
        }).show();
    }catch(Exception e){error(e);}}
    private void chooseEpubCover(){if(!idle())return;try{epubBookId=selected().getString("id");new AlertDialog.Builder(this).setTitle("EPUB封面")
        .setMessage("选择图片后可预览左右竖排、横排、作者与副标题。已有书名的成品封面可选择不加字。全部在本机处理，不上传图片，不调用模型。")
        .setNegativeButton("取消",(d,w)->epubBookId=null).setNeutralButton("不使用封面",(d,w)->exportEpub(null)).setPositiveButton("选择图片并预览",(d,w)->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,105);}).show();}catch(Exception e){error(e);}}
    private void previewEpubCover(Uri uri){try{if(epubBookId==null||uri==null)return;epubCoverUri=uri.toString();String id=epubBookId;CoverEditor.show(this,uri,store.load(id).optString("title"),new CoverEditor.Result(){public void ready(byte[] jpeg){epubCoverUri=null;exportEpub(jpeg);}public void cancel(){epubCoverUri=null;epubBookId=null;}});}catch(Exception e){epubCoverUri=null;epubBookId=null;error(e);}}
    private void exportEpub(byte[] cover){final String id=epubBookId;epubBookId=null;if(id==null)return;toast("正在生成EPUB与封面…");new Thread(()->{File file=null;try{JSONObject b=store.load(id);byte[] image=cover;file=File.createTempFile("epub-export-",".epub",getCacheDir());try(OutputStream out=new FileOutputStream(file)){EpubExport.write(b,out,image);}String name=b.optString("title").replaceAll("[\\\\/:*?\"<>|]","_");if(name.length()>60)name=name.substring(0,60);final String title=name,exported=file.getAbsolutePath();runOnUiThread(()->{if(isFinishing()||isDestroyed()){new File(exported).delete();return;}pendingExport=exported;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/epub+zip").putExtra(Intent.EXTRA_TITLE,title+".epub");startActivityForResult(i,101);});}catch(Exception e){if(file!=null)file.delete();runOnUiThread(()->error(e));}},"mozhou-epub").start();}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);
        if(request==105){if(result==RESULT_OK&&data!=null){Uri uri=data.getData();if(uri!=null){try{getContentResolver().takePersistableUriPermission(uri,data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}previewEpubCover(uri);}else epubBookId=null;}else epubBookId=null;return;}
        if(request==101){String path=pendingExport;pendingExport=null;if(result!=RESULT_OK||data==null||path==null){if(path!=null)new File(path).delete();return;}
            new Thread(()->{try(InputStream in=new FileInputStream(path);OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){if(out==null)throw new IOException("无法写入目标文件");byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);runOnUiThread(()->toast("导出成功"));}
            catch(Exception e){runOnUiThread(()->error(e));}finally{new File(path).delete();}},"mozhou-export").start();
        }
        if(request==103&&result==RESULT_OK&&data!=null){importReference(data.getData());}
        if(request==106&&result==RESULT_OK&&data!=null){importReference(data.getData(),true);}
        if(request==107){String id=originalTargetId;originalTargetId=null;if(result==RESULT_OK&&data!=null&&id!=null)importOriginalForBook(id,data.getData());}
        if(request==102&&result==RESULT_OK&&data!=null){if(!idle())return;Uri uri=data.getData();new Thread(()->{
            try{JSONObject b=new JSONObject(Api.read(getContentResolver().openInputStream(uri),30*1024*1024));validateBackup(b);b.put("id",UUID.randomUUID().toString()).put("status","已暂停");b.remove("error");Book.log(b,"从备份恢复为新作品");store.save(b);settings.select(b.getString("id"));runOnUiThread(()->{toast("备份已恢复，原作品不会被覆盖。");go("工作台");});}
            catch(Exception e){runOnUiThread(()->error(e));}},"mozhou-import").start();}
    }
    private String originalLabel(){return originalDraft==null?"原作可不提供；只导入同人文时，不补造原作未知剧情。":referenceLabel(originalDraft);}
    private String referenceLabel(){return referenceLabel(referenceDraft);}
    private String referenceLabel(JSONObject referenceDraft){return referenceDraft==null?"尚未选择参考书；可直接创建原创作品。":referenceDraft.optString("name")+" · "+referenceDraft.optInt("chars")+" 字\n全文分析约需 "+ReferenceBook.remaining(referenceDraft)+" 次 API 调用，另加新书写作与审校。";}
    private String referenceConsent(JSONObject b){if(!b.has("reference")&&!b.has("referenceOriginal"))return "";return "\n\n将分别分段发送导入的原作与参考同人文/参考书全文到设置的API服务，另计费用。剩余约 "+ReferenceAnalysis.remaining(b)+" 次调用（含最终指南与双资料对照，失败重试另计）。每段保存剧情与原句，有限索引可能遗漏细节，未提供的原作剧情不凭书名补造。";}
    private void importReference(Uri uri){importReference(uri,false);}
    private void importReference(Uri uri,boolean original){
        if(importing||!idle())return;importing=true;toast("正在读取参考书…");
        new Thread(()->{try{
            String name="";try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}
            if(name==null||name.isEmpty())throw new Exception("无法识别文件名，请选择 TXT 或 EPUB 文件。");
            JSONObject r=ReferenceBook.load(name,getContentResolver().openInputStream(uri));
            android.util.AtomicFile f=new android.util.AtomicFile(new File(getFilesDir(),original?"reference-original-draft.json":"reference-draft.json"));FileOutputStream out=null;
            try{out=f.startWrite();out.write(r.toString().getBytes("UTF-8"));f.finishWrite(out);}catch(Exception ex){if(out!=null)f.failWrite(out);throw ex;}
            if(original)originalDraft=r;else referenceDraft=r;sendBroadcast(new Intent(WritingService.CHANGE).setPackage(getPackageName()).putExtra("referenceImported",true).putExtra("original",original));runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){if("new".equals(page)){if(original&&originalInfo!=null)originalInfo.setText(originalLabel());else if(referenceInfo!=null)referenceInfo.setText(referenceLabel());}toast((original?"原作":"参考书")+"已导入；创建作品并开始后才会调用 API。");}});
        }catch(Exception e){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())error(e);});}finally{importing=false;}},"mozhou-reference-import").start();
    }
    private void validateBackup(JSONObject b)throws Exception{
        if(b.optInt("schema")!=1||b.optInt("count")<1||b.optInt("count")>300||b.optInt("words")<500||b.optInt("words")>5000||b.optString("premise").isEmpty()||!(b.opt("chapters") instanceof JSONArray)||!(b.opt("arcs") instanceof JSONArray))throw new Exception("不是有效的墨舟作品备份。");
        if(b.optInt("budget")<5||b.optInt("budget")>10000||b.optInt("calls")<0||b.optInt("calls")>10000)throw new Exception("备份调用上限无效。");
        for(String key:new String[]{"referenceOriginal","reference"})if(b.has(key))ReferenceBook.validate(b.getJSONObject(key));if(b.optString("referenceFocus").length()>6000)throw new Exception("参考书借鉴方向过长。");ReferenceAnalysis.validateSavedComparison(b);
        JSONArray cs=b.getJSONArray("chapters");if(cs.length()>b.optInt("count"))throw new Exception("备份章节数无效。");
        int arcs=b.getJSONArray("arcs").length();if(arcs!=0&&arcs!=(b.optInt("count")+9)/10)throw new Exception("分卷数据不完整。");
        if(cs.length()>0&&arcs==0)throw new Exception("备份缺少分卷数据。");
        for(int i=0;i<cs.length();i++){JSONObject c=cs.getJSONObject(i);if(c.optInt("number")!=i+1||c.optString("title").isEmpty()||c.optString("beats").isEmpty()||(c.optBoolean("done")&&(c.optString("text").isEmpty()||c.optString("summary").isEmpty())))throw new Exception("章节数据缺失或顺序无效。");}
    }
    private boolean notificationsAllowed(){NotificationManager manager=getSystemService(NotificationManager.class);NotificationChannel channel=manager.getNotificationChannel("writing");return manager.areNotificationsEnabled()&&(channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);}
    private void startMonitor(boolean ask){
        if(!settings.persistentNotification())return;
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            SharedPreferences notice=getSharedPreferences("notice",0);
            if(ask&&!notice.getBoolean("asked",false)){notice.edit().putBoolean("asked",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},13);}return;
        }
        try{startForegroundService(new Intent(this,WritingService.class).setAction("monitor"));}catch(Exception e){toast("常驻通知尚未启动，可在设置中重新开启。");}
    }
    private void backgroundSettingsChanged(){try{startForegroundService(new Intent(this,WritingService.class).setAction("configure"));}catch(Exception e){toast("后台设置已保存，重新打开应用后生效。");}}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){super.onRequestPermissionsResult(request,permissions,grants);if(request==13)startMonitor(false);}
    @Override protected void onResume(){super.onResume();foreground=true;if(settings!=null)startMonitor(false);if("fees".equals(page)){feeHandler.removeCallbacks(feeTick);feeHandler.post(feeTick);}}
    @Override protected void onPause(){foreground=false;stopFees();super.onPause();}
    private void stopFees(){feeHandler.removeCallbacks(feeTick);feeEpoch++;if(balanceClient!=null)balanceClient.cancel();balanceClient=null;feesBusy=false;}
    private void fees()throws Exception{
        frame("实时费用中心","ACCOUNT / OFFICIAL BALANCE");page="fees";
        LinearLayout account=card();text(account,"余额接口结果与账户核对",20,INK,true);
        BalanceSnapshot cached=billing.snapshot();balanceInfo=text(account,cached==null?"尚未查询到账户余额":CallerIdentity.check(cached,billing.identity(),billing.expectedAccount())+"\n\n"+cached.display(),17,INK,true);
        balanceIdentity=text(account,identityText(billing.identity()),14,MUTED,false);
        balanceStatus=text(account,cached==null?"配置余额 AK/SK 后可查询。":"当前为上次成功查询的缓存；正在准备刷新。",14,MUTED,false);
        label("页面在前台时每60秒查询一次，也可立即刷新。官方账务结算可能延迟；这是账户级余额，包含同账户其他服务，不能当成本应用的精确消费。查询失败会保留上次值和时间，不显示为0。");
        button(account,"立即刷新余额",true,()->refreshBalance(true));
        EditText expected=field(account,"官网账号 ID（保存后用于核对）",billing.expectedAccount(),"填写官网显示的主账号 ID，可留空",false,true);billingExpected=expected;
        button(account,"保存账号 ID 并重新核对",false,()->{try{billing.expectedAccount(value(expected));show();}catch(Exception e){error(e);}});
        button(account,"复制查询诊断（不含密钥）",false,()->{String report=CallerIdentity.diagnostic(billing.snapshot(),billing.identity(),billing.expectedAccount());android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);clipboard.setPrimaryClip(ClipData.newPlainText("墨舟余额诊断",report));toast("已复制端点、账号和请求编号，不含 AK/SK。");});
        LinearLayout credentials=card();text(credentials,"余额查询凭据（与模型 Key 分开）",19,INK,true);
        String configured="尚未配置 IAM AK/SK";try{if(billing.configured())configured=billing.credentials().label();}catch(Exception e){configured="已存凭据无法读取，请重新配置。";}
        text(credentials,configured,14,MUTED,false);
        EditText ak=field(credentials,"AccessKey ID","","火山 IAM 的 AK，留空保留原配置",false,false),sk=field(credentials,"SecretAccessKey","","只保存本机，保存后不回显",false,false);
        ak.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);sk.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);ak.setSaveEnabled(false);sk.setSaveEnabled(false);billingAk=ak;billingSk=sk;
        text(credentials,"余额与调用身份查询需要 IAM AK/SK，分别调用 QueryBalanceAcct 和 GetCallerIdentity，只向固定的火山官方端点发出签名请求。建议使用只读权限，权限以官方支持为准。AK/SK 在本机加密，不进入作品、导出、日志或模型请求；身份查询失败会明确显示未核验。",14,MUTED,false);
        button(credentials,"保存并查询余额",true,()->{try{String a=value(ak),s=value(sk);if(a.isEmpty()&&s.isEmpty()){refreshBalance(true);return;}billing.save(a,s);ak.setText("");sk.setText("");show();}catch(Exception e){error(e);}});
        button(credentials,"清除本机余额凭据与缓存",false,()->{try{stopFees();billing.clear();show();}catch(Exception e){error(e);}});
        long calls=0,tokens=0;for(JSONObject b:store.list()){calls+=b.optLong("calls");tokens+=b.optLong("tokens");}
        LinearLayout usage=card();text(usage,"本机作品用量（打开页面时）",19,INK,true);text(usage,"已发出调用："+calls+" 次\n已回报用量："+tokens+" Token",16,INK,false);
        label("Token 统计包含本版本能收到 usage 的截断请求，无法包含服务端未返回的用量。未设置模型单价，不把 Token 推算成实际账单金额。调用上限也不是金额上限。");
        if(foreground)feeHandler.post(feeTick);
    }
    private void refreshBalance(boolean manual){
        if(!foreground||!"fees".equals(page)||balanceInfo==null)return;
        if(feesBusy){if(manual)toast("正在查询余额…");return;}
        final BalanceRequest.Credentials credentials;
        try{credentials=billing.credentials();}catch(Exception e){if(balanceStatus!=null)balanceStatus.setText(e.getMessage());return;}
        feesBusy=true;final int epoch=feeEpoch;final BalanceClient client=new BalanceClient();balanceClient=client;balanceStatus.setText("正在查询官方余额；上次结果仍保留…");
        new Thread(()->{try{
            CallerIdentity identity=billing.identity();String identityError="";
            if(manual||identity==null||System.currentTimeMillis()-identity.receivedAt>86400000L||System.currentTimeMillis()<identity.receivedAt){
                try{identity=client.identity(credentials);final CallerIdentity fresh=identity;runOnUiThread(()->{if(epoch!=feeEpoch||!foreground)return;try{billing.identity(fresh);if(balanceIdentity!=null)balanceIdentity.setText(identityText(fresh));}catch(Exception ignored){}});}
                catch(InterruptedException e){throw e;}catch(Exception e){identity=null;identityError=e.getMessage()==null?"身份查询未成功":e.getMessage();final String failure=identityError;runOnUiThread(()->{if(epoch!=feeEpoch||!foreground)return;try{billing.clearIdentity();}catch(Exception ignored){}if(balanceIdentity!=null)balanceIdentity.setText("调用身份尚未核验。\n本次查询失败："+failure);});}
            }
            final CallerIdentity verified=identity;final String identityWarning=identityError;
            BalanceSnapshot result=client.query(credentials);
            runOnUiThread(()->{if(epoch!=feeEpoch||!foreground||!"fees".equals(page)||balanceInfo==null)return;
                try{billing.snapshot(result);balanceInfo.setText(CallerIdentity.check(result,verified,billing.expectedAccount())+"\n\n"+result.display());if(balanceIdentity!=null)balanceIdentity.setText(identityText(verified)+(identityWarning.isEmpty()?"":"\n本次身份查询失败："+identityWarning));balanceStatus.setText("本次余额接口返回成功；请以上方账户核对结果判断归属。前台每60秒刷新，官方入账可能延迟。");}catch(Exception e){balanceStatus.setText(e.getMessage());}});
        }catch(Exception e){runOnUiThread(()->{if(epoch==feeEpoch&&foreground&&balanceStatus!=null)balanceStatus.setText("查询未成功："+(e.getMessage()==null?"连接中断":e.getMessage())+"\n仍显示上次成功结果，稍后再试。");});}
        finally{runOnUiThread(()->{if(epoch==feeEpoch){feesBusy=false;balanceClient=null;}});}},"mozhou-balance").start();
    }
    private String identityText(CallerIdentity identity){return identity==null?"调用身份尚未核验。":"AK 调用身份所属账号："+identity.accountId+"\n身份 ID："+identity.identityId+"\n身份类型："+identity.type+"\n身份查询时间："+new SimpleDateFormat("MM-dd HH:mm:ss",Locale.CHINA).format(new Date(identity.receivedAt));}
    private String appVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "未知版本";}}
    private void settingsPage(){
        frame("把模型，接入书桌。","SETTINGS / API & UPDATES");
        page="config";EditText base=field(body,"API 地址",settings.base(),Settings.DEFAULT_BASE,false,false);
        EditText model=field(body,"模型 ID / 接入点 ID",settings.model(),"从火山方舟控制台复制，例如 ep-… 或模型 ID",false,false);
        base.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);model.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        String saved="";try{saved=settings.key();}catch(Exception ex){label("已保存的 Key 无法读取，请重新填写。");}
        TextView keyInfo=text(body,Credentials.mask(saved)+"\n此处仅表示本地保存状态；调用是否通过需以连接测试为准。",14,MUTED,false);
        EditText key=field(body,"API Key（仅本机加密保存）","",saved.isEmpty()?"粘贴火山方舟完整 API Key":"留空保留当前 Key；更换时粘贴完整新值",false,false);key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setSaveEnabled(false);
        EditText max=field(body,"单次输出 Token 上限（受模型限制）",""+settings.maxTokens(),"8192",false,true);
        CheckBox thinking=new CheckBox(this);thinking.setText("显式关闭深度思考（仅支持该参数的模型）");thinking.setTextColor(INK);thinking.setChecked(settings.disableThinking());body.addView(thinking);
        label("默认不发送 thinking 参数，兼容更多模型。若模型只输出思考没有正文，可勾选后测试；如提示参数不支持，请取消勾选。\n小说、设定及必要前文会发往上述 API 地址。Key 不写入导出文件、日志或仓库。请从官方控制台获取 Key，勿使用豆包聊天 App 的登录口令。");
        EditText update=field(body,"应用内更新地址（HTTPS update.json）",settings.update(),"可留空；留空会明确显示未配置",false,false);
        CheckBox persistent=new CheckBox(this);persistent.setText("常驻实时进度通知（每秒刷新）");persistent.setTextColor(INK);persistent.setChecked(settings.persistentNotification());persistent.setId(0x0100f001);persistentInput=persistent;body.addView(persistent);
        CheckBox root=new CheckBox(this);root.setText("Root 辅助保活（需 SukiSU Nova / su 授权）");root.setTextColor(INK);root.setChecked(settings.rootKeepAlive());root.setId(0x0100f002);body.addView(root);
        text(body,notificationsAllowed()?"通知权限与进度频道已开启":"通知权限或进度频道未开启，请点击下方管理通知权限。",14,MUTED,false);
        rootInfo=text(body,RootKeepAlive.status(this),14,MUTED,false);
        label("保存后应用后台设置。Root 只为本应用配置电池白名单和活跃状态，不安装模块；开关关闭时撤销本应用添加的白名单。临时 Root 消失、系统强制停止或断网时仍可能中断；已保存阶段可继续。写作中通知显示真实阶段、请求用时及收到的字符数，暂停后保留通知，可从通知继续或关闭。");
        button(body,"管理通知权限",false,()->startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName())));
        button(body,"打开系统电池优化设置",false,()->startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        settingsKeyInput=key;settingsFields=()->new String[]{value(base),value(model),value(max),value(update),Boolean.toString(thinking.isChecked()),Boolean.toString(persistent.isChecked()),Boolean.toString(root.isChecked())};settingsSaved();
        Runnable save=()->{try{
            if(!idle())return;if(testing)throw new Exception("正在测试连接，请等待结果后再保存。");
            settings.save(value(base),value(model),value(key),value(update),number(max,1024,32768),thinking.isChecked(),persistent.isChecked(),root.isChecked());
            key.setText("");settingsSaved();backgroundSettingsChanged();keyInfo.setText(Credentials.mask(settings.key())+"\n本地保存、解密读取校验已通过；尚未验证服务端认证。");toast("设置已保存并校验");
        }catch(Exception e){error(e);}};
        button(body,"保存设置",true,save);
        button(body,"保存并测试连接（会调用一次 API）",false,()->{
            try{
                if(!idle()||testing)return;
                String entered=Credentials.key(value(key));
                settings.save(value(base),value(model),entered,value(update),number(max,1024,32768),thinking.isChecked(),persistent.isChecked(),root.isChecked());
                key.setText("");settingsSaved();backgroundSettingsChanged();
                final ApiRequest request=settings.request();
                if(!entered.isEmpty()&&!request.authorization().equals("Bearer "+entered))throw new Exception("本次读取的 Key 与刚输入的 Key 不一致，已停止请求。");
                key.setText("");keyInfo.setText(request.keyLabel()+"\n本地读取已确认，正在验证此 Key 的模型调用…");testing=true;toast("正在测试连接…");
                new Thread(()->{try{
                    Api.Result r=new Api().call(request,"你是连接测试助手，只回复 OK。","请回复 OK。",256);
                    runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){keyInfo.setText(request.keyLabel()+"\n此配置已通过模型调用测试。");alert("连接成功",request.description()+"\n\n模型已返回文本，用量："+r.tokens+" Token。");}});
                }catch(Exception e){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){
                    keyInfo.setText(request.keyLabel()+"\n本次模型调用未通过，请查看测试详情。");
                    String details=request.description()+"\n\n"+(e.getMessage()==null?"连接失败。":e.getMessage());
                    if(e instanceof Api.Failure&&!((Api.Failure)e).detail.isEmpty())details+="\n\n服务端具体说明（已隐藏密钥）：\n"+((Api.Failure)e).detail;
                    alert("连接测试结果",details);
                }});}finally{testing=false;}},"mozhou-api-test").start();
            }catch(Exception e){error(e);}});
        LinearLayout c=card();text(c,"墨舟写作 "+appVersion(),20,INK,true);text(c,"检查更新前请先保存上方更新地址。下载后会校验 SHA-256、包名、版本和签名，由系统确认安装。",14,MUTED,false);
        button(c,"检查更新",false,()->new Updater(this).check());button(c,"安装已下载更新",false,()->new Updater(this).installDownloaded());
        button(c,"查看项目与版本",false,()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/189412453/mozhou-writer")));}catch(Exception e){error(e);}});
    }
    private void guide(){
        frame("从想法，到完结。","GUIDE / MAKE IT YOUR STORY");
        String[][] steps={{"导入参考书创作","新建作品 → 可选导入原作＋参考同人文（TXT / EPUB），也可只导入参考书 → 填写新书要求并开始。每份资料分别逐段记录剧情、人物状态、时代与世界类型原句，原作与同人文同时提供时再做有来源的对照候选。工作台可查看每段证据，旧作品可添加原作或重新分析，保留正文；不会凭书名联网补齐原作，有限摘要和检索仍可能遗漏情节。分析、指南、对照与重试共用调用上限并按API账号计费。"},{"01  接入你的模型","设置 → API 地址、Key、已开通的模型 ID → 保存并测试。费用由你的火山方舟账户承担，与 ChatGPT 订阅分开。"},
            {"02  写下具体要求","作品 → 开始新作品。描述主角想要什么、遇到什么阻碍、你喜欢的节奏、叙述视角和希望的结局。章节数与文风创建后固定。"},
            {"03  自动完成全书","自动模式依次完成设定、全书分卷、每卷章节规划、初稿、检查、修订、复核、故事记忆和最终结局。单步模式每执行一个阶段就暂停，方便你先看效果。"},
            {"04  全自动修复与继续","检查区分实质问题和可选润色。二次修订仍有问题时，自动追加两轮定向修复和一轮完整重写，每轮独立复检并保存。仍未通过则保留报告问题较少的稿件，标注检查提醒并继续，不要求人工确认。响应缺字段、类型或数量不符时会自动纠正一次；整批章节规划仍失败则改为逐章补全，每章规划分别保存。所有请求受调用上限限制；认证、网络或逐章补全连续无效仍可能暂停，已完成阶段保留。"},
            {"05  暂停与断点继续","每个已完成阶段都会保存。断网会有限重试；异常后暂停并显示原因。暂停中的请求可能已被服务端计费。普通进程回收后会尝试从保存阶段恢复；强制停止或手机重启后，打开作品手动继续。"},
            {"06  红米后台运行","在系统应用设置允许通知、后台运行和自启动，将电池策略设为允许后台活动，并可在最近任务中锁定。不同系统版本名称可能不同。系统仍可能终止任务；已保存进度可继续。长篇建议联网充电并定期查看。"},
            {"07  用量与输出限制","调用次数是保险线，不是人民币预算。超时重试也可能计费，回报 Token 可能不含未返回usage的请求。整章正文或修订被截断后会自动分段恢复，分段仍受原Token设置和本书调用上限限制；单段连续无效仍可能暂停，已保存段落可继续。实际字数会浮动。"},
            {"账户余额","底部费用 → 填写火山IAM的AK/SK → 保存并查询。它与模型API Key不同，凭据只在本机加密保存，不进入作品或模型请求。页面前台每60秒查询官方账户余额，失败保留旧值与时间；官方入账可能延迟，余额包含同账户其他服务。"},
            {"08  阅读、备份与更新","支持 TXT / Markdown 导出，JSON 备份含设定、正文和进度，不含 Key。卸载会丢失本机数据，请先备份。更新须联网，配置缺失、网络失败和最新版会分别显示。"},
            {"09  关于文风与质量","文风约束和修订能减少套话，但不能保证没有所谓“AI 味”，也不能保证全书零矛盾。长篇使用设定、分卷和有限长度的前文摘要；很早的细节可能遗漏。完结检查审阅可见摘要及结尾，不代表逐字通读全书。出版前需要人工通读。"}};
        for(String[] step:steps){LinearLayout c=card();text(c,step[0],19,INK,true);text(c,step[1],15,MUTED,false);}
    }
    @Override public void onBackPressed(){if(hasUnsavedInput()){new AlertDialog.Builder(this).setTitle("离开当前页面？").setMessage("请确认已保存输入。").setNegativeButton("留下",null).setPositiveButton("离开",(d,w)->go("作品")).show();}else if(!"作品".equals(tab)||!page.isEmpty())go("作品");else super.onBackPressed();}
}
