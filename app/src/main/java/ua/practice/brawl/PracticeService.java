package ua.practice.brawl;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
public class PracticeService extends Service {
    private WindowManager wm;
    private GuideView guide;
    private LinearLayout panel;
    private TextView status, telemetry;
    private long statsStart;
    private int capturedFrames, analyzedFrames;
    private volatile int captureFps, analysisFps;
    private MediaProjection projection;
    private ImageReader reader;
    private VirtualDisplay display;
    private HandlerThread worker;
    private Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean running, outlines=true, prediction=true;
    private int sw,sh,cw,ch;
    private long lastFrame;
    private final Detector.MotionTracker motionTracker=new Detector.MotionTracker();
    private volatile float projectileSpeed=.60f, modelDelay=.08f;
    private Handler inferenceHandler;
    private YoloDetector yolo;
    private int[] pixels;
    private static final int NOTIFY=11;
    private static final long MIN_ANALYSIS_INTERVAL_MS=33;
    record Snapshot(List<YoloDetector.Detection> marks, List<Detector.Mark> colorMarks, Detector.Aim aim) {}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(running)return START_NOT_STICKY;
        if(intent==null||!intent.hasExtra("data")){stopSelf();return START_NOT_STICKY;}
        try {
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("practice","Тренувальний оверлей",NotificationManager.IMPORTANCE_LOW));
            Notification n=new Notification.Builder(this,"practice").setContentTitle("Brawl Practice").setContentText("Екран аналізується локально. Зупинити — у меню.").setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true).build();
            if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFY,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);else startForeground(NOTIFY,n);
            wm=getSystemService(WindowManager.class);
            DisplayMetrics dm=new DisplayMetrics();wm.getDefaultDisplay().getRealMetrics(dm);sw=dm.widthPixels;sh=dm.heightPixels;
            if(sw<=0||sh<=0)throw new IllegalStateException("Не вдалося визначити розмір екрана");
            cw=Math.min(sw,640);ch=Math.round(sh*(cw/(float)sw));pixels=new int[cw*ch];
            worker=new HandlerThread("frame-analysis");worker.start();Handler background=new Handler(worker.getLooper());inferenceHandler=background;
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(intent.getIntExtra("result",0),intent.getParcelableExtra("data"));
            if(projection==null)throw new IllegalStateException("Немає дозволу на запис екрана");
            projection.registerCallback(new MediaProjection.Callback(){@Override public void onStop(){stopSelf();}},main);
            reader=ImageReader.newInstance(cw,ch,PixelFormat.RGBA_8888,2);
            running=true;
            display=projection.createVirtualDisplay("PracticeCapture",cw,ch,dm.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,background);
            makeOverlay();
            background.post(()->{
                if(!running)return;
                try{
                    yolo=new YoloDetector(this);
                    if(!running)return;
                    main.post(()->{if(running&&status!=null)status.setText("Тест: колір · YOLO Mock");});
                    reader.setOnImageAvailableListener(r->process(r),background);
                }catch(Exception|LinkageError e){
                    android.util.Log.e("PracticeCapture","Model initialization failed",e);
                    main.post(()->{if(running){Toast.makeText(this,"YOLO: "+e.getMessage(),Toast.LENGTH_LONG).show();stopSelf();}});
                }
            });
        }catch(Exception e){android.util.Log.e("PracticeCapture","Service startup failed",e);Toast.makeText(this,"Не вдалося запустити: "+e.getClass().getSimpleName()+" — "+e.getMessage(),Toast.LENGTH_LONG).show();stopSelf();}
        return START_NOT_STICKY;
    }
    private android.content.res.ColorStateList tint(int active,int inactive){return new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{active,inactive});}
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int stroke){GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(14));b.setStroke(dp(1),stroke);return b;}
    private TextView label(String s,int color,float size){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);return t;}
    private WindowManager.LayoutParams params(int width,int height,int flags){WindowManager.LayoutParams p=new WindowManager.LayoutParams(width,height,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,flags|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.LEFT;return p;}
    private void makeOverlay(){
        guide=new GuideView();WindowManager.LayoutParams g=params(-1,-1,WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);g.alpha=.68f;
        if(Build.VERSION.SDK_INT>=28)g.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        wm.addView(guide,g);
        panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(12),dp(8),dp(12),dp(9));panel.setBackground(bg(0xf015131c,0xff4e4265));
        WindowManager.LayoutParams p=params(dp(218),-2,0);p.x=dp(9);p.y=dp(22);
        LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading=label("PRACTICE",0xffe7dfff,13);heading.setTypeface(null,Typeface.BOLD);head.addView(heading,new LinearLayout.LayoutParams(0,dp(26),1));
        TextView expand=label("＋",0xffb69bfa,18);expand.setGravity(Gravity.CENTER);head.addView(expand,new LinearLayout.LayoutParams(dp(30),dp(26)));panel.addView(head);
        telemetry=label("Capture —  •  Analysis —  •  Ping —",0xffc5b5e8,10);telemetry.setGravity(Gravity.CENTER_VERTICAL);telemetry.setPadding(dp(7),dp(6),dp(7),dp(6));telemetry.setBackground(bg(0xff25202f,0xff393047));panel.addView(telemetry);
        LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(0,dp(6),0,0);panel.addView(body);
        View.OnClickListener toggle=v->{boolean open=body.getVisibility()!=View.VISIBLE;body.setVisibility(open?View.VISIBLE:View.GONE);expand.setText(open?"−":"＋");};heading.setOnClickListener(toggle);expand.setOnClickListener(toggle);
        status=label("Запуск тестового детектора…",0xffaaa2bb,10);body.addView(status);
        Switch outline=new Switch(this);outline.setText("Рамки (колір, приблизно)");outline.setTextSize(12);outline.setTextColor(Color.WHITE);outline.setChecked(true);outline.setThumbTintList(tint(0xffc3a8ff,0xff77727f));outline.setTrackTintList(tint(0xff7052ad,0xff3b3546));body.addView(outline);outline.setOnCheckedChangeListener((v,on)->{outlines=on;guide.invalidate();});
        Switch pred=new Switch(this);pred.setText("Випередження (модель)");pred.setTextSize(12);pred.setTextColor(Color.WHITE);pred.setChecked(true);pred.setThumbTintList(tint(0xffc3a8ff,0xff77727f));pred.setTrackTintList(tint(0xff7052ad,0xff3b3546));body.addView(pred);pred.setOnCheckedChangeListener((v,on)->{prediction=on;guide.invalidate();});
        TextView speedText=label("Модельна швидкість: 0.60 екрана/с",0xffd4cbdf,10);body.addView(speedText);
        SeekBar speedBar=new SeekBar(this);speedBar.setMax(190);speedBar.setProgress(50);body.addView(speedBar);
        speedBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int value,boolean user){projectileSpeed=(10+value)/100f;speedText.setText(String.format(java.util.Locale.US,"Модельна швидкість: %.2f екрана/с",projectileSpeed));}
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        TextView delayText=label("Модельна затримка: 80 мс",0xffd4cbdf,10);body.addView(delayText);
        SeekBar delayBar=new SeekBar(this);delayBar.setMax(250);delayBar.setProgress(80);body.addView(delayBar);
        delayBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int value,boolean user){modelDelay=value/1000f;delayText.setText("Модельна затримка: "+value+" мс");}
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        TextView info=label("Capture — кадри захоплення. Analysis — кадри аналізу. FPS і пінг самої гри недоступні.",0xff938b9e,9);body.addView(info);
        TextView stop=label("ЗУПИНИТИ",0xffffc6d1,11);stop.setTypeface(null,Typeface.BOLD);stop.setGravity(Gravity.CENTER);stop.setBackground(bg(0xff34222c,0xff573543));LinearLayout.LayoutParams stopP=new LinearLayout.LayoutParams(-1,dp(34));stopP.topMargin=dp(7);body.addView(stop,stopP);stop.setOnClickListener(v->stopSelf());
        body.setVisibility(View.GONE);wm.addView(panel,p);
    }
    private void process(ImageReader r){
        try{
            long frameNanos;
            try(Image im=r.acquireLatestImage()){
                if(im==null||!running||yolo==null)return;
                long now=SystemClock.elapsedRealtime();
                if(statsStart==0)statsStart=now;
                capturedFrames++;
                if(now-statsStart>=1000){
                    long elapsed=now-statsStart;captureFps=Math.round(capturedFrames*1000f/elapsed);analysisFps=Math.round(analyzedFrames*1000f/elapsed);
                    capturedFrames=0;analyzedFrames=0;statsStart=now;
                    main.post(()->{if(telemetry!=null&&running)telemetry.setText("Capture "+captureFps+"  •  Analysis "+analysisFps+"  •  Ping —");});
                }
                if(now-lastFrame<MIN_ANALYSIS_INTERVAL_MS)return;lastFrame=now;
                frameNanos=im.getTimestamp();
                if(frameNanos<=0)frameNanos=SystemClock.elapsedRealtimeNanos();
                Image.Plane plane=im.getPlanes()[0];ByteBuffer b=plane.getBuffer();int row=plane.getRowStride(),stride=plane.getPixelStride();
                if(stride<3)return;
                for(int y=0;y<ch;y++)for(int x=0;x<cw;x++){int i=y*row+x*stride;if(i+2>=b.limit())return;pixels[y*cw+x]=0xff000000|((b.get(i)&255)<<16)|((b.get(i+1)&255)<<8)|(b.get(i+2)&255);}
            }
            long begin=SystemClock.elapsedRealtime();
            List<YoloDetector.Detection> marks=yolo.detect(pixels,cw,ch);
            List<Detector.Mark> colorMarks=marks.isEmpty()?Detector.detect(pixels,cw,ch):java.util.Collections.emptyList();
            analyzedFrames++;
            Detector.Motion motion=motionTracker.update(colorMarks,cw,ch,frameNanos,projectileSpeed*cw,modelDelay);
            final String diagnostic="COLORS · "+colorMarks.size()+" кандидатів · "+motion.state()+" · "+(SystemClock.elapsedRealtime()-begin)+" мс";
            Snapshot snapshot=new Snapshot(marks,colorMarks,motion.aim());
            main.post(()->{if(guide!=null&&running){guide.snapshot=snapshot;guide.invalidate();status.setText(diagnostic);}});
        }catch(Exception e){
            android.util.Log.e("PracticeCapture","Inference failed",e);
            if(running)main.post(()->{if(running&&guide!=null){guide.snapshot=null;guide.invalidate();status.setText("YOLO: "+e.getMessage());stopSelf();}});
        }
    }
    private final class GuideView extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);Snapshot snapshot;
        GuideView(){super(PracticeService.this);setBackgroundColor(Color.TRANSPARENT);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);Snapshot s=snapshot;
            if(s==null||cw<=0||ch<=0)return;
            float sx=getWidth()/(float)cw,sy=getHeight()/(float)ch;
            for(YoloDetector.Detection m:s.marks()){
                if(m.confidence()<=.5f)continue;
                float left=m.x()*sx,top=m.y()*sy,right=(m.x()+m.width())*sx,bottom=(m.y()+m.height())*sy;
                if(outlines){
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));paint.setColor(m.isEnemy()?0xffff536c:0xffb4d8ff);
                    c.drawRect(left,top,right,bottom,paint);
                    paint.setStyle(Paint.Style.FILL);paint.setTextSize(dp(10));
                    c.drawText(m.label()+" "+Math.round(m.confidence()*100)+"%",left,Math.max(dp(12),top-dp(3)),paint);
                }
            }
            for(Detector.Mark m:s.colorMarks()){
                float x=m.x()*sx,y=m.y()*sy;
                if(!Float.isFinite(x)||!Float.isFinite(y)||x<0||x>=getWidth()||y<0||y>=getHeight())continue;
                if(outlines&&m.team()!=3){
                    float radius=Math.max(dp(8),m.width()*sx*.5f);
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));paint.setColor(m.team()==1?0xffff9ca9:0xffb4d8ff);
                    c.drawRoundRect(x-radius,y-radius,x+radius,y+radius,radius*.25f,radius*.25f,paint);
                }
            }
            Detector.Aim aim=s.aim();
            if(prediction&&aim!=null){
                float targetX=aim.x()*sx,targetY=aim.y()*sy;
                if(Float.isFinite(targetX)&&Float.isFinite(targetY)&&targetX>=0&&targetX<getWidth()&&targetY>=0&&targetY<getHeight()){
                    c.save();c.clipRect(0,0,getWidth(),getHeight());
                    paint.setColor(0xbaff536c);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));
                    c.drawLine(getWidth()/2f,getHeight()/2f,targetX,targetY,paint);
                    paint.setColor(0xffff536c);c.drawCircle(targetX,targetY,dp(8),paint);
                    paint.setStyle(Paint.Style.FILL);c.drawCircle(targetX,targetY,dp(3),paint);
                    c.restore();
                }
            }
        }
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        if(!running||wm==null)return;
        DisplayMetrics dm=new DisplayMetrics();wm.getDefaultDisplay().getRealMetrics(dm);
        if(dm.widthPixels!=sw||dm.heightPixels!=sh){
            Toast.makeText(this,"Орієнтація змінилася. Сесію захоплення завершено.",Toast.LENGTH_LONG).show();stopSelf();
        }
    }
    @Override public void onDestroy(){
        running=false;
        if(reader!=null)reader.setOnImageAvailableListener(null,null);
        if(display!=null)display.release();
        if(projection!=null)projection.stop();
        if(inferenceHandler!=null){
            inferenceHandler.post(()->{
                if(reader!=null)reader.close();
                if(yolo!=null){try{yolo.close();}catch(Exception e){android.util.Log.w("PracticeCapture","Close failed",e);}yolo=null;}
            });
            worker.quitSafely();
        }else if(reader!=null)reader.close();
        if(wm!=null){try{if(guide!=null)wm.removeView(guide);}catch(Exception ignored){}try{if(panel!=null)wm.removeView(panel);}catch(Exception ignored){}}
        guide=null;panel=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
