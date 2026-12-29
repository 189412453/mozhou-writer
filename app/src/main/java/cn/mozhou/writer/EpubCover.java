package cn.mozhou.writer;
import android.content.*;
import android.net.Uri;
import android.graphics.*;
import java.io.*;
import java.util.*;

/** Local-only image import and automatic title typography; no network or model calls. */
public final class EpubCover {
    public static byte[] create(Context context,Uri uri,String title)throws Exception{
        File temp=File.createTempFile("epub-cover-",".image",context.getCacheDir());Bitmap source=null,canvasImage=null;
        try{
            try(InputStream in=context.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temp)){
                if(in==null)throw new Exception("无法读取封面图片。");byte[] buffer=new byte[8192];int n,total=0;while((n=in.read(buffer))!=-1){total+=n;if(total>20*1024*1024)throw new Exception("封面原图不能超过20MB。");out.write(buffer,0,n);}}
            source=ImageDecoder.decodeBitmap(ImageDecoder.createSource(temp),(decoder,info,src)->{int width=info.getSize().getWidth(),height=info.getSize().getHeight();double scale=Math.min(1.0,Math.min(1800.0/width,2400.0/height));decoder.setTargetSize(Math.max(1,(int)(width*scale)),Math.max(1,(int)(height*scale)));decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);});
            canvasImage=Bitmap.createBitmap(1200,1600,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(canvasImage);canvas.drawColor(Color.rgb(25,40,34));Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            float scale=Math.max(1200f/source.getWidth(),1600f/source.getHeight()),w=source.getWidth()*scale,h=source.getHeight()*scale;canvas.drawBitmap(source,null,new RectF((1200-w)/2,(1600-h)/2,(1200+w)/2,(1600+h)/2),paint);
            paint.setShader(new LinearGradient(0,400,0,1600,new int[]{0x00000000,0xDD08150F},null,Shader.TileMode.CLAMP));canvas.drawRect(0,0,1200,1600,paint);paint.setShader(null);paint.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));paint.setColor(Color.WHITE);paint.setShadowLayer(5,0,3,0xCC000000);
            String clean=title.replace('\n',' ').replace('\r',' ').trim();if(clean.isEmpty())clean="未命名作品";List<String> lines=null;float size=90;
            for(;size>=28;size-=2){paint.setTextSize(size);lines=wrap(clean,paint,1040);if(lines.size()*size*1.4f<=760)break;}
            if(size<28)throw new Exception("作品名称过长，无法完整排到封面，请先缩短书名。");float y=1450-(lines.size()-1)*size*1.4f;for(String line:lines){canvas.drawText(line,(1200-paint.measureText(line))/2,y,paint);y+=size*1.4f;}
            ByteArrayOutputStream out=new ByteArrayOutputStream();if(!canvasImage.compress(Bitmap.CompressFormat.JPEG,92,out))throw new Exception("封面生成失败。");return out.toByteArray();
        }catch(ImageDecoder.DecodeException invalid){throw new Exception("封面图片无法解码，请选择可正常查看的 JPEG、PNG 或 WebP 图片。");}finally{if(source!=null)source.recycle();if(canvasImage!=null)canvasImage.recycle();temp.delete();}
    }
    private static List<String> wrap(String text,Paint paint,float width){List<String> out=new ArrayList<>();StringBuilder line=new StringBuilder();for(int i=0;i<text.length();){int cp=text.codePointAt(i);String next=new String(Character.toChars(cp));i+=Character.charCount(cp);if(line.length()>0&&paint.measureText(line.toString()+next)>width){out.add(line.toString());line.setLength(0);}line.append(next);}if(line.length()>0)out.add(line.toString());return out;}
}
