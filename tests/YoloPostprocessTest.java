package ua.practice.brawl;
public class YoloPostprocessTest {
    public static void main(String[] args){
        YoloPostprocess.Transform t=YoloPostprocess.Transform.of(640,320);
        float[][] p=new float[6][8400];
        for(int i=0;i<4;i++){p[0][i]=320;p[1][i]=320;p[2][i]=100;p[3][i]=80;}
        p[4][0]=.9f;p[4][1]=.7f;p[5][2]=.8f;p[4][3]=.5f;
        java.util.List<YoloPostprocess.Box> boxes=YoloPostprocess.decode(p,t);
        if(boxes.size()!=2)throw new AssertionError("confidence/class-aware NMS");
        if(Math.abs(boxes.get(0).x()-270)>0.01||Math.abs(boxes.get(0).y()-120)>0.01)throw new AssertionError("letterbox inverse");
        float[][] transpose=new float[8400][6];
        for(int j=0;j<6;j++)for(int i=0;i<8400;i++)transpose[i][j]=p[j][i];
        if(!boxes.equals(YoloPostprocess.decode(transpose,t)))throw new AssertionError("transpose");
        System.out.println("PASS: YOLO raw output, confidence, NMS, coordinate mapping");
    }
}
