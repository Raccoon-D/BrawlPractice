package ua.practice.brawl;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.util.Base64;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

final class UpdateManager {
    static final String API="https://api.github.com/repos/Raccoon-D/BrawlPractice/releases/latest";
    private static final String KEY="brawl_release_read_token";
    private static final long LIMIT=150L*1024*1024;
    private final Activity a;
    private final TextView status;
    private final Button button;
    private boolean busy, foreground;
    private AlertDialog updateDialog;
    private long lastAutomaticCheck=-1;
    void onForeground(){foreground=true;long now=SystemClock.elapsedRealtime();if(lastAutomaticCheck<0||now-lastAutomaticCheck>=10000){lastAutomaticCheck=now;check(true);}}
    void onBackground(){foreground=false;if(updateDialog!=null){updateDialog.dismiss();updateDialog=null;}}
    UpdateManager(Activity a,TextView status,Button button){this.a=a;this.status=status;this.button=button;}
    private void ui(Runnable r){a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed())r.run();});}
    private void say(String s){ui(()->status.setText(s));}
    private android.content.SharedPreferences prefs(){return a.getSharedPreferences("updates",Context.MODE_PRIVATE);}
    private javax.crypto.SecretKey key() throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        java.security.Key old=store.getKey(KEY,null);if(old!=null)return (javax.crypto.SecretKey)old;
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());return g.generateKey();
    }
    private void save(String value)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        prefs().edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)).putString("value",Base64.encodeToString(c.doFinal(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)),Base64.NO_WRAP)).apply();
    }
    private String token()throws Exception{
        String v=prefs().getString("value",null);if(v==null)return "";
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs().getString("iv",""),Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(v,Base64.NO_WRAP)),java.nio.charset.StandardCharsets.UTF_8);
    }
    void credentials(){
        EditText input=new EditText(a);input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);input.setHint("GitHub read-only token");
        new AlertDialog.Builder(a).setTitle("Доступ до приватних оновлень").setMessage("Локально введи fine-grained токен тільки для BrawlPractice з Contents: Read. Не надсилай його в чат. Порожній токен підходить лише для публічних релізів.").setView(input).setPositiveButton("Зберегти",(d,w)->{try{save(input.getText().toString().trim());status.setText("Доступ збережено на цьому телефоні");check();}catch(Exception e){status.setText("Не вдалося зберегти доступ");}}).setNegativeButton("Скасувати",null).setNeutralButton("Видалити",(d,w)->{prefs().edit().clear().apply();status.setText("Доступ видалено");}).show();
    }
    void check(){check(false);}
    private void check(boolean automatic){
        if(busy||updateDialog!=null)return;busy=true;button.setEnabled(false);if(!automatic)status.setText("Перевірка версії…");
        new Thread(()->{try{
            String t=token();if(t.isEmpty()){say("Для приватних оновлень потрібен доступ лише для читання.");return;}try{read("https://api.github.com/repos/Raccoon-D/BrawlPractice",t);}catch(Exception e){say("Не вдалося перевірити доступ. Перевір мережу і права токена.");return;}PackageInfo current=a.getPackageManager().getPackageInfo(a.getPackageName(),PackageManager.GET_SIGNATURES);
            long installed=version(current);JSONObject release;try{release=new JSONObject(read(API,t));}catch(IOException e){if(e.getMessage()!=null&&e.getMessage().contains("404")){say("Доступ є. Очікується підписаний реліз.");return;}throw e;}JSONArray assets=release.getJSONArray("assets");JSONObject chosen=null;long newest=installed;
            for(int i=0;i<assets.length();i++){JSONObject x=assets.getJSONObject(i);String n=x.optString("name");if(!n.matches("BrawlPractice-[0-9]+\\.apk"))continue;long v=Long.parseLong(n.substring(14,n.length()-4));if(v>newest){chosen=x;newest=v;}}
            if(chosen==null){say("Встановлена актуальна версія: "+current.versionName);return;}
            final JSONObject asset=chosen;final long code=newest;String tag=release.optString("tag_name","нова версія");
            ui(()->{
                if(!foreground||updateDialog!=null)return;
                status.setText("Доступна версія "+tag);
                updateDialog=new AlertDialog.Builder(a).setTitle("Доступне оновлення").setMessage("Нова версія "+tag+"\nРозмір: "+(asset.optLong("size")/1024)+" КБ\nЗавантаження прямо в додатку.").setPositiveButton("Оновити",(d,w)->download(asset,t,code)).setNegativeButton("Пізніше",null).create();
                updateDialog.setOnDismissListener(d->updateDialog=null);
                updateDialog.show();
                updateDialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xffb69bfa);
                updateDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(0xffb69bfa);
            });
        }catch(Exception e){if(!automatic)say(error(e));}finally{ui(()->{busy=false;button.setEnabled(true);});}},"update-check").start();
    }
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private static String error(Exception e){String s=e.getMessage();return "Оновлення: "+(s==null?"помилка":s);}
    private static HttpURLConnection connect(String address,String token,String accept)throws Exception{
        URL u=new URL(address);for(int i=0;i<6;i++){
            String host=u.getHost().toLowerCase(java.util.Locale.ROOT);
            if(!"https".equals(u.getProtocol())||!(host.equals("api.github.com")||host.equals("github.com")||host.endsWith(".githubusercontent.com")))throw new IOException("Невідомий сервер оновлення");
            HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestProperty("Accept",accept);c.setRequestProperty("User-Agent","BrawlPractice-Updater");
            if(host.equals("api.github.com")&&!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);
            int r=c.getResponseCode();if(r>=300&&r<400){String next=c.getHeaderField("Location");c.disconnect();if(next==null)throw new IOException("Некоректне перенаправлення");u=new URL(u,next);continue;}
            if(r!=200){c.disconnect();throw new IOException(r==404?"Реліз відсутній або немає доступу (404)":r==401||r==403?"Перевір доступ до репозиторію ("+r+")":"HTTP "+r);}return c;
        }throw new IOException("Забагато перенаправлень");
    }
    private static String read(String url,String token)throws Exception{
        HttpURLConnection c=connect(url,token,"application/vnd.github+json");try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){out.write(b,0,n);if(out.size()>2000000)throw new IOException("Завелика відповідь");}return out.toString("UTF-8");}finally{c.disconnect();}
    }
    private void download(JSONObject asset,String token,long version){
        if(busy)return;busy=true;button.setEnabled(false);File f=new File(a.getCacheDir(),"update.apk.part");File ready=new File(a.getCacheDir(),"update.apk");
        new Thread(()->{try{
            long size=asset.optLong("size",-1),id=asset.optLong("id",-1);if(size<=0||size>LIMIT||id<=0)throw new IOException("Некоректний розмір APK");
            String url="https://api.github.com/repos/Raccoon-D/BrawlPractice/releases/assets/"+id;
            HttpURLConnection c=connect(url,token,"application/octet-stream");MessageDigest sha=MessageDigest.getInstance("SHA-256");long total=0;int last=-1;
            try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){total+=n;if(total>size||total>LIMIT)throw new IOException("Розмір APK не збігається");sha.update(b,0,n);out.write(b,0,n);int p=(int)(total*100/size);if(p!=last){last=p;say("Завантаження: "+p+"%");}}}finally{c.disconnect();}
            if(total!=size)throw new IOException("Неповне завантаження");String digest=asset.optString("digest","");if(digest.startsWith("sha256:")){StringBuilder hex=new StringBuilder();for(byte x:sha.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",x&255));if(!digest.substring(7).equalsIgnoreCase(hex.toString()))throw new IOException("Контрольна сума не збігається");}
            PackageManager pm=a.getPackageManager();PackageInfo local=pm.getPackageInfo(a.getPackageName(),PackageManager.GET_SIGNATURES), apk=pm.getPackageArchiveInfo(f.getAbsolutePath(),PackageManager.GET_SIGNATURES);
            if(apk==null||!a.getPackageName().equals(apk.packageName)||version(apk)!=version||version(apk)<=version(local)||local.signatures==null||apk.signatures==null||!Arrays.equals(local.signatures,apk.signatures))throw new IOException("APK має інший підпис, пакет або версію");
            if(!f.renameTo(ready))throw new IOException("Не вдалося зберегти перевірений APK");
            say("Оновлення завантажено");ui(()->{if(foreground)install(ready);});
        }catch(Exception e){f.delete();say(error(e));}finally{ui(()->{busy=false;button.setEnabled(true);});}},"update-download").start();
    }
    void install(File f){
        if(!f.isFile()||f.length()==0){say("Спочатку завантаж нову версію.");return;}
        if(!a.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(a).setTitle("Підтвердження Android").setMessage("Для встановлення власного APK Android потребує дозволу. Після підтвердження повернися та натисни «Встановити завантажене». Не вимикай Play Protect.").setPositiveButton("Налаштування",(d,w)->a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())))).setNegativeButton("Скасувати",null).show();return;
        }
        try{
            PackageManager pm=a.getPackageManager();PackageInfo local=pm.getPackageInfo(a.getPackageName(),PackageManager.GET_SIGNATURES), apk=pm.getPackageArchiveInfo(f.getAbsolutePath(),PackageManager.GET_SIGNATURES);
            if(apk==null||!a.getPackageName().equals(apk.packageName)||version(apk)<=version(local)||local.signatures==null||apk.signatures==null||!Arrays.equals(local.signatures,apk.signatures))throw new IOException("Немає перевіреного нового APK");
            Uri uri=androidx.core.content.FileProvider.getUriForFile(a,a.getPackageName()+".updates",f);Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(uri,"application/vnd.android.package-archive");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);a.startActivity(i);
        }catch(Exception e){say(error(e));}
    }
}
