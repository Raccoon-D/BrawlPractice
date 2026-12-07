package ua.practice.brawl;
import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int CAPTURE=12;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setGravity(Gravity.CENTER); root.setPadding(28,16,28,16);root.setBackgroundColor(0xff11101b);
        TextView title=new TextView(this);title.setText("BRAWL / PRACTICE");title.setTextColor(0xffb393ff);title.setTextSize(25);title.setTypeface(null,Typeface.BOLD);root.addView(title);
        TextView desc=new TextView(this);desc.setText("Експериментальна візуальна підказка для дозволеного тренування з ботами.\nНе натискає кнопки. Кадри аналізуються тільки на телефоні.\nПісля дозволів відкрий тренувальний режим вручну.");desc.setTextColor(Color.WHITE);desc.setGravity(Gravity.CENTER);root.addView(desc);
        Button grant=new Button(this);grant.setText("Дозволити плаваюче меню");root.addView(grant);grant.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))));
        Button start=new Button(this);start.setText("Активувати тренування");root.addView(start);start.setOnClickListener(v->{if(!Settings.canDrawOverlays(this)){Toast.makeText(this,"Спочатку дозволь оверлей",Toast.LENGTH_SHORT).show();return;}MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);startActivityForResult(manager.createScreenCaptureIntent(),CAPTURE);});
        Button stop=new Button(this);stop.setText("Зупинити");root.addView(stop);stop.setOnClickListener(v->stopService(new Intent(this,PracticeService.class)));
        TextView updateStatus=new TextView(this);updateStatus.setTextColor(0xffb393ff);try{updateStatus.setText("Версія додатка: "+getPackageManager().getPackageInfo(getPackageName(),0).versionName);}catch(Exception ignored){}root.addView(updateStatus);
        Button update=new Button(this);update.setText("Оновити");root.addView(update);
        UpdateManager updater=new UpdateManager(this,updateStatus,update);update.setOnClickListener(v->updater.check());
        Button auth=new Button(this);auth.setText("Доступ до оновлень");root.addView(auth);auth.setOnClickListener(v->updater.credentials());
        Button install=new Button(this);install.setText("Встановити завантажене");root.addView(install);install.setOnClickListener(v->updater.install(new java.io.File(getCacheDir(),"update.apk")));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(root);setContentView(scroll);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==CAPTURE&&result==RESULT_OK&&data!=null){Intent i=new Intent(this,PracticeService.class);i.putExtra("result",result);i.putExtra("data",data);startForegroundService(i);moveTaskToBack(true);}}
}
