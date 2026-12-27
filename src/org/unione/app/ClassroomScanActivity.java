package org.unione.app;

import android.app.Activity;
import android.hardware.Camera;
import android.graphics.ImageFormat;
import android.os.Bundle;
import android.view.*;

import android.widget.*;
import java.util.concurrent.*;


/** Capture-only camera: accepts the selected classroom QR and returns it to the authorized submission activity. */
@SuppressWarnings("deprecation")
public final class ClassroomScanActivity extends Activity implements SurfaceHolder.Callback {
    private static final ClassroomScanTicket TICKET=new ClassroomScanTicket();
    static void issueCapture(long event,long course,long user){TICKET.issue(event,course,user,android.os.SystemClock.elapsedRealtime());}
    static void clearScan(){TICKET.clear();}
    static String takeScan(long event,long course,long user){return TICKET.take(event,course,user,android.os.SystemClock.elapsedRealtime());}
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private SurfaceView preview;
    private TextView note;
    private Button back;
    private LinearLayout root;
    private Camera camera;

    private boolean active,ready,asking;
    private int epoch;

    private long user,event,course;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        user=getIntent().getLongExtra("uid",-1);event=getIntent().getLongExtra("event",0);course=getIntent().getLongExtra("course",0);
        if(!TICKET.open(event,course,user,android.os.SystemClock.elapsedRealtime())){finish();return;}
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(getColor(R.color.paper));
        back=ButtonChrome.create(this,"‹ 返回",ButtonChrome.Role.BACK);back.setOnClickListener(v->finish());LinearLayout.LayoutParams backParams=new LinearLayout.LayoutParams(-2,-2);backParams.setMargins(ButtonChrome.dp(this,12),ButtonChrome.dp(this,8),0,0);root.addView(back,backParams);
        note=new TextView(this);Chrome.type(note,16);note.setTextColor(getColor(R.color.ink));
        note.setGravity(Gravity.CENTER);note.setPadding(16,24,16,24);
        note.setText("对准本节课的签到码，识别后由本人签到会话核对提交");root.addView(note);
        preview=new SurfaceView(this);preview.getHolder().addCallback(this);
        root.addView(preview,new LinearLayout.LayoutParams(-1,0,1));Chrome.install(this,root);
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=0){
            asking=true;requestPermissions(new String[]{android.Manifest.permission.CAMERA},87);
        }
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grants){
        super.onRequestPermissionsResult(code,p,grants);
        if(code!=87)return;
        asking=false;
        if(grants.length==0||grants[0]!=0)note.setText("未获得相机权限，请允许后重新扫码。");
        else start();
    }
    @Override protected void onResume(){super.onResume();active=true;start();}
    @Override protected void onPause(){active=false;release();super.onPause();}
    @Override protected void onDestroy(){
        release();worker.shutdownNow();

        super.onDestroy();
    }
    public void surfaceCreated(SurfaceHolder h){ready=true;start();}
    public void surfaceChanged(SurfaceHolder h,int format,int width,int height){}
    public void surfaceDestroyed(SurfaceHolder h){ready=false;release();}
    private void release(){
        epoch++;
        if(camera!=null){camera.release();camera=null;}
    }
    private void start(){
        if(asking||!ready||!active||camera!=null||checkSelfPermission(android.Manifest.permission.CAMERA)!=0)return;
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();
            int id=0;
            for(;id<Camera.getNumberOfCameras();id++){
                Camera.getCameraInfo(id,info);
                if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK)break;
            }
            camera=Camera.open(id);
            int rotation=(info.orientation+360-getWindowManager().getDefaultDisplay().getRotation()*90)%360;
            camera.setDisplayOrientation(rotation);
            Camera.Parameters params=camera.getParameters();
            params.setPreviewFormat(ImageFormat.NV21);
            if(params.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                params.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(params);camera.setPreviewDisplay(preview.getHolder());camera.startPreview();frame();
        }catch(Exception e){release();note.setText("无法开启后置相机，请关闭占用相机的应用后重试。");}
    }
    private void frame(){
        int token=epoch;
        if(camera==null)return;
        camera.setOneShotPreviewCallback((data,source)->{
            if(token!=epoch||camera!=source)return;
            Camera.Size size=source.getParameters().getPreviewSize();
            worker.execute(()->{
                String raw=ClassroomQr.decode(data,size.width,size.height);
                runOnUiThread(()->{
                    if(token!=epoch||!active)return;
                    if(raw==null){frame();return;}
                    var expected=new AttendanceApi.Event(event,course,"",AttendanceApi.Type.QR,false,AttendanceApi.State.UNKNOWN);
                    if(!AttendanceNativePolicy.matchesSchoolLink(expected,raw)){
                        note.setText("不是本次活动的学校签到链接，请重新对准。");frame();return;
                    }
                    release();
                    if(TICKET.record(event,course,user,raw,android.os.SystemClock.elapsedRealtime())){
                        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->TICKET.expire(android.os.SystemClock.elapsedRealtime()),15000);
                        setResult(RESULT_OK);finish();return;
                    }
                    note.setText("扫码会话已过期，请返回刷新签到活动。");
                });
            });
        });
    }
}
