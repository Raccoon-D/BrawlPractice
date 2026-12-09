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
    private volatile boolean noisyFrame;
    private MediaProjection projection;
    private ImageReader reader;
    private VirtualDisplay display;
    private HandlerThread worker;
    private Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean running, outlines=true, prediction=true;
    private volatile float projectileSpeed=.60f, delay=.08f;
    private int sw,sh,cw,ch;
    private long previousTime, lastFrame;
    private List<Detector.Mark> previous=java.util.Collections.emptyList();
    private Detector.Mark previousSelf;
    private float smoothVX,smoothVY;
    private int[] pixels;
    private static final int NOTIFY=11;
    private static final long MIN_ANALYSIS_INTERVAL_MS=33;
    private static final int NOISY_PREDICTION_LIMIT=30;
    record Snapshot(List<Detector.Mark> marks, Detector.Mark self, Detector.Mark target, Detector.Aim aim) {}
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
            worker=new HandlerThread("frame-analysis");worker.start();Handler background=new Handler(worker.getLooper());
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(intent.getIntExtra("result",0),intent.getParcelableExtra("data"));
            if(projection==null)throw new IllegalStateException("Немає дозволу на запис екрана");
            projection.registerCallback(new MediaProjection.Callback(){@Override public void onStop(){stopSelf();}},main);
            reader=ImageReader.newInstance(cw,ch,PixelFormat.RGBA_8888,2);
            running=true;
            display=projection.createVirtualDisplay("PracticeCapture",cw,ch,dm.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,background);
            reader.setOnImageAvailableListener(r->process(r),background);
            makeOverlay();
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
        status=label("Очікування кадрів…",0xffaaa2bb,10);body.addView(status);
        Switch outline=new Switch(this);outline.setText("Контури (наближені)");outline.setTextSize(12);outline.setTextColor(Color.WHITE);outline.setChecked(true);outline.setThumbTintList(tint(0xffc3a8ff,0xff77727f));outline.setTrackTintList(tint(0xff7052ad,0xff3b3546));body.addView(outline);outline.setOnCheckedChangeListener((v,on)->{outlines=on;guide.invalidate();});
        Switch pred=new Switch(this);pred.setText("Маркер випередження");pred.setTextSize(12);pred.setTextColor(Color.WHITE);pred.setChecked(true);pred.setThumbTintList(tint(0xffc3a8ff,0xff77727f));pred.setTrackTintList(tint(0xff7052ad,0xff3b3546));body.addView(pred);pred.setOnCheckedChangeListener((v,on)->{prediction=on;guide.invalidate();});
        TextView speed=label("Швидкість: 0.60 екрана/с",0xffd4cbdf,10);body.addView(speed);SeekBar seek=new SeekBar(this);seek.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff916cde));seek.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffb69bfa));seek.setMax(190);seek.setProgress(50);body.addView(seek);seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int x,boolean user){projectileSpeed=(10+x)/100f;speed.setText(String.format(java.util.Locale.US,"Швидкість: %.2f екрана/с",projectileSpeed));}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
        TextView lag=label("Модельна затримка: 80 мс",0xffd4cbdf,10);body.addView(lag);SeekBar latency=new SeekBar(this);latency.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff916cde));latency.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffb69bfa));latency.setMax(250);latency.setProgress(80);body.addView(latency);latency.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int x,boolean user){delay=x/1000f;lag.setText("Модельна затримка: "+x+" мс");}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
        TextView info=label("Capture — кадри захоплення. Analysis — кадри аналізу. FPS і пінг самої гри недоступні.",0xff938b9e,9);body.addView(info);
        TextView stop=label("ЗУПИНИТИ",0xffffc6d1,11);stop.setTypeface(null,Typeface.BOLD);stop.setGravity(Gravity.CENTER);stop.setBackground(bg(0xff34222c,0xff573543));LinearLayout.LayoutParams stopP=new LinearLayout.LayoutParams(-1,dp(34));stopP.topMargin=dp(7);body.addView(stop,stopP);stop.setOnClickListener(v->stopSelf());
        body.setVisibility(View.GONE);wm.addView(panel,p);
    }
    private void process(ImageReader r){
        try(Image im=r.acquireLatestImage()){
            if(im==null||!running)return;
            long now=SystemClock.elapsedRealtime();
            if(statsStart==0)statsStart=now;
            capturedFrames++;
            if(now-statsStart>=1000){long elapsed=now-statsStart;captureFps=Math.round(capturedFrames*1000f/elapsed);analysisFps=Math.round(analyzedFrames*1000f/elapsed);capturedFrames=0;analyzedFrames=0;statsStart=now;main.post(()->{if(telemetry!=null&&running)telemetry.setText("Capture "+captureFps+"  •  Analysis "+analysisFps+"  •  Ping —");});}
            if(now-lastFrame<MIN_ANALYSIS_INTERVAL_MS)return;lastFrame=now;
            Image.Plane plane=im.getPlanes()[0];ByteBuffer b=plane.getBuffer();int row=plane.getRowStride(),stride=plane.getPixelStride();
            if(stride<3)return;
            for(int y=0;y<ch;y++)for(int x=0;x<cw;x++){int i=y*row+x*stride;if(i+2>=b.limit())return;pixels[y*cw+x]=0xff000000|((b.get(i)&255)<<16)|((b.get(i+1)&255)<<8)|(b.get(i+2)&255);}
            int panelW=Math.min(cw,Math.round(dp(225)*cw/(float)sw));int panelH=Math.min(ch,Math.round(dp(270)*ch/(float)sh));
            for(int y=0;y<panelH;y++)java.util.Arrays.fill(pixels,y*cw,y*cw+panelW,0);
            List<Detector.Mark> candidates=Detector.detect(pixels,cw,ch);
            analyzedFrames++;
            noisyFrame=candidates.size()>NOISY_PREDICTION_LIMIT;
            final List<Detector.Mark> marks=candidates;
            final boolean suppressed=noisyFrame;
            Detector.Mark self=null,target=null;double best=Double.POSITIVE_INFINITY;
            for(Detector.Mark m:marks)if(m.team()==3){double d=Math.hypot(m.x()-cw*.5,m.y()-ch*.5);if(d<best){best=d;self=m;}}
            if(best>cw*.23)self=null;
            if(self!=null){best=Double.POSITIVE_INFINITY;for(Detector.Mark m:marks)if(m.team()==1){double d=Math.hypot(m.x()-self.x(),m.y()-self.y());if(d<best){best=d;target=m;}}}
            Detector.Aim aim=null;
            String reason=suppressed?"забагато кандидатів":self==null?"свого персонажа не знайдено":target==null?"ціль не знайдено":"очікування стабільних координат";
            if(!suppressed&&target!=null&&previousSelf!=null){
                float dt=(now-previousTime)/1000f;Detector.Mark old=null;double near=cw*.09;
                for(Detector.Mark m:previous)if(m.team()==1){double d=Math.hypot((target.x()-self.x())-(m.x()-previousSelf.x()),(target.y()-self.y())-(m.y()-previousSelf.y()));if(d<near){near=d;old=m;}}
                if(old!=null&&dt>.025f&&dt<.35f){
                    float vx=((target.x()-self.x())-(old.x()-previousSelf.x()))/dt,vy=((target.y()-self.y())-(old.y()-previousSelf.y()))/dt;
                    if(Math.hypot(vx,vy)<cw*.9){
                        smoothVX=.55f*vx+.45f*smoothVX;smoothVY=.55f*vy+.45f*smoothVY;
                        aim=Detector.visibleAim(Detector.intercept(self.x(),self.y(),target.x(),target.y(),smoothVX,smoothVY,projectileSpeed*cw,delay),cw,ch);
                        reason=aim==null?"немає прогнозу в межах моделі":"маркер і лінія";
                    }else{smoothVX=0;smoothVY=0;reason="нестабільний рух";}
                }else {smoothVX=0;smoothVY=0;}
            }else{smoothVX=0;smoothVY=0;}
            previous=suppressed?java.util.Collections.emptyList():new ArrayList<>(marks);previousSelf=suppressed?null:self;previousTime=now;
            Snapshot snapshot=new Snapshot(marks,self,target,aim);
            final String diagnostic="Кандидатів: "+marks.size()+" · "+reason;
            main.post(()->{if(guide!=null&&running){guide.snapshot=snapshot;guide.invalidate();status.setText(diagnostic);}});
        }catch(Exception e){if(running)main.post(()->{if(status!=null)status.setText("Помилка кадру");});}
    }
    private final class GuideView extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);Snapshot snapshot;
        GuideView(){super(PracticeService.this);setBackgroundColor(Color.TRANSPARENT);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);Snapshot s=snapshot;if(s==null)return;float sx=getWidth()/(float)cw,sy=getHeight()/(float)ch;paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));
            if(outlines)for(Detector.Mark m:s.marks()){if(m.team()==3)continue;paint.setColor(m.team()==1?0xffff9ca9:0xffb4d8ff);float x=m.x()*sx,y=m.y()*sy,r=Math.max(dp(10),m.width()*sx*.55f);c.drawRoundRect(x-r,y-r,x+r,y+r,r*.45f,r*.45f,paint);}
            if(prediction&&s.aim()!=null&&getWidth()>0&&getHeight()>0){
                float x=s.aim().x()*sx,y=s.aim().y()*sy;
                if(Float.isFinite(x)&&Float.isFinite(y)&&x>=0&&y>=0&&x<getWidth()&&y<getHeight()){
                    c.save();c.clipRect(0,0,getWidth(),getHeight());
                    if(s.self()!=null){
                        float ox=s.self().x()*sx,oy=s.self().y()*sy;
                        if(Float.isFinite(ox)&&Float.isFinite(oy)&&ox>=0&&oy>=0&&ox<getWidth()&&oy<getHeight()){
                            paint.setColor(0xff241620);paint.setStrokeWidth(dp(4));c.drawLine(ox,oy,x,y,paint);
                            paint.setColor(0xffff536c);paint.setStrokeWidth(dp(2));c.drawLine(ox,oy,x,y,paint);
                        }
                    }
                    paint.setColor(0xffff536c);paint.setStrokeWidth(dp(2));
                    float r=dp(9);
                    c.drawCircle(x,y,r,paint);
                    c.drawLine(x-r*1.5f,y,x-r*.5f,y,paint);c.drawLine(x+r*.5f,y,x+r*1.5f,y,paint);
                    c.drawLine(x,y-r*1.5f,x,y-r*.5f,paint);c.drawLine(x,y+r*.5f,x,y+r*1.5f,paint);
                    paint.setStyle(Paint.Style.FILL);c.drawCircle(x,y,dp(2),paint);paint.setStyle(Paint.Style.STROKE);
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
    @Override public void onDestroy(){running=false;if(reader!=null)reader.setOnImageAvailableListener(null,null);if(display!=null)display.release();if(worker!=null){worker.quitSafely();try{worker.join(350);}catch(InterruptedException e){Thread.currentThread().interrupt();}}if(reader!=null)reader.close();if(projection!=null)projection.stop();if(wm!=null){try{if(guide!=null)wm.removeView(guide);}catch(Exception ignored){}try{if(panel!=null)wm.removeView(panel);}catch(Exception ignored){}}guide=null;panel=null;stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
