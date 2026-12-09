package ua.practice.brawl;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.*;

public class MainActivity extends Activity {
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
        LinearLayout columns=new LinearLayout(this);columns.setOrientation(1);root.addView(columns);
        LinearLayout left=new LinearLayout(this);left.setOrientation(1);left.setPadding(dp(10),dp(8),dp(10),dp(10));left.setBackground(shape(0xff1a1724,0xff383045));
        LinearLayout right=new LinearLayout(this);right.setOrientation(1);right.setPadding(dp(10),dp(8),dp(10),dp(10));right.setBackground(shape(0xff1a1724,0xff383045));
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.topMargin=dp(12);columns.addView(left,l);LinearLayout.LayoutParams r=new LinearLayout.LayoutParams(-1,-2);r.topMargin=dp(12);columns.addView(right,r);
        text(left,"СЕСІЯ",12,0xffc5adff);
        Button grant=action(left,"Дозвіл на плаваюче меню",false);grant.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))));
        Button start=action(left,"Активувати",true);start.setOnClickListener(v->{if(!Settings.canDrawOverlays(this)){Toast.makeText(this,"Спочатку дозволь оверлей",Toast.LENGTH_SHORT).show();return;}startActivity(new Intent(this,CaptureActivity.class));});
        action(left,"Зупинити",false).setOnClickListener(v->stopService(new Intent(this,PracticeService.class)));
        TextView network=text(left,"Мережа: не перевірено",11,0xffb6a2df);
        Button net=action(left,"Перевірити мережу (GitHub)",false);
        net.setOnClickListener(v->{net.setEnabled(false);network.setText("Перевірка…");new Thread(()->{String result;try{java.net.InetAddress address=java.net.InetAddress.getByName("api.github.com");long begin=android.os.SystemClock.elapsedRealtime();try(java.net.Socket socket=new java.net.Socket()){socket.connect(new java.net.InetSocketAddress(address,443),3000);}result="TCP до GitHub: "+(android.os.SystemClock.elapsedRealtime()-begin)+" мс";}catch(Exception e){result="Мережа: немає відповіді";}final String value=result;runOnUiThread(()->{if(!isDestroyed()){network.setText(value);net.setEnabled(true);}});},"network-test").start();});
        text(left,"Це не пінг сервера гри.",10,0xff938b9e);
        action(left,"Локальний тест графіки",false).setOnClickListener(v->showPreview());
        text(right,"ОНОВЛЕННЯ",12,0xffc5adff);
        TextView updateStatus=text(right,"Версія додатка",12,0xffc5adff);try{updateStatus.setText("Версія "+getPackageManager().getPackageInfo(getPackageName(),0).versionName);}catch(Exception ignored){}
        Button update=action(right,"Обновить приложение",true);
        updater=new UpdateManager(this,updateStatus,update);update.setOnClickListener(v->updater.check());
        text(right,"Публічні оновлення • без токена",11,0xffaaa2ba);
        action(right,"Установить скачанное",false).setOnClickListener(v->updater.installDownloaded());
        title.setOnLongClickListener(v->{updater.check();return true;});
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
    /** Custom game-inspired determinate progress dialog, owned by the foreground Activity. */
    static final class UpdateProgress {
        private final Activity a;
        private final Runnable close;
        private android.app.Dialog dialog;
        private TextView title, percent;
        private ProgressBar bar;
        UpdateProgress(Activity a,Runnable close){this.a=a;this.close=close;}
        private int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
        private android.graphics.drawable.GradientDrawable bg(int fill,int stroke,int radius){
            android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
            d.setColor(fill);d.setStroke(dp(2),stroke);d.setCornerRadius(dp(radius));return d;
        }
        private TextView label(String value,int size,int color){
            TextView t=new TextView(a);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER);
            t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
        }
        void show(String state,int value){
            if(a.isFinishing()||a.isDestroyed())return;
            if(dialog==null){
                dialog=new android.app.Dialog(a);
                dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
                LinearLayout content=new LinearLayout(a);content.setOrientation(1);content.setGravity(Gravity.CENTER);content.setPadding(dp(22),dp(24),dp(22),dp(20));
                content.setBackground(bg(0xff151b37,0xff5678ed,20));
                TextView brand=label("BRAWL / PRACTICE",12,0xff9db9ff);content.addView(brand);
                title=label("Загрузка обновления...",20,0xfff6f7ff);
                LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(12);content.addView(title,tp);
                android.widget.FrameLayout ring=new android.widget.FrameLayout(a);
                LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(134),dp(134));rp.topMargin=dp(22);rp.bottomMargin=dp(16);content.addView(ring,rp);
                bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
                bar.setMax(100);bar.setIndeterminate(false);bar.setProgressDrawable(new RingDrawable(dp(9)));
                ring.addView(bar,new android.widget.FrameLayout.LayoutParams(-1,-1));
                percent=label("0%",28,0xffffffff);ring.addView(percent,new android.widget.FrameLayout.LayoutParams(-1,-1));
                TextView note=label("Проверка и установка через Android",12,0xffaab6d8);content.addView(note);
                Button hide=new Button(a);hide.setText("Свернуть");hide.setAllCaps(false);hide.setTextColor(0xffdce7ff);hide.setBackground(bg(0xff26365e,0xff4861a0,12));
                LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,dp(44));hp.topMargin=dp(20);content.addView(hide,hp);
                hide.setOnClickListener(v->close.run());
                dialog.setContentView(content);dialog.setCancelable(false);dialog.show();
                android.view.Window window=dialog.getWindow();
                if(window!=null){window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));window.setLayout(Math.min(dp(340),a.getResources().getDisplayMetrics().widthPixels-dp(32)),-2);}
            }
            title.setText(state);percent.setText(value+"%");bar.setProgress(value);
        }
        void dismiss(){if(dialog!=null){dialog.dismiss();dialog=null;}}
        private static final class RingDrawable extends android.graphics.drawable.Drawable {
            final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            final float stroke;
            RingDrawable(float stroke){this.stroke=stroke;}
            @Override public void draw(android.graphics.Canvas c){
                android.graphics.RectF r=new android.graphics.RectF(getBounds());r.inset(stroke,stroke);
                p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(stroke);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                p.setColor(0xff35466e);c.drawOval(r,p);p.setColor(0xffffd54f);
                c.drawArc(r,-90,360f*getLevel()/10000f,false,p);
            }
            @Override protected boolean onLevelChange(int level){invalidateSelf();return true;}
            @Override public void setAlpha(int alpha){p.setAlpha(alpha);invalidateSelf();}
            @Override public void setColorFilter(android.graphics.ColorFilter f){p.setColorFilter(f);invalidateSelf();}
            @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
        }
    }
    @Override protected void onStart(){super.onStart();if(updater!=null)updater.onForeground();}
    @Override protected void onStop(){if(updater!=null)updater.onBackground();super.onStop();}
}
