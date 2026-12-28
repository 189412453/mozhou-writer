package cn.mozhou.writer;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.*;
import org.json.*;

/** Billing credentials are separate from model settings and every book/export. */
public final class BillingStore {
    private final SharedPreferences p;
    public BillingStore(Context context){p=context.getSharedPreferences("billing",Context.MODE_PRIVATE);}
    private SecretKey key()throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        if(!store.containsAlias("mozhou.billing")){KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder("mozhou.billing",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());g.generateKey();}
        return (SecretKey)store.getKey("mozhou.billing",null);
    }
    public synchronized boolean configured(){return !p.getString("credentials","").isEmpty();}
    public synchronized BalanceRequest.Credentials credentials()throws Exception{
        String[] parts=p.getString("credentials","").split(":");if(parts.length!=2)throw new Exception("请先配置余额查询 AK/SK。");
        try{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));JSONObject o=new JSONObject(new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),"UTF-8"));return new BalanceRequest.Credentials(o.getString("ak"),o.getString("sk"));}
        catch(Exception e){throw new Exception("本机余额凭据无法解密，请重新填写 AK/SK。");}
    }
    public synchronized void save(String ak,String sk)throws Exception{
        BalanceRequest.Credentials value=new BalanceRequest.Credentials(ak,sk);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        byte[] body=new JSONObject().put("ak",value.ak()).put("sk",value.sk()).toString().getBytes("UTF-8");
        String encrypted=Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(body),Base64.NO_WRAP);
        if(!p.edit().putString("credentials",encrypted).remove("snapshot").remove("identity").commit())throw new Exception("余额凭据保存失败。");
        BalanceRequest.Credentials read=credentials();if(!read.ak().equals(value.ak())||!read.sk().equals(value.sk()))throw new Exception("余额凭据保存校验失败。");
    }
    public synchronized void clear()throws Exception{if(!p.edit().clear().commit())throw new Exception("余额凭据清除失败。");}
    public synchronized BalanceSnapshot snapshot(){try{return BalanceSnapshot.cached(new JSONObject(p.getString("snapshot","")));}catch(Exception e){return null;}}
    public synchronized void snapshot(BalanceSnapshot value)throws Exception{if(!p.edit().putString("snapshot",value.cache().toString()).commit())throw new Exception("余额已返回，但本机缓存保存失败。");}
    public synchronized String expectedAccount(){return p.getString("expectedAccount","");}
    public synchronized void expectedAccount(String value)throws Exception{value=value.trim();if(!value.isEmpty()&&!value.matches("[0-9]{1,24}"))throw new Exception("官网账号 ID 只能填写数字，可留空取消核对。");if(!p.edit().putString("expectedAccount",value).commit())throw new Exception("官网账号 ID 保存失败。");}
    public synchronized void clearIdentity()throws Exception{if(!p.edit().remove("identity").commit())throw new Exception("调用身份缓存清除失败。");}
    public synchronized CallerIdentity identity(){try{return CallerIdentity.cached(new JSONObject(p.getString("identity","")));}catch(Exception e){return null;}}
    public synchronized void identity(CallerIdentity value)throws Exception{if(!p.edit().putString("identity",value.cache().toString()).commit())throw new Exception("身份已返回，但本机缓存保存失败。");}
}
