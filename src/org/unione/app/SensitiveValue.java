package org.unione.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.HapticFeedbackConstants;
import android.widget.TextView;

/** Presentation-only masking: campus values and calculation inputs are never changed. */
final class SensitiveValue {
    private SensitiveValue(){}
    // The marker is visible immediately across the app's distinct Activity processes.
    private static java.io.File recentsMarker(Context context){return new java.io.File(context.getNoBackupFilesDir(),"hide-recent-preview");}
    static boolean hideRecents(Context context){return recentsMarker(context).isFile();}
    static boolean chooseRecents(android.app.Activity activity,boolean hide){
        java.io.File marker=recentsMarker(activity);
        try{if(hide){if(!marker.exists())marker.createNewFile();}else if(marker.exists())marker.delete();}
        catch(java.io.IOException|SecurityException ignored){}
        applyRecents(activity);return hideRecents(activity);
    }
    static void applyRecents(android.app.Activity activity){
        if(android.os.Build.VERSION.SDK_INT>=33)activity.setRecentsScreenshotEnabled(!hideRecents(activity));
    }
    static void show(TextView view,String key,String value,boolean available){
        SharedPreferences prefs=view.getContext().getSharedPreferences("display-privacy",Context.MODE_PRIVATE);
        boolean hidden=available&&prefs.getBoolean(key,false);
        view.setText(hidden?"\u2022\u2022\u2022\u2022":value);
        if(!available){view.setOnClickListener(null);view.setClickable(false);view.setFocusable(false);view.setContentDescription(null);return;}
        view.setContentDescription(hidden?"\u6570\u503c\u5df2\u9690\u85cf\uff0c\u70b9\u51fb\u663e\u793a":value+"\uff0c\u70b9\u51fb\u9690\u85cf");
        view.setFocusable(true);view.setOnClickListener(v->{
            prefs.edit().putBoolean(key,!prefs.getBoolean(key,false)).apply();
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            show(view,key,value,true);
        });
    }
}
