package ua.practice.brawl;
public class DetectorTest {
    public static void main(String[] args){
        int w=640,h=320;int[] p=new int[w*h];
        for(int y=120;y<123;y++)for(int x=200;x<230;x++)p[y*w+x]=0xffee3333;
        if(Detector.detect(p,w,h).stream().noneMatch(m->m.team()==1))throw new AssertionError("bar");
        Detector.Aim a=Detector.intercept(0,0,0,8,2.73f,0,13.33f,0);
        if(a==null||Math.abs(a.x()-1.68f)>.03||Math.abs(a.seconds()-.613f)>.01)throw new AssertionError("intercept");
        if(Detector.intercept(0,0,0,8,0,20,10,0)!=null)throw new AssertionError("unreachable");
        System.out.println("PASS: synthetic HUD bars, perpendicular intercept, unreachable target");
    }
}
