package cn.mozhou.writer;
import android.content.*;
import android.net.Uri;
import android.graphics.*;
import java.io.*;
import java.util.*;

/** Local-only cover typography; the same JPEG is previewed and exported. */
public final class EpubCover {
    public static final String[] STYLES={"右侧竖排 · 古典","左侧竖排 · 古典","底部横排 · 简洁","使用成品封面 · 不加字"};
    public static final class Options {
        public int style=0;public String title="",subtitle="",author="";public boolean light=false,seal=true;
    }
    public static byte[] create(Context context,Uri uri,String title)throws Exception{Options o=new Options();o.title=title;return create(context,uri,o);}
    public static byte[] create(Context context,Uri uri,Options options)throws Exception{
        File temp=File.createTempFile("epub-cover-",".image",context.getCacheDir());Bitmap source=null,canvasImage=null;
        try{
            try(InputStream in=context.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temp)){
                if(in==null)throw new Exception("无法读取封面图片。");byte[] buffer=new byte[8192];int n,total=0;while((n=in.read(buffer))!=-1){total+=n;if(total>20*1024*1024)throw new Exception("封面原图不能超过20MB。");out.write(buffer,0,n);}}
            source=ImageDecoder.decodeBitmap(ImageDecoder.createSource(temp),(decoder,info,src)->{int width=info.getSize().getWidth(),height=info.getSize().getHeight();double scale=Math.min(1.0,Math.min(1800.0/width,2400.0/height));decoder.setTargetSize(Math.max(1,(int)(width*scale)),Math.max(1,(int)(height*scale)));decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);});
            boolean original=options.style==3;int width=original?source.getWidth():1200,height=original?source.getHeight():1600;
            canvasImage=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(canvasImage);canvas.drawColor(Color.WHITE);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            // Fit the whole illustration. Fill unused edges with a softly tinted image, never crop the subject.
            float fill=Math.max(width/(float)source.getWidth(),height/(float)source.getHeight());drawImage(canvas,source,paint,fill,width,height);
            if(!original){paint.setColor(0xBBFFFFFF);canvas.drawRect(0,0,width,height,paint);paint.setAlpha(255);float fit=Math.min(width/(float)source.getWidth(),height/(float)source.getHeight());drawImage(canvas,source,paint,fit,width,height);drawTitle(canvas,paint,options);}
            ByteArrayOutputStream out=new ByteArrayOutputStream();if(!canvasImage.compress(Bitmap.CompressFormat.JPEG,94,out))throw new Exception("封面生成失败。");return out.toByteArray();
        }catch(ImageDecoder.DecodeException invalid){throw new Exception("封面图片无法解码，请选择可正常查看的 JPEG、PNG 或 WebP 图片。");}finally{if(source!=null)source.recycle();if(canvasImage!=null)canvasImage.recycle();temp.delete();}
    }
    private static void drawImage(Canvas c,Bitmap b,Paint p,float s,int w,int h){float bw=b.getWidth()*s,bh=b.getHeight()*s;c.drawBitmap(b,null,new RectF((w-bw)/2,(h-bh)/2,(w+bw)/2,(h+bh)/2),p);}
    private static void outlined(Canvas c,Paint p,String s,float x,float y,float size,Options o){p.setShader(null);p.setTypeface(Typeface.create("serif",Typeface.BOLD));p.setTextSize(size);p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(Math.max(3,size*.045f));p.setColor(o.light?0xFF1B2934:0xFFE6F1F5);c.drawText(s,x,y,p);p.setStyle(Paint.Style.FILL);p.setColor(o.light?Color.WHITE:0xFF152332);c.drawText(s,x,y,p);}
    private static void drawTitle(Canvas c,Paint p,Options o)throws Exception{
        String title=CoverLayout.clean(o.title);if(title.isEmpty())title="未命名作品";String sub=CoverLayout.clean(o.subtitle),author=CoverLayout.clean(o.author);
        if(title.codePointCount(0,title.length())>120||sub.codePointCount(0,sub.length())>40||author.codePointCount(0,author.length())>24)throw new Exception("书名最多120字，副标题最多40字，作者最多24字。");
        if(o.style<2){float size=CoverLayout.verticalSize(title);int rows=(int)(1080/(size*1.16f));List<String> cols=CoverLayout.vertical(title,rows);float x=o.style==0?1120-size:70;
            for(int col=0;col<cols.size();col++){float cx=x+(o.style==0?-1:1)*col*size*1.22f;String line=cols.get(col);int row=0;for(int i=0;i<line.length();){int cp=line.codePointAt(i);i+=Character.charCount(cp);String ch=new String(Character.toChars(cp));p.setTextSize(size);float dx=(size-p.measureText(ch))/2;outlined(c,p,ch,cx+dx,160+row*size*1.16f,size,o);row++;}}
            float sx=o.style==0?x-cols.size()*size*1.22f:x+cols.size()*size*1.22f;
            List<String> subs=CoverLayout.vertical(sub,24);for(int col=0;col<subs.size();col++){int row=0;String line=subs.get(col);for(int i=0;i<line.length();){int cp=line.codePointAt(i);i+=Character.charCount(cp);outlined(c,p,new String(Character.toChars(cp)),sx+(o.style==0?-1:1)*col*44,165+row*44,36,o);row++;}}
        }else{
            // A short localized wash, leaving the character and upper image bright.
            p.setShader(new LinearGradient(0,1230,0,1600,new int[]{0x00000000,0x55071421},null,Shader.TileMode.CLAMP));c.drawRect(0,1230,1200,1600,p);p.setShader(null);
            float size=90;List<String> lines=null;for(;size>=28;size-=2){p.setTextSize(size);p.setTypeface(Typeface.create("serif",Typeface.BOLD));lines=wrap(title,p,1030);if(lines.size()*size*1.25f<=360)break;}if(size<28)throw new Exception("书名过长，请缩短后预览。");float y=1440-(lines.size()-1)*size*1.25f;for(String line:lines){outlined(c,p,line,(1200-p.measureText(line))/2,y,size,o);y+=size*1.25f;}
            if(!sub.isEmpty()){float ss=30;p.setTextSize(ss);float limit=o.seal?900:1040;if(p.measureText(sub)>limit){ss*=limit/p.measureText(sub);p.setTextSize(ss);}outlined(c,p,sub,((o.seal?1320:1200)-p.measureText(sub))/2,1500,ss,o);}
        }
        if(!author.isEmpty()){p.setTypeface(Typeface.create("serif",Typeface.NORMAL));p.setTextSize(30);outlined(c,p,author+" 著",o.style==2&&o.seal?190:70,1540,30,o);}
        if(o.seal){p.setColor(0xFFD13D35);int top=o.style==2?1470:1375;c.drawRect(70,top,158,top+88,p);String ch=author.isEmpty()?"著":new String(Character.toChars(author.codePointAt(0)));p.setTypeface(Typeface.create("serif",Typeface.NORMAL));p.setTextSize(54);p.setColor(0xFFFFF3D9);p.setStyle(Paint.Style.FILL);c.drawText(ch,114-p.measureText(ch)/2,top+65,p);}
    }
    private static List<String> wrap(String text,Paint paint,float width){List<String> out=new ArrayList<>();StringBuilder line=new StringBuilder();for(int i=0;i<text.length();){int cp=text.codePointAt(i);String next=new String(Character.toChars(cp));i+=Character.charCount(cp);if(line.length()>0&&paint.measureText(line.toString()+next)>width){out.add(line.toString());line.setLength(0);}line.append(next);}if(line.length()>0)out.add(line.toString());return out;}
}
