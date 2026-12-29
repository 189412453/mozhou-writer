package cn.mozhou.writer;
import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.graphics.*;
import android.text.*;
import android.view.*;
import android.widget.*;

/** Bounded background preview. Export uses the exact JPEG the user approved. */
public final class CoverEditor {
    public interface Result {void ready(byte[] jpeg);void cancel();}
    private final Activity activity;private final Uri uri;private final Result result;private final Handler handler=new Handler();
    private EditText title,subtitle,author;private Spinner style;private CheckBox light,seal;private ImageView image;private TextView status;private AlertDialog dialog;
    private boolean busy,closed;private int epoch;private byte[] jpeg;private Bitmap preview;
    private final Runnable render=()->render();
    private CoverEditor(Activity a,Uri u,Result r){activity=a;uri=u;result=r;}
    public static void show(Activity a,Uri uri,String title,Result r){new CoverEditor(a,uri,r).open(title);}
    private int dp(int n){return (int)(activity.getResources().getDisplayMetrics().density*n+.5f);}
    private EditText field(LinearLayout p,String label,String value,int limit){TextView t=new TextView(activity);t.setText(label);p.addView(t);EditText e=new EditText(activity);e.setText(value);e.setSingleLine();e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});p.addView(e);return e;}
    private void open(String bookTitle){
        LinearLayout content=new LinearLayout(activity);content.setOrientation(1);content.setPadding(dp(16),dp(8),dp(16),dp(12));
        image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.FIT_CENTER);content.addView(image,new LinearLayout.LayoutParams(-1,dp(300)));
        status=new TextView(activity);status.setText("正在生成封面预览…");content.addView(status);
        style=new Spinner(activity);style.setAdapter(new ArrayAdapter<String>(activity,android.R.layout.simple_spinner_dropdown_item,EpubCover.STYLES));content.addView(style);
        title=field(content,"封面书名（仅影响封面）",bookTitle,240);subtitle=field(content,"副标题（可留空）","",80);author=field(content,"作者（可留空）","",48);
        light=new CheckBox(activity);light.setText("浅色字 · 深色描边（适合深色背景）");content.addView(light);seal=new CheckBox(activity);seal.setText("显示红色印章");seal.setChecked(true);content.addView(seal);
        TextView note=new TextView(activity);note.setText("手动选择留白较多的一侧，避免挡住人物。图片在本机排版，不调用AI。成品封面保持构图与比例，不再加字；仍会转为JPEG并限制分辨率。");content.addView(note);
        ScrollView scroll=new ScrollView(activity);scroll.addView(content);dialog=new AlertDialog.Builder(activity).setTitle("封面排版与预览").setView(scroll).setNegativeButton("取消",null).setPositiveButton("使用此封面导出",null).create();
        dialog.setOnDismissListener(d->{closed=true;handler.removeCallbacks(render);image.setImageDrawable(null);if(preview!=null){preview.recycle();preview=null;}jpeg=null;result.cancel();});
        dialog.show();dialog.getWindow().setLayout(-1,(int)(activity.getResources().getDisplayMetrics().heightPixels*.90));
        dialog.getButton(-1).setEnabled(false);dialog.getButton(-1).setOnClickListener(v->{if(jpeg==null||busy)return;byte[] approved=jpeg;result.ready(approved);dialog.dismiss();});
        TextWatcher watcher=new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){changed();}public void afterTextChanged(Editable e){}};
        title.addTextChangedListener(watcher);subtitle.addTextChangedListener(watcher);author.addTextChangedListener(watcher);
        style.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){boolean text=position!=3;title.setEnabled(text);subtitle.setEnabled(text);author.setEnabled(text);light.setEnabled(text);seal.setEnabled(text);changed();}});
        light.setOnCheckedChangeListener((b,c)->changed());seal.setOnCheckedChangeListener((b,c)->changed());changed();
    }
    private void changed(){if(closed)return;epoch++;jpeg=null;dialog.getButton(-1).setEnabled(false);status.setText("正在更新预览…");handler.removeCallbacks(render);handler.postDelayed(render,250);}
    private void render(){
        if(closed||busy)return;if(activity.isFinishing()||activity.isDestroyed()){dialog.dismiss();return;}busy=true;final int version=epoch;
        EpubCover.Options o=new EpubCover.Options();o.style=style.getSelectedItemPosition();o.title=title.getText().toString();o.subtitle=subtitle.getText().toString();o.author=author.getText().toString();o.light=light.isChecked();o.seal=seal.isChecked();
        new Thread(()->{byte[] bytes=null;Bitmap bitmap=null;String error=null;try{bytes=EpubCover.create(activity,uri,o);BitmapFactory.Options decode=new BitmapFactory.Options();decode.inSampleSize=2;bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,decode);if(bitmap==null)throw new Exception("封面预览无法解码。");}catch(Exception e){error=e.getMessage()==null?"无法生成，请换一张图片重试。":e.getMessage();}final byte[] rendered=bytes;final Bitmap next=bitmap;final String failure=error;
            handler.post(()->{busy=false;if(closed||activity.isFinishing()||activity.isDestroyed()){if(next!=null)next.recycle();if(!closed)dialog.dismiss();return;}if(version!=epoch){if(next!=null)next.recycle();render();return;}
                if(failure!=null){if(next!=null)next.recycle();status.setText("预览失败："+failure);return;}Bitmap old=preview;preview=next;image.setImageBitmap(next);if(old!=null)old.recycle();jpeg=rendered;status.setText("当前预览即将写入EPUB，确认后导出。");dialog.getButton(-1).setEnabled(true);
            });},"mozhou-cover-preview").start();
    }
}
