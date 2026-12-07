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
    private UpdateManager updater;
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private android.graphics.drawable.GradientDrawable shape(int fill,int border){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(12));d.setStroke(dp(1),border);return d;}
    private Button action(LinearLayout parent,String title,boolean primary){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(0xfff0eaff);b.setTextSize(13);b.setBackground(shape(primary?0xff6743a5:0xff252131,primary?0xff9b77e5:0xff433951));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(42));lp.topMargin=dp(6);parent.addView(b,lp);return b;}
    private TextView text(LinearLayout parent,String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);parent.addView(t);return t;}
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(16),dp(12),dp(16),dp(12));root.setBackgroundColor(0xff11101b);
        TextView title=text(root,"BRAWL / PRACTICE",22,0xffc5adff);title.setTypeface(null,Typeface.BOLD);
        text(root,"Експериментальний режим • лише дозволене тренування",11,0xffaaa2ba);
        LinearLayout columns=new LinearLayout(this);columns.setOrientation(0);root.addView(columns);
        LinearLayout left=new LinearLayout(this);left.setOrientation(1);left.setPadding(dp(10),dp(8),dp(10),dp(10));left.setBackground(shape(0xff1a1724,0xff383045));
        LinearLayout right=new LinearLayout(this);right.setOrientation(1);right.setPadding(dp(10),dp(8),dp(10),dp(10));right.setBackground(shape(0xff1a1724,0xff383045));
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,-2,1);l.topMargin=dp(9);l.rightMargin=dp(6);columns.addView(left,l);LinearLayout.LayoutParams r=new LinearLayout.LayoutParams(0,-2,1);r.topMargin=dp(9);r.leftMargin=dp(6);columns.addView(right,r);
        text(left,"СЕСІЯ",12,0xffc5adff);
        Button grant=action(left,"Дозвіл на плаваюче меню",false);grant.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))));
        Button start=action(left,"Активувати",true);start.setOnClickListener(v->{if(!Settings.canDrawOverlays(this)){Toast.makeText(this,"Спочатку дозволь оверлей",Toast.LENGTH_SHORT).show();return;}MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);startActivityForResult(manager.createScreenCaptureIntent(),CAPTURE);});
        action(left,"Зупинити",false).setOnClickListener(v->stopService(new Intent(this,PracticeService.class)));
        TextView network=text(left,"Мережа: не перевірено",11,0xffb6a2df);
        Button net=action(left,"Перевірити мережу (GitHub)",false);
        net.setOnClickListener(v->{net.setEnabled(false);network.setText("Перевірка…");new Thread(()->{String result;try{java.net.InetAddress address=java.net.InetAddress.getByName("api.github.com");long begin=android.os.SystemClock.elapsedRealtime();try(java.net.Socket socket=new java.net.Socket()){socket.connect(new java.net.InetSocketAddress(address,443),3000);}result="TCP до GitHub: "+(android.os.SystemClock.elapsedRealtime()-begin)+" мс";}catch(Exception e){result="Мережа: немає відповіді";}final String value=result;runOnUiThread(()->{if(!isDestroyed()){network.setText(value);net.setEnabled(true);}});},"network-test").start();});
        text(left,"Це не пінг сервера гри.",10,0xff938b9e);
        action(left,"Локальний тест графіки",false).setOnClickListener(v->showPreview());
        text(right,"ОНОВЛЕННЯ",12,0xffc5adff);
        TextView updateStatus=text(right,"Версія додатка",12,0xffc5adff);try{updateStatus.setText("Версія "+getPackageManager().getPackageInfo(getPackageName(),0).versionName);}catch(Exception ignored){}
        Button update=action(right,"Оновити",true);
        updater=new UpdateManager(this,updateStatus,update);update.setOnClickListener(v->updater.check());
        action(right,"Доступ до оновлень",false).setOnClickListener(v->updater.credentials());
        action(right,"Встановити завантажене",false).setOnClickListener(v->updater.install(new java.io.File(getCacheDir(),"update.apk")));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(root);setContentView(scroll);
    }
    private void showPreview(){
        LinearLayout body=new LinearLayout(this);body.setOrientation(1);
        PreviewView preview=new PreviewView(this);
        int height=Math.max(dp(100),getResources().getDisplayMetrics().heightPixels/2);
        body.addView(preview,new LinearLayout.LayoutParams(-1,height));
        LinearLayout toggles=new LinearLayout(this);toggles.setOrientation(0);
        Switch contour=new Switch(this);contour.setText("Контур");contour.setChecked(true);
        Switch route=new Switch(this);route.setText("Лінія");route.setChecked(true);
        toggles.addView(contour,new LinearLayout.LayoutParams(0,-2,1));
        toggles.addView(route,new LinearLayout.LayoutParams(0,-2,1));
        contour.setOnCheckedChangeListener((b,on)->preview.setContours(on));
        route.setOnCheckedChangeListener((b,on)->preview.setRoute(on));
        body.addView(toggles);
        new android.app.AlertDialog.Builder(this).setTitle("Локальний тест • без захоплення екрана").setView(body).setPositiveButton("Закрити",null).show();
    }
    @Override protected void onStart(){super.onStart();if(updater!=null)updater.onForeground();}
    @Override protected void onStop(){if(updater!=null)updater.onBackground();super.onStop();}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==CAPTURE&&result==RESULT_OK&&data!=null){Intent i=new Intent(this,PracticeService.class);i.putExtra("result",result);i.putExtra("data",data);startForegroundService(i);moveTaskToBack(true);}}
}
