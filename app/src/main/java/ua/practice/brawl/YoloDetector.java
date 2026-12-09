package ua.practice.brawl;

import android.content.Context;
import java.util.Collections;
import java.util.List;

/** Explicit model-free test stub. Never reports simulated detections as real. */
final class YoloDetector implements AutoCloseable {
    static final String MODEL="brawl_yolov8.onnx";
    record Detection(int classId,String label,float x,float y,float width,float height,float confidence) {
        boolean isEnemy(){return "enemy".equalsIgnoreCase(label);}
    }
    YoloDetector(Context context){}
    boolean hasEnemyLabel(){return false;}
    List<Detection> detect(int[] pixels,int width,int height){return Collections.emptyList();}
    @Override public void close(){}
}
