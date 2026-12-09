package ua.practice.brawl;
import java.util.*;

final class YoloPostprocess {
    static final int SIZE=640;
    static final float CONFIDENCE=.5f, IOU=.45f;
    record Box(int classId,float x,float y,float width,float height,float confidence) {}
    record Transform(int width,int height,int resizedWidth,int resizedHeight,int left,int top) {
        static Transform of(int w,int h){
            if(w<=0||h<=0)throw new IllegalArgumentException("Invalid image size");
            float scale=Math.min(SIZE/(float)w,SIZE/(float)h);
            int rw=Math.max(1,Math.round(w*scale)),rh=Math.max(1,Math.round(h*scale));
            return new Transform(w,h,rw,rh,(SIZE-rw)/2,(SIZE-rh)/2);
        }
    }
    static List<Box> decode(float[][] data,Transform t){
        // Raw fixed 640x640 YOLOv8 detection head: 8400 proposals.
        if(data.length==0||data[0]==null)throw new IllegalArgumentException("Empty detection tensor");
        boolean channelsFirst=data[0].length==8400;
        int features=channelsFirst?data.length:data[0].length;
        int count=channelsFirst?data[0].length:data.length;
        if(count!=8400||features<5||features>1028)
            throw new IllegalArgumentException("Expected raw YOLOv8 Detect output [1,4+classes,8400] or transpose");
        List<Box> candidates=new ArrayList<>();
        for(int i=0;i<count;i++){
            int cls=-1;float score=CONFIDENCE;
            for(int k=4;k<features;k++){
                float value=value(data,channelsFirst,i,k);
                if(Float.isFinite(value)&&value>score&&value<=1){score=value;cls=k-4;}
            }
            if(cls<0)continue;
            float cx=value(data,channelsFirst,i,0),cy=value(data,channelsFirst,i,1);
            float bw=value(data,channelsFirst,i,2),bh=value(data,channelsFirst,i,3);
            if(!Float.isFinite(cx)||!Float.isFinite(cy)||!Float.isFinite(bw)||!Float.isFinite(bh)||bw<=0||bh<=0)continue;
            float x0=clip((cx-bw/2-t.left)*t.width/t.resizedWidth,t.width);
            float y0=clip((cy-bh/2-t.top)*t.height/t.resizedHeight,t.height);
            float x1=clip((cx+bw/2-t.left)*t.width/t.resizedWidth,t.width);
            float y1=clip((cy+bh/2-t.top)*t.height/t.resizedHeight,t.height);
            if(x1>x0&&y1>y0)candidates.add(new Box(cls,x0,y0,x1-x0,y1-y0,score));
        }
        candidates.sort((a,b)->Float.compare(b.confidence,a.confidence));
        List<Box> kept=new ArrayList<>();
        for(Box b:candidates){
            boolean suppress=false;
            for(Box k:kept)if(b.classId==k.classId&&iou(b,k)>IOU){suppress=true;break;}
            if(!suppress)kept.add(b);
            if(kept.size()>=100)break;
        }
        return Collections.unmodifiableList(kept);
    }
    private static float value(float[][] a,boolean cf,int n,int c){return cf?a[c][n]:a[n][c];}
    private static float clip(float v,int max){return Math.max(0,Math.min(max,v));}
    private static float iou(Box a,Box b){
        float w=Math.max(0,Math.min(a.x+a.width,b.x+b.width)-Math.max(a.x,b.x));
        float h=Math.max(0,Math.min(a.y+a.height,b.y+b.height)-Math.max(a.y,b.y));
        float intersection=w*h;
        return intersection/(a.width*a.height+b.width*b.height-intersection);
    }
}
