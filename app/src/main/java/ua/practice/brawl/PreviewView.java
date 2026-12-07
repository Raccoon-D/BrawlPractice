package ua.practice.brawl;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Local rendering diagnostic: generated shapes only, never screen capture. */
final class PreviewView extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean contours=true, route=true;
    private long origin=SystemClock.elapsedRealtime(), window=origin;
    private int frames=0, fps=0;
    PreviewView(Context c){super(c);setBackgroundColor(0xff121019);}
    void setContours(boolean v){contours=v;invalidate();}
    void setRoute(boolean v){route=v;invalidate();}
    private void color(int c){p.setColor(c);p.setStyle(Paint.Style.FILL);}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float w=getWidth(),h=getHeight();
        if(w<1||h<1)return;
        long now=SystemClock.elapsedRealtime();
        frames++;
        if(now-window>=1000){fps=Math.round(frames*1000f/(now-window));frames=0;window=now;}
        float phase=((now-origin)%5000L)/5000f;
        float x=w*(.50f+.37f*(float)Math.sin(phase*2*Math.PI));
        float y=h*.42f;
        float r=Math.min(w,h)*.075f;
        float nx=w*(.50f+.37f*(float)Math.sin((phase+.06f)*2*Math.PI));
        color(0xff211c2c);
        for(int i=1;i<12;i++)c.drawRect(w*i/12f,0,w*i/12f+1,h,p);
        for(int i=1;i<7;i++)c.drawRect(0,h*i/7f,w,h*i/7f+1,p);
        color(0xff9573de);c.drawCircle(w*.24f,h*.74f,r,p);
        color(0xffe27f9a);c.drawCircle(x,y,r,p);
        if(contours){
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(2,r*.10f));p.setColor(0xfff7c0d4);
            c.drawCircle(x,y,r+3,p);p.setStyle(Paint.Style.FILL);
        }
        if(route){
            p.setColor(0xff7ee1b2);p.setStrokeWidth(Math.max(2,r*.07f));
            c.drawLine(w*.24f,h*.74f,nx,y,p);
            p.setStyle(Paint.Style.STROKE);c.drawCircle(nx,y,r*.35f,p);p.setStyle(Paint.Style.FILL);
        }
        color(0xffe7dfff);p.setTextSize(Math.max(12,h*.047f));
        c.drawText("LOCAL PREVIEW  |  Draw FPS: "+(fps==0?"—":String.valueOf(fps)),w*.035f,h*.095f,p);
        if(isShown())postInvalidateOnAnimation();
    }
}
