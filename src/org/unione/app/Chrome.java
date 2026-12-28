package org.unione.app;
import android.app.Activity;
import android.os.Build;
import android.view.*;
final class Chrome {
    static void type(android.widget.TextView v,int size){
        int id=size<=10?R.dimen.type_10:size<=12?R.dimen.type_12:size<=14?R.dimen.type_14:size<=16?R.dimen.type_16:
            size<=18?R.dimen.type_18:size<=21?R.dimen.type_20:size<=24?R.dimen.type_24:size<=29?R.dimen.type_28:size<=32?R.dimen.type_32:R.dimen.type_36;
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,v.getResources().getDimension(id));
    }
    static void progress(android.widget.LinearLayout root,android.webkit.WebView web){
        android.widget.ProgressBar line=new android.widget.ProgressBar(web.getContext(),null,android.R.attr.progressBarStyleHorizontal);
        root.addView(line,0,new android.widget.LinearLayout.LayoutParams(-1,Math.round(3*web.getResources().getDisplayMetrics().density)));
        line.setVisibility(View.GONE);
        web.setWebChromeClient(new android.webkit.WebChromeClient(){
            public void onProgressChanged(android.webkit.WebView view,int value){
                line.setVisibility(value>=100||!view.isShown()?View.GONE:View.VISIBLE);
                line.setProgress(value,true);
            }
        });
    }
    static void install(Activity a, View root) {
        SensitiveValue.applyRecents(a);
        Window w=a.getWindow();
        if(Build.VERSION.SDK_INT>=30){
            w.setDecorFitsSystemWindows(false);
            w.setNavigationBarContrastEnforced(false);
            root.setOnApplyWindowInsetsListener((v,i)->{
                android.graphics.Insets pad=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(pad.left,pad.top,pad.right,pad.bottom);
                return WindowInsets.CONSUMED;
            });
        } else {
            View decor=w.getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility()|1792);
            root.setFitsSystemWindows(true);
        }
        a.setContentView(root);
        root.requestApplyInsets();
    }
}