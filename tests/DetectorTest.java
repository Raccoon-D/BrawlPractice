package ua.practice.brawl;
public class DetectorTest {
    public static void main(String[] args){
        int w=640,h=320;int[] p=new int[w*h];
        for(int y=120;y<123;y++)for(int x=200;x<230;x++)p[y*w+x]=0xffee3333;
        if(Detector.detect(p,w,h).stream().noneMatch(m->m.team()==1))throw new AssertionError("bar");
        Detector.Aim a=Detector.intercept(0,0,0,4,3,0,15,0);
        if(a==null||Math.abs(a.x()-.8165f)>.01||Math.abs(a.seconds()-.2722f)>.01)throw new AssertionError("intercept");
        Detector.Aim stationary=Detector.intercept(0,0,3,0,0,0,10,.1f);
        if(stationary==null||Math.abs(stationary.seconds()-.4f)>.001f)throw new AssertionError("flight plus delay");
        if(Detector.intercept(0,0,0,8,2.73f,0,13.33f,0)!=null)throw new AssertionError("long horizon");
        if(Detector.visibleAim(new Detector.Aim(640,5,.2f),640,320)!=null)throw new AssertionError("offscreen");
        if(Detector.visibleAim(new Detector.Aim(-1,5,.2f),640,320)!=null)throw new AssertionError("negative");
        if(Detector.visibleAim(new Detector.Aim(Float.NaN,5,.2f),640,320)!=null)throw new AssertionError("nonfinite");
        if(Detector.visibleAim(a,640,320)!=a)throw new AssertionError("visible");
        int[] many=new int[w*h];
        for(int j=0;j<3;j++)for(int i=0;i<6;i++)for(int y=80+j*45;y<83+j*45;y++)for(int x=90+i*75;x<110+i*75;x++)many[y*w+x]=0xffee3333;
        if(Detector.detect(many,w,h).size()!=18)throw new AssertionError("many candidates");
        int[] noise=new int[w*h];
        for(int y=20;y<23;y++)for(int x=200;x<230;x++)noise[y*w+x]=0xffee3333;
        for(int y=100;y<103;y++)for(int x=20;x<50;x++)noise[y*w+x]=0xffee3333;
        for(int y=100;y<130;y++)for(int x=300;x<310;x++)noise[y*w+x]=0xffee3333;
        for(int y=170;y<180;y++)for(int x=350;x<380;x++)noise[y*w+x]=0xffee3333;
        for(int y=140;y<143;y++)for(int x=200;x<230;x++)noise[y*w+x]=0xffee3333;
        if(Detector.detect(noise,w,h).size()!=1)throw new AssertionError("ROI and horizontal shape");
        int[] irregular=new int[w*h];
        for(int x=180;x<210;x++)irregular[120*w+x]=0xffee3333;
        for(int x=187;x<210;x++)irregular[121*w+x]=0xffee3333;
        if(!Detector.detect(irregular,w,h).isEmpty())throw new AssertionError("inconsistent run width");
        int[] broken=new int[w*h];
        for(int y:new int[]{150,152})for(int x=280;x<310;x++)broken[y*w+x]=0xffee3333;
        if(!Detector.detect(broken,w,h).isEmpty())throw new AssertionError("non-contiguous rows");
        if(!Detector.detect(new int[0],w,h).isEmpty())throw new AssertionError("invalid frame");
        if(Detector.intercept(0,0,0,8,0,20,10,0)!=null)throw new AssertionError("unreachable");
        Detector.MotionTracker tracker=new Detector.MotionTracker();
        Detector.Mark first=new Detector.Mark(380,160,20,1);
        Detector.Mark second=new Detector.Mark(384,160,20,1);
        if(tracker.update(java.util.List.of(first),640,320,1000000000L,400,.08f).aim()!=null)throw new AssertionError("initial sample");
        Detector.Aim moving=tracker.update(java.util.List.of(second),640,320,1040000000L,400,.08f).aim();
        if(moving==null||moving.x()<=384||Math.abs(moving.x()-416)>.02f)throw new AssertionError("moving lead");
        Detector.Aim still=tracker.update(java.util.List.of(second),640,320,1080000000L,400,.08f).aim();
        if(still==null||still.x()!=384||still.y()!=160)throw new AssertionError("stationary direct");
        if(tracker.update(java.util.List.of(),640,320,1120000000L,400,.08f).aim()!=null)throw new AssertionError("lost target");
        if(tracker.update(java.util.List.of(first),640,320,1160000000L,400,.08f).aim()!=null)throw new AssertionError("reacquisition");
        if(Detector.intercept(0,0,100,0,0,0,10,0).x()!=100)throw new AssertionError("stationary outside moving horizon");
        System.out.println("PASS: color detector, motion tracking, stationary and moving lead, horizon, bounds");
    }
}
