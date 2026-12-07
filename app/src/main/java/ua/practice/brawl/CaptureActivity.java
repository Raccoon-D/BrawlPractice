package ua.practice.brawl;
import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.widget.TextView;

public final class CaptureActivity extends Activity {
    private static final int CAPTURE=12;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        TextView title=new TextView(this);title.setText("Підтвердження захоплення екрана");title.setGravity(android.view.Gravity.CENTER);setContentView(title);
        if(state==null)title.post(()->{if(!isFinishing())startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),CAPTURE);});
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=CAPTURE)return;
        if(result==RESULT_OK&&data!=null){Intent i=new Intent(this,PracticeService.class);i.putExtra("result",result);i.putExtra("data",data);startForegroundService(i);moveTaskToBack(true);}
        finish();
    }
}
