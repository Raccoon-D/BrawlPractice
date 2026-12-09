package ua.practice.brawl;
import java.util.ArrayList;
import java.util.List;

final class Detector {
    record Mark(float x, float y, float width, int team) {}
    record Aim(float x, float y, float seconds) {}
    private static final float MAX_PREDICTION_SECONDS = 0.50f;
    private static final class Blob {
        int left, right, top, bottom, team, rows, area, minRun, maxRun;
        Blob(int l, int r, int y, int t) { left=l; right=r; top=bottom=y; team=t; rows=1; area=minRun=maxRun=r-l+1; }
    }
    private static int team(int c) {
        int r=(c>>16)&255, g=(c>>8)&255, b=c&255;
        if(r>155 && r>g*1.55 && r>b*1.30 && g<145) return 1;
        if(b>145 && g>100 && b>r*1.35 && g>r*1.20) return 2;
        if(g>155 && g>r*1.50 && g>b*1.28) return 3;
        return 0;
    }
    static List<Mark> detect(int[] pixels,int w,int h) {
        List<Blob> blobs=new ArrayList<>(), active=new ArrayList<>();
        if(pixels==null||w<=0||h<=0||(long)w*h>pixels.length)return new ArrayList<>();
        int min=Math.max(8,w/85), max=Math.max(min+1,w/9);
        final int x0=w*12/100,x1=w*88/100,y0=h/5,y1=h*4/5;
        for(int y=y0;y<y1;y++) {
            for(int i=active.size()-1;i>=0;i--)if(y-active.get(i).bottom>2)active.remove(i);
            int x=x0;
            while(x<x1) {
                int t=team(pixels[y*w+x]);
                int l=x++;
                if(t==0) continue;
                while(x<x1 && team(pixels[y*w+x])==t) x++;
                int r=x-1, n=x-l;
                if(n<min||n>max||l==x0||x==x1) continue;
                Blob match=null;
                for(int i=active.size()-1;i>=0;i--) {
                    Blob b=active.get(i);
                    if(b.team==t && y-b.bottom<=2 && y-b.bottom>0 && Math.min(r,b.right)-Math.max(l,b.left)>n*0.60 && Math.abs((l+r)-(b.left+b.right))<max/2) { match=b;break; }
                }
                if(match==null){Blob b=new Blob(l,r,y,t);blobs.add(b);active.add(b);}
                else {match.left=Math.min(match.left,l);match.right=Math.max(match.right,r);match.bottom=y;match.rows++;match.area+=n;match.minRun=Math.min(match.minRun,n);match.maxRun=Math.max(match.maxRun,n);}
            }
        }
        List<Mark> out=new ArrayList<>();
        for(Blob b:blobs) {
            int bw=b.right-b.left+1,bh=b.bottom-b.top+1;
            if(b.rows<2 || bh>Math.max(4,w/85) || bw<bh*4 || b.top==y0 || b.bottom==y1-1) continue;
            if(b.area<.80f*bw*bh || b.minRun<.80f*b.maxRun || b.rows!=bh)continue;
            out.add(new Mark((b.left+b.right)*.5f,b.bottom+Math.max(w*.015f,bw*.55f),bw,b.team));
        }
        return out;
    }
    record Motion(Aim aim, String state) {}
    /** Coordinates and speed are in capture pixels and seconds, not game-world units. */
    static final class MotionTracker {
        private Mark previous;
        private long previousNanos;
        private float vx,vy;
        private boolean velocityKnown;
        private void resetVelocity(){vx=vy=0;velocityKnown=false;}
        Motion update(List<Mark> marks,int w,int h,long timeNanos,float speed,float delay){
            float sx=w*.5f,sy=h*.5f;
            Mark nearest=null;
            double best=Double.POSITIVE_INFINITY;
            for(Mark m:marks){
                if(m.team()!=1||!Float.isFinite(m.x())||!Float.isFinite(m.y())
                    ||m.x()<0||m.x()>=w||m.y()<0||m.y()>=h)continue;
                double dist=Math.hypot(m.x()-sx,m.y()-sy);
                if(dist<best){best=dist;nearest=m;}
            }
            if(nearest==null){previous=null;resetVelocity();return new Motion(null,"немає кандидата");}
            double dt=(timeNanos-previousNanos)/1e9;
            Mark old=previous;
            previous=nearest;previousNanos=timeNanos;
            if(old==null||dt<.015||dt>.25||old.width()<=0
                ||nearest.width()/old.width()<.65f||nearest.width()/old.width()>1.55f
                ||Math.hypot(nearest.x()-old.x(),nearest.y()-old.y())>w*.75*dt+2){
                resetVelocity();return new Motion(null,"очікування стабільного руху");
            }
            float dx=nearest.x()-old.x(),dy=nearest.y()-old.y();
            if(Math.hypot(dx,dy)<=.75){vx=vy=0;velocityKnown=true;}
            else{
                float rawX=(float)(dx/dt),rawY=(float)(dy/dt);
                vx=velocityKnown?.65f*rawX+.35f*vx:rawX;
                vy=velocityKnown?.65f*rawY+.35f*vy:rawY;
                velocityKnown=true;
            }
            Aim aim=visibleAim(intercept(sx,sy,nearest.x(),nearest.y(),vx,vy,speed,delay),w,h);
            if(aim==null)return new Motion(null,"поза межами моделі");
            return new Motion(aim,vx==0&&vy==0?"статичний кандидат":"випередження "+Math.round(aim.seconds()*1000)+" мс");
        }
    }
    static Aim visibleAim(Aim aim,int width,int height) {
        if(aim==null||width<=0||height<=0||!Float.isFinite(aim.x())||!Float.isFinite(aim.y()))return null;
        // Never turn an off-screen solution into a misleading edge marker.
        return aim.x()>=0&&aim.x()<width&&aim.y()>=0&&aim.y()<height?aim:null;
    }
    static Aim intercept(float sx,float sy,float tx,float ty,float vx,float vy,float speed,float delay) {
        if(!Float.isFinite(sx)||!Float.isFinite(sy)||!Float.isFinite(tx)||!Float.isFinite(ty)||!Float.isFinite(vx)||!Float.isFinite(vy)||!Float.isFinite(speed)||!Float.isFinite(delay)||speed<=0||delay<0)return null;
        // A stationary object has no spatial lead, regardless of the flight horizon.
        if(vx==0&&vy==0){double duration=Math.hypot((double)tx-sx,(double)ty-sy)/speed+delay;return duration<=Float.MAX_VALUE?new Aim(tx,ty,(float)duration):null;}
        double dx=tx+vx*delay-sx, dy=ty+vy*delay-sy;
        double a=(double)vx*vx+(double)vy*vy-(double)speed*speed,b=2*(dx*vx+dy*vy),c=dx*dx+dy*dy;
        double t;
        if(Math.abs(a)<1e-8) {if(Math.abs(b)<1e-8)return null;t=-c/b;}
        else {double d=b*b-4*a*c;if(d<0)return null;double r1=(-b-Math.sqrt(d))/(2*a),r2=(-b+Math.sqrt(d))/(2*a);t=r1>0&&r2>0?Math.min(r1,r2):Math.max(r1,r2);}
        if(!(t>0)||!Double.isFinite(t)) return null;
        double total=t+delay;
        if(total>MAX_PREDICTION_SECONDS) return null;
        float x=(float)(tx+vx*total), y=(float)(ty+vy*total);
        if(!Float.isFinite(x)||!Float.isFinite(y))return null;
        return new Aim(x,y,(float)total);
    }
}
