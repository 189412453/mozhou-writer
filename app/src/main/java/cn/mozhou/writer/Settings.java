package cn.mozhou.writer;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.*;
import java.net.*;

public final class Settings {
    public static final String DEFAULT_BASE="https://ark.cn-beijing.volces.com/api/v3";
    public static final String DEFAULT_UPDATE="https://github.com/189412453/mozhou-writer/releases/latest/download/update.json";
    private final SharedPreferences p;
    public Settings(Context c){p=c.getSharedPreferences("settings",Context.MODE_PRIVATE);}
    public String base(){return p.getString("base",DEFAULT_BASE);}
    public String model(){return p.getString("model","");}
    public String update(){return p.getString("update",DEFAULT_UPDATE);}
    public int maxTokens(){return p.getInt("maxTokens",8192);}
    public boolean disableThinking(){return p.getBoolean("disableThinking",false);}
    public synchronized ApiRequest request()throws Exception{return new ApiRequest(base(),model(),key(),disableThinking());}
    public boolean persistentNotification(){return p.getBoolean("persistentNotification",true);}
    public void setPersistentNotification(boolean enabled){p.edit().putBoolean("persistentNotification",enabled).commit();}
    public boolean rootKeepAlive(){return p.getBoolean("rootKeepAlive",false);}
    public String selected(){return p.getString("selected","");}
    public void select(String id){p.edit().putString("selected",id).apply();}
    public static void https(String value)throws Exception {
        URL u=new URL(value);if(!"https".equals(u.getProtocol())||u.getHost().isEmpty()||u.getUserInfo()!=null||u.getRef()!=null)throw new Exception("请使用有效的 HTTPS 地址，地址中不能带账号密码或片段。");
    }
    private SecretKey secret()throws Exception{
        KeyStore k=KeyStore.getInstance("AndroidKeyStore");k.load(null);
        if(!k.containsAlias("mozhou.api")){
            KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder("mozhou.api",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());g.generateKey();
        }
        return (SecretKey)k.getKey("mozhou.api",null);
    }
    public String key()throws Exception{
        String blob=p.getString("key","");if(blob.isEmpty())return "";
        String[] a=blob.split(":");Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,secret(),new GCMParameterSpec(128,Base64.decode(a[0],Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(a[1],Base64.NO_WRAP)),"UTF-8");
    }
    public synchronized void save(String base,String model,String newKey,String update,int max,boolean thinking)throws Exception{save(base,model,newKey,update,max,thinking,persistentNotification(),rootKeepAlive());}
    public synchronized void save(String base,String model,String newKey,String update,int max,boolean thinking,boolean persistent,boolean root)throws Exception{
        base=base.trim().replaceAll("/+$","");https(base);if(!update.trim().isEmpty())https(update.trim());
        if(base.contains("?")||base.endsWith("/chat/completions"))throw new Exception("API 地址请填到 /api/v3，不要追加 /chat/completions 或查询参数。");
        if(model.trim().isEmpty())throw new Exception("请填写已开通的模型 ID / 接入点 ID。");
        if(max<1024||max>32768)throw new Exception("输出 Token 上限须为 1024—32768，并且不能超过模型限制。");
        SharedPreferences.Editor e=p.edit().putString("base",base).putString("model",model.trim()).putString("update",update.trim()).putInt("maxTokens",max).putBoolean("disableThinking",thinking).putBoolean("persistentNotification",persistent).putBoolean("rootKeepAlive",root);
        newKey=Credentials.key(newKey);
        if(!newKey.isEmpty()){
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,secret());
            e.putString("key",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(newKey.trim().getBytes("UTF-8")),Base64.NO_WRAP));
        }
        if(!e.commit())throw new Exception("设置保存失败。");
        if(!newKey.isEmpty()&&!newKey.equals(key()))throw new Exception("新 Key 保存后读取不一致，已停止测试，请重新粘贴保存。");
    }
}
