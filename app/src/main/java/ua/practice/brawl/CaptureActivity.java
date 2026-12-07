package ua.practice.brawl;
import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import android.widget.Toast;

public final class CaptureActivity extends Activity {
    private static final int CAPTURE=12;
    private final Handler handler=new Handler(Looper.getMainLooper());
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        TextView title=new TextView(this);title.setText("Підтвердження захоплення екрана");title.setGravity(android.view.Gravity.CENTER);setContentView(title);
        if(state==null)title.post(()->{
            if(isFinishing()||isDestroyed())return;
            try{MediaProjectionManager manager=getSystemService(MediaProjectionManager.class);
                if(manager==null)throw new IllegalStateException("Захоплення екрана недоступне");
                startActivityForResult(manager.createScreenCaptureIntent(),CAPTURE);
            }catch(Exception e){showError(e);finish();}
        });
    }
    private void showError(Exception e){android.util.Log.e("PracticeCapture","Capture launch failed",e);Toast.makeText(this,"Не вдалося активувати: "+e.getClass().getSimpleName(),Toast.LENGTH_LONG).show();}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=CAPTURE)return;
        if(result!=RESULT_OK||data==null){Toast.makeText(this,"Захоплення скасовано",Toast.LENGTH_SHORT).show();finish();return;}
        try{
            Intent i=new Intent(this,PracticeService.class);i.putExtra("result",result);i.putExtra("data",data);startForegroundService(i);
            // Keep the consent Activity visible while the service enters the foreground.
            handler.postDelayed(()->{if(!isFinishing()&&!isDestroyed())finish();},700);
        }catch(Exception e){showError(e);finish();}
    }
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);super.onDestroy();}
}
