package ua.practice.brawl;

import android.graphics.Bitmap;
import android.graphics.Rect;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.objects.DetectedObject;
import com.google.mlkit.vision.objects.ObjectDetection;
import com.google.mlkit.vision.objects.ObjectDetector;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Generic on-device object detection. Class and team identity are not inferred. */
final class MlKitDetector implements AutoCloseable {
    record Box(int left,int top,int right,int bottom,Integer trackingId) {
        float centerX(){return (left+right)*.5f;}
        float centerY(){return (top+bottom)*.5f;}
    }
    private final ObjectDetector detector=ObjectDetection.getClient(
        new ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .build());

    // Called on the service's dedicated worker only. Never block the UI thread.
    List<Box> detect(Bitmap bitmap)throws Exception {
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        List<DetectedObject> raw=Tasks.await(detector.process(InputImage.fromBitmap(bitmap,0)));
        List<Box> out=new ArrayList<>(raw.size());
        int shortSide=Math.min(w,h);
        int min=Math.max(8,Math.round(shortSide*.025f));
        for(DetectedObject object:raw){
            Rect r=new Rect(object.getBoundingBox());
            if(!r.intersect(0,0,w,h))continue;
            if(r.width()<min||r.height()<min)continue;
            if(r.width()>.70f*w||r.height()>.70f*h)continue;
            out.add(new Box(r.left,r.top,r.right,r.bottom,object.getTrackingId()));
        }
        return Collections.unmodifiableList(out);
    }
    static boolean isCentral(Box b,int w,int h){
        float x=w*.5f,y=h*.5f;
        return (b.left()<=x&&b.right()>=x&&b.top()<=y&&b.bottom()>=y)
            ||Math.hypot(b.centerX()-x,b.centerY()-y)<Math.min(w,h)*.08;
    }
    @Override public void close(){detector.close();}
}
