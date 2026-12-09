package ua.practice.brawl;

import android.content.Context;
import android.graphics.*;
import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.regex.*;

final class YoloDetector implements AutoCloseable {
    static final String MODEL="brawl_yolov8.onnx";
    private static final int SIZE=YoloPostprocess.SIZE, AREA=SIZE*SIZE;
    record Detection(int classId,String label,float x,float y,float width,float height,float confidence) {
        boolean isEnemy(){return "enemy".equalsIgnoreCase(label);}
    }
    private final OrtEnvironment env;
    private final OrtSession session;
    private final String inputName;
    private final Map<Integer,String> labels=new HashMap<>();
    private final FloatBuffer input=ByteBuffer.allocateDirect(AREA*3*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final int[] rgb=new int[AREA];
    private final Bitmap square=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888);
    private final Canvas canvas=new Canvas(square);
    private final Paint resizePaint=new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap source;

    YoloDetector(Context context)throws Exception{
        byte[] model;
        try(InputStream in=context.getAssets().open(MODEL);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[65536];int n;
            while((n=in.read(buffer))!=-1){
                if(out.size()+n>128*1024*1024)throw new IOException("Model exceeds 128 MB");
                out.write(buffer,0,n);
            }
            model=out.toByteArray();
        }catch(FileNotFoundException e){throw new IOException("Додай assets/"+MODEL,e);}
        env=OrtEnvironment.getEnvironment();
        OrtSession opened;
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(2);
            opened=env.createSession(model,options);
        }
        try{
            Map<String,NodeInfo> inputs=opened.getInputInfo();
            if(inputs.size()!=1||opened.getOutputInfo().size()!=1)throw new IOException("Expected one input and one raw detection output");
            inputName=inputs.keySet().iterator().next();
            if(!(inputs.get(inputName).getInfo() instanceof TensorInfo))throw new IOException("Expected tensor input");
            TensorInfo info=(TensorInfo)inputs.get(inputName).getInfo();
            long[] shape=info.getShape(),expected={1,3,SIZE,SIZE};
            if(info.type!=OnnxJavaType.FLOAT||shape.length!=4)throw new IOException("Expected FP32 NCHW model");
            for(int i=0;i<4;i++)if(shape[i]!=expected[i]&&shape[i]!=-1)throw new IOException("Expected input [1,3,640,640]");
            Map<String,String> meta=opened.getMetadata().getCustomMetadata();
            String task=meta.get("task");
            if(task!=null&&!task.equals("detect"))throw new IOException("Expected YOLO Detect, not "+task);
            String names=meta.get("names");
            if(names!=null){
                Matcher matcher=Pattern.compile("['\"]?(\\d+)['\"]?\\s*:\\s*['\"]([^'\"]+)['\"]").matcher(names);
                while(matcher.find())labels.put(Integer.parseInt(matcher.group(1)),matcher.group(2).trim());
            }
            session=opened;
        }catch(Exception e){opened.close();square.recycle();throw e;}
    }
    boolean hasEnemyLabel(){for(String label:labels.values())if("enemy".equalsIgnoreCase(label))return true;return false;}
    List<Detection> detect(int[] pixels,int width,int height)throws Exception{
        YoloPostprocess.Transform t=YoloPostprocess.Transform.of(width,height);
        if(source==null||source.getWidth()!=width||source.getHeight()!=height){
            if(source!=null)source.recycle();
            source=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        }
        source.setPixels(pixels,0,width,0,0,width,height);
        canvas.drawColor(Color.rgb(114,114,114));
        canvas.drawBitmap(source,null,new Rect(t.left(),t.top(),t.left()+t.resizedWidth(),t.top()+t.resizedHeight()),resizePaint);
        square.getPixels(rgb,0,SIZE,0,0,SIZE,SIZE);
        for(int i=0;i<AREA;i++){
            int p=rgb[i];input.put(i,((p>>16)&255)/255f);input.put(i+AREA,((p>>8)&255)/255f);input.put(i+2*AREA,(p&255)/255f);
        }
        input.position(0);
        try(OnnxTensor tensor=OnnxTensor.createTensor(env,input,new long[]{1,3,SIZE,SIZE});
            OrtSession.Result result=session.run(Collections.singletonMap(inputName,tensor))){
            Object raw=result.get(0).getValue();
            if(!(raw instanceof float[][][])||((float[][][])raw).length!=1)throw new IOException("Expected raw FP32 YOLOv8 detection tensor");
            List<YoloPostprocess.Box> boxes=YoloPostprocess.decode(((float[][][])raw)[0],t);
            List<Detection> out=new ArrayList<>(boxes.size());
            for(YoloPostprocess.Box b:boxes)out.add(new Detection(b.classId(),labels.getOrDefault(b.classId(),"class "+b.classId()),b.x(),b.y(),b.width(),b.height(),b.confidence()));
            return Collections.unmodifiableList(out);
        }
    }
    @Override public void close()throws OrtException{
        try{session.close();}finally{if(source!=null)source.recycle();square.recycle();}
    }
}
