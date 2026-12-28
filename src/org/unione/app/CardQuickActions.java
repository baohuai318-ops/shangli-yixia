package org.unione.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

/** Long-press shortcuts to existing details and local clipboard, no platform writes. */
final class CardQuickActions {
    private CardQuickActions(){}
    static boolean show(Activity activity,View anchor,String title,String copy,Runnable details){
        if(activity.isFinishing()||activity.isDestroyed())return false;
        AlertDialog dialog=new AssignmentChrome.Dialog(activity).setTitle(title)
                .setItems(new String[]{"\u67e5\u770b\u8be6\u60c5","\u590d\u5236\u4fe1\u606f"},(d,n)->{
                    if(n==0)activity.getWindow().getDecorView().post(()->{if(!activity.isFinishing()&&!activity.isDestroyed())details.run();});
                    else {ClipboardManager clipboard=activity.getSystemService(ClipboardManager.class);if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText(title,copy));if(Build.VERSION.SDK_INT<33)Toast.makeText(activity,"\u5df2\u590d\u5236",Toast.LENGTH_SHORT).show();}}
                }).setNegativeButton("\u53d6\u6d88",null).show();
        Window window=dialog.getWindow();if(window!=null){
            window.setDimAmount(.28f);
            if(Build.VERSION.SDK_INT>=31&&activity.getWindowManager().isCrossWindowBlurEnabled()){
                WindowManager.LayoutParams params=window.getAttributes();params.setBlurBehindRadius(Math.round(22*activity.getResources().getDisplayMetrics().density));window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);window.setAttributes(params);
            }
        }
        return true;
    }
}
