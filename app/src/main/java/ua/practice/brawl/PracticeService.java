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
    private Handler inferenceHandler;
    private MlKitDetector mlkit;
    private Bitmap frameBitmap;
    private long retryAfter;
    private int consecutiveErrors;
    private int[] pixels;
    private static final int NOTIFY=11;
    private static final long MIN_ANALYSIS_INTERVAL_MS=33;
    record Snapshot(List<MlKitDetector.Box> boxes) {}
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
                    mlkit=new MlKitDetector();
                    frameBitmap=Bitmap.createBitmap(cw,ch,Bitmap.Config.ARGB_8888);
                    if(!running)return;
                    main.post(()->{if(running&&status!=null)status.setText("ML Kit: ініціалізація моделі…");});
                    reader.setOnImageAvailableListener(r->process(r),background);
                }catch(Exception|LinkageError e){
                    android.util.Log.e("PracticeCapture","Model initialization failed",e);
                    main.post(()->{if(running){Toast.makeText(this,"ML Kit: "+e.getMessage(),Toast.LENGTH_LONG).show();stopSelf();}});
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
        status=label("Запуск ML Kit…",0xffaaa2bb,10);body.addView(status);
        Switch outline=new Switch(this);outline.setText("Рамки ML Kit");outline.setTextSize(12);outline.setTextColor(Color.WHITE);outline.setChecked(true);outline.setThumbTintList(tint(0xffc3a8ff,0xff77727f));outline.setTrackTintList(tint(0xff7052ad,0xff3b3546));body.addView(outline);outline.setOnCheckedChangeListener((v,on)->{outlines=on;guide.invalidate();});
        Switch pred=new Switch(this);pred.setText("Лінія до об’єкта");pred.setTextSize(12);pred.setTextColor(Color.WHITE);pred.setChecked(true);pred.setThumbTintList(tint(0xffc3a8ff,0xff77727f));pred.setTrackTintList(tint(0xff7052ad,0xff3b3546));body.addView(pred);pred.setOnCheckedChangeListener((v,on)->{prediction=on;guide.invalidate();});
        TextView info=label("Capture — кадри захоплення. Analysis — кадри аналізу. FPS і пінг самої гри недоступні.",0xff938b9e,9);body.addView(info);
        TextView stop=label("ЗУПИНИТИ",0xffffc6d1,11);stop.setTypeface(null,Typeface.BOLD);stop.setGravity(Gravity.CENTER);stop.setBackground(bg(0xff34222c,0xff573543));LinearLayout.LayoutParams stopP=new LinearLayout.LayoutParams(-1,dp(34));stopP.topMargin=dp(7);body.addView(stop,stopP);stop.setOnClickListener(v->stopSelf());
        body.setVisibility(View.GONE);wm.addView(panel,p);
    }
    private void process(ImageReader r){
        try{
            try(Image im=r.acquireLatestImage()){
                if(im==null||!running||mlkit==null||frameBitmap==null)return;
                long now=SystemClock.elapsedRealtime();
                if(statsStart==0)statsStart=now;
                capturedFrames++;
                if(now-statsStart>=1000){
                    long elapsed=now-statsStart;captureFps=Math.round(capturedFrames*1000f/elapsed);analysisFps=Math.round(analyzedFrames*1000f/elapsed);
                    capturedFrames=0;analyzedFrames=0;statsStart=now;
                    main.post(()->{if(telemetry!=null&&running)telemetry.setText("Capture "+captureFps+"  •  ML "+analysisFps+"  •  Ping —");});
                }
                if(now<retryAfter||now-lastFrame<MIN_ANALYSIS_INTERVAL_MS)return;
                lastFrame=now;
                Image.Plane plane=im.getPlanes()[0];ByteBuffer b=plane.getBuffer();int row=plane.getRowStride(),stride=plane.getPixelStride();
                if(stride<3)return;
                for(int y=0;y<ch;y++)for(int x=0;x<cw;x++){
                    int i=y*row+x*stride;
                    if(i+2>=b.limit())return;
                    pixels[y*cw+x]=0xff000000|((b.get(i)&255)<<16)|((b.get(i+1)&255)<<8)|(b.get(i+2)&255);
                }
            }
            // Keep only the latest frame; the worker never submits overlapping inference requests.
            frameBitmap.setPixels(pixels,0,cw,0,0,cw,ch);
            long begin=SystemClock.elapsedRealtime();
            List<MlKitDetector.Box> boxes=mlkit.detect(frameBitmap);
            consecutiveErrors=0;analyzedFrames++;
            Snapshot snapshot=new Snapshot(boxes);
            final String diagnostic="ML Kit · "+boxes.size()+" об’єктів · "+(SystemClock.elapsedRealtime()-begin)+" мс";
            main.post(()->{if(guide!=null&&running){guide.snapshot=snapshot;guide.invalidate();status.setText(diagnostic);}});
        }catch(Exception e){
            if(!running)return;
            consecutiveErrors++;
            retryAfter=SystemClock.elapsedRealtime()+Math.min(5000,500L*consecutiveErrors);
            android.util.Log.w("PracticeCapture","ML Kit inference unavailable",e);
            String detail=e.getCause()!=null?e.getCause().getMessage():e.getMessage();
            final String message="ML Kit: "+(detail==null?"очікування моделі":detail);
            main.post(()->{if(running&&guide!=null){guide.snapshot=null;guide.invalidate();status.setText(message);}});
        }
    }
    private final class GuideView extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);Snapshot snapshot;
        GuideView(){super(PracticeService.this);setBackgroundColor(Color.TRANSPARENT);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);Snapshot s=snapshot;
            if(s==null||cw<=0||ch<=0)return;
            float sx=getWidth()/(float)cw,sy=getHeight()/(float)ch;
            MlKitDetector.Box nearest=null;double best=Double.POSITIVE_INFINITY;
            c.save();c.clipRect(0,0,getWidth(),getHeight());
            for(MlKitDetector.Box b:s.boxes()){
                boolean central=MlKitDetector.isCentral(b,cw,ch);
                if(outlines){
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));
                    paint.setColor(central?0xff8ee3ab:0xffb4d8ff);
                    c.drawRect(b.left()*sx,b.top()*sy,b.right()*sx,b.bottom()*sy,paint);
                    if(b.trackingId()!=null){
                        paint.setStyle(Paint.Style.FILL);paint.setTextSize(dp(10));
                        c.drawText("ID "+b.trackingId(),b.left()*sx,Math.max(dp(12),b.top()*sy-dp(3)),paint);
                    }
                }
                if(!central){
                    double dist=Math.hypot(b.centerX()-cw*.5,b.centerY()-ch*.5);
                    if(dist<best){best=dist;nearest=b;}
                }
            }
            if(prediction&&nearest!=null){
                float x=nearest.centerX()*sx,y=nearest.centerY()*sy;
                paint.setColor(0xbaff536c);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));
                c.drawLine(getWidth()/2f,getHeight()/2f,x,y,paint);
                paint.setColor(0xffff536c);c.drawCircle(x,y,dp(8),paint);
                paint.setStyle(Paint.Style.FILL);c.drawCircle(x,y,dp(3),paint);
            }
            c.restore();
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
                if(mlkit!=null){try{mlkit.close();}catch(Exception e){android.util.Log.w("PracticeCapture","Close failed",e);}mlkit=null;}
                if(frameBitmap!=null){frameBitmap.recycle();frameBitmap=null;}
            });
            worker.quitSafely();
        }else if(reader!=null)reader.close();
        if(wm!=null){try{if(guide!=null)wm.removeView(guide);}catch(Exception ignored){}try{if(panel!=null)wm.removeView(panel);}catch(Exception ignored){}}
        guide=null;panel=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
