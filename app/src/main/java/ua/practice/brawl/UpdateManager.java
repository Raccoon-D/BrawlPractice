package ua.practice.brawl;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import androidx.core.content.ContextCompat;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Arrays;
import org.json.*;

final class UpdateManager {
    static final String API="https://api.github.com/repos/Raccoon-D/BrawlPractice/releases/latest";
    private static final String APK_NAME="update.apk";
    private static final long LIMIT=150L*1024*1024;
    private final Activity a;
    private final TextView status;
    private final Button button;
    private final DownloadManager dm;
    private final SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean foreground,busy,receiverRegistered,progressHidden;
    private MainActivity.UpdateProgress progress;
    private final BroadcastReceiver completion=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            long id=intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID,-1);
            if(DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())&&id!=-1&&id==downloadId()&&foreground)pollDownload(false);
        }
    };
    private long lastAutomaticCheck=-1;
    private AlertDialog updateDialog;
    private final Runnable poll=()->pollDownload(false);
    UpdateManager(Activity a,TextView status,Button button){
        this.a=a;this.status=status;this.button=button;
        dm=(DownloadManager)a.getSystemService(Context.DOWNLOAD_SERVICE);
        prefs=a.getSharedPreferences("apk_updates",Context.MODE_PRIVATE);
    }
    void onForeground(){
        foreground=true;progressHidden=false;
        if(!receiverRegistered){
            try{ContextCompat.registerReceiver(a,completion,new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),ContextCompat.RECEIVER_EXPORTED);receiverRegistered=true;}
            catch(RuntimeException e){android.util.Log.w("BrawlUpdates","Receiver unavailable; using polling",e);}
        }
        if(downloadId()!=-1){pollDownload(false);return;}
        long now=SystemClock.elapsedRealtime();
        if(lastAutomaticCheck<0||now-lastAutomaticCheck>=10000){lastAutomaticCheck=now;check(true);}
    }
    void onBackground(){
        foreground=false;handler.removeCallbacks(poll);hideProgress();
        if(receiverRegistered){a.unregisterReceiver(completion);receiverRegistered=false;}
        if(updateDialog!=null){updateDialog.dismiss();updateDialog=null;}
    }
    private void ui(Runnable r){a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed())r.run();});}
    private void message(String s,boolean toast){
        ui(()->{status.setText(s);if(toast&&foreground)Toast.makeText(a,s,Toast.LENGTH_LONG).show();});
    }
    private void setBusy(boolean b){busy=b;button.setEnabled(!b);}
    private long downloadId(){return prefs.getLong("id",-1);}
    private File apkFile()throws IOException{
        File dir=new File(a.getCacheDir(),"updates");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Кэш недоступен");
        return new File(dir,APK_NAME);
    }
    private void showProgress(String title,int percent){
        status.setText(title+" "+percent+"%");
        if(!foreground||progressHidden)return;
        if(progress==null)progress=new MainActivity.UpdateProgress(a,()->{progressHidden=true;hideProgress();});
        progress.show(title,percent);
    }
    private void hideProgress(){if(progress!=null){progress.dismiss();progress=null;}}
    private boolean wantsInstall(){return prefs.getBoolean("auto_install",false);}
    private long installedVersion()throws Exception{return version(a.getPackageManager().getPackageInfo(a.getPackageName(),0));}
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private static String error(Exception e){return "Обновление: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}
    void check(){progressHidden=false;check(false);}
    private void check(boolean automatic){
        if(busy||updateDialog!=null)return;
        if(downloadId()!=-1){pollDownload(!automatic);return;}
        setBusy(true);status.setText("Проверка GitHub Releases…");
        new Thread(()->{
            try{
                long installed=installedVersion();
                JSONObject release;
                try{release=new JSONObject(readRelease());}
                catch(IOException e){if("HTTP 404".equals(e.getMessage())){message("Подписанный релиз пока не опубликован",!automatic);return;}throw e;}
                JSONArray assets=release.getJSONArray("assets");
                JSONObject selected=null;long newest=installed;boolean hasApk=false;
                for(int i=0;i<assets.length();i++){
                    JSONObject asset=assets.getJSONObject(i);String name=asset.optString("name");
                    if(!name.matches("BrawlPractice-[0-9]+\\.apk"))continue;
                    long code;
                    try{code=Long.parseLong(name.substring(14,name.length()-4));}catch(NumberFormatException e){continue;}
                    long size=asset.optLong("size",-1);
                    if(size<=0||size>LIMIT||!validDownloadUrl(asset.optString("browser_download_url")))continue;
                    hasApk=true;if(code>newest){selected=asset;newest=code;}
                }
                if(selected==null){message(hasApk?"У вас последняя версия":"В релизе нет подходящего APK",!automatic);return;}
                final JSONObject asset=selected;final long code=newest;
                final String tag=release.optString("tag_name","новая версия");
                ui(()->{
                    setBusy(false);
                    if(!foreground||updateDialog!=null)return;
                    status.setText("Доступно обновление "+tag);
                    updateDialog=new AlertDialog.Builder(a).setTitle("Доступно обновление")
                        .setMessage("Версия "+tag+"\nРазмер: "+asset.optLong("size")/1024+" КБ")
                        .setPositiveButton("Скачать",(d,w)->enqueue(asset,code))
                        .setNegativeButton("Позже",null).create();
                    updateDialog.setOnDismissListener(d->updateDialog=null);updateDialog.show();
                });
            }catch(Exception e){message(error(e),!automatic);}
            finally{ui(()->setBusy(false));}
        },"release-check").start();
    }
    private static boolean validDownloadUrl(String url){
        try{
            URI u=new URI(url);
            return "https".equals(u.getScheme())&&"github.com".equalsIgnoreCase(u.getHost())&&u.getUserInfo()==null
                &&u.getPath().startsWith("/Raccoon-D/BrawlPractice/releases/download/");
        }catch(Exception e){return false;}
    }
    private static String readRelease()throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(API).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);
        c.setRequestProperty("Accept","application/vnd.github+json");
        c.setRequestProperty("User-Agent","BrawlPractice-Updater");
        try{
            int code=c.getResponseCode();
            if(code!=200)throw new IOException("HTTP "+code);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;
                while((n=in.read(b))!=-1){if(out.size()+n>2000000)throw new IOException("Слишком большой ответ GitHub");out.write(b,0,n);}
                return out.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
    private void enqueue(JSONObject asset,long code){
        if(busy||downloadId()!=-1)return;
        try{
            if(dm==null)throw new IOException("Системный менеджер загрузок недоступен");
            String url=asset.optString("browser_download_url");long size=asset.optLong("size",-1);
            if(!validDownloadUrl(url)||size<=0||size>LIMIT)throw new IOException("Некорректный релиз");
            File file=apkFile();
            if(file.exists()&&!file.delete())throw new IOException("Не удалось удалить старую загрузку");
            DownloadManager.Request request=new DownloadManager.Request(Uri.parse(url))
                .setTitle("BrawlPractice "+code)
                .setDescription("Загрузка обновления")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setAllowedOverRoaming(false);
            long id=dm.enqueue(request);
            if(!prefs.edit().clear().putLong("id",id).putLong("version",code).putLong("size",size).putBoolean("auto_install",true).putString("digest",asset.optString("digest","")).commit()){
                dm.remove(id);throw new IOException("Не удалось сохранить ID загрузки");
            }
            showProgress("Загрузка обновления...",0);pollDownload(false);
        }catch(Exception e){message(error(e),true);}
    }
    private void pollDownload(boolean userRequested){
        if(busy)return;
        handler.removeCallbacks(poll);
        long id=downloadId();if(id==-1)return;
        try{
            if(installedVersion()>=prefs.getLong("version",Long.MAX_VALUE)){
                clearDownload();if(userRequested)check(false);else check(true);return;
            }
            if(prefs.getBoolean("cached",false)){
                if(!apkFile().isFile()){clearDownload();message("Кэш очищен. Скачайте обновление заново",true);return;}
                if(userRequested||wantsInstall())verifyAndInstall(id);
                else status.setText("APK скачан. Нажмите «Установить скачанное»");
                return;
            }
            if(dm==null)throw new IOException("Системный менеджер загрузок недоступен");
            try(Cursor c=dm.query(new DownloadManager.Query().setFilterById(id))){
                if(c==null||!c.moveToFirst()){clearDownload();message("Загрузка не найдена. Нажмите «Обновить»",true);return;}
                int state=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                if(state==DownloadManager.STATUS_FAILED){
                    int reason=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                    clearDownload();message("Ошибка загрузки Android: "+reason,true);return;
                }
                if(state==DownloadManager.STATUS_SUCCESSFUL){
                    showProgress("Проверка обновления...",100);
                    verifyAndInstall(id);
                    return;
                }
                long received=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long expected=prefs.getLong("size",-1);
                if(received>expected||received>LIMIT){clearDownload();message("Некорректный размер загрузки",true);return;}
                int percent=expected>0?(int)Math.min(100,received*100/expected):0;
                showProgress(state==DownloadManager.STATUS_PAUSED?"Загрузка приостановлена...":"Загрузка обновления...",percent);
            }
            if(foreground)handler.postDelayed(poll,800);
        }catch(Exception e){hideProgress();message(error(e),true);}
    }
    void installDownloaded(){
        if(downloadId()==-1){message("Сначала скачайте обновление",true);return;}
        progressHidden=false;pollDownload(true);
    }
    private void verifyAndInstall(long id){
        setBusy(true);showProgress("Проверка обновления...",100);
        final long expectedVersion=prefs.getLong("version",-1),expectedSize=prefs.getLong("size",-1);
        final String digest=prefs.getString("digest","");
        new Thread(()->{
            try{
                File file=apkFile();
                if(expectedSize<=0||expectedSize>LIMIT)throw new IOException("Недопустимый размер APK");
                if(!prefs.getBoolean("cached",false)){
                    File part=new File(file.getParentFile(),"update.apk.part");
                    try{
                        try(ParcelFileDescriptor fd=dm.openDownloadedFile(id);InputStream in=new FileInputStream(fd.getFileDescriptor());OutputStream out=new FileOutputStream(part)){
                            byte[] buffer=new byte[65536];long total=0;int n;
                            while((n=in.read(buffer))!=-1){total+=n;if(total>expectedSize||total>LIMIT)throw new IOException("Некорректный размер APK");out.write(buffer,0,n);}
                            if(total!=expectedSize)throw new IOException("Неполная загрузка");
                        }
                        if(file.exists()&&!file.delete())throw new IOException("Не удалось очистить кэш");
                        if(!part.renameTo(file))throw new IOException("Не удалось сохранить APK в кэш");
                    }finally{part.delete();}
                }
                if(!file.isFile()||file.length()!=expectedSize||expectedSize<=0||expectedSize>LIMIT)
                    throw new IOException("Размер APK не совпадает");
                if(digest!=null&&digest.startsWith("sha256:")){
                    MessageDigest sha=MessageDigest.getInstance("SHA-256");
                    try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)sha.update(b,0,n);}
                    StringBuilder hex=new StringBuilder();for(byte x:sha.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",x&255));
                    if(!digest.substring(7).equalsIgnoreCase(hex.toString()))throw new IOException("Контрольная сумма не совпадает");
                }
                PackageManager pm=a.getPackageManager();
                PackageInfo local=pm.getPackageInfo(a.getPackageName(),PackageManager.GET_SIGNATURES);
                PackageInfo apk=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNATURES);
                if(apk==null||!a.getPackageName().equals(apk.packageName)||version(apk)!=expectedVersion||version(apk)<=version(local))
                    throw new IOException("Неверный пакет или версия APK");
                if(local.signatures==null||apk.signatures==null||!Arrays.equals(local.signatures,apk.signatures))
                    throw new IOException("Подпись APK не совпадает с установленной версией");
                if(!prefs.edit().putBoolean("cached",true).commit())throw new IOException("Не удалось сохранить статус APK");
                try{dm.remove(id);}catch(Exception e){android.util.Log.w("BrawlUpdates","Download cleanup failed",e);}
                ui(()->{if(downloadId()!=id)return;status.setText("APK проверен");if(foreground){showProgress("Установка...",100);prefs.edit().putBoolean("auto_install",false).apply();openInstaller(file);}});
            }catch(Exception e){ui(()->{if(downloadId()==id)clearDownload();message(error(e),true);});}
            finally{ui(()->setBusy(false));}
        },"verify-apk").start();
    }
    private void openInstaller(File file){
        try{
            if(!a.getPackageManager().canRequestPackageInstalls()){
                hideProgress();
                new AlertDialog.Builder(a).setTitle("Установка обновления")
                    .setMessage("Android требует разрешение на установку APK. Если устройство не разрешает установку, не обходите его ограничения. После разрешения нажмите «Установить скачанное».")
                    .setPositiveButton("Настройки",(d,w)->{
                        try{a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));}
                        catch(Exception e){message(error(e),true);}
                    }).setNegativeButton("Отмена",null).show();return;
            }
            Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".updates",file);
            Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(i);hideProgress();
        }catch(Exception e){hideProgress();message(error(e),true);}
    }
    private void clearDownload(){
        handler.removeCallbacks(poll);long id=downloadId();prefs.edit().clear().commit();hideProgress();
        if(dm!=null&&id!=-1){try{dm.remove(id);}catch(Exception ignored){}}
        try{File f=apkFile();if(f.exists())f.delete();new File(f.getParentFile(),"update.apk.part").delete();}catch(Exception ignored){}
    }
}
