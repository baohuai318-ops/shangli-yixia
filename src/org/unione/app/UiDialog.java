package org.unione.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Shared, restrained rounded dialog for product notices and first-use choices. */
final class UiDialog {
    private UiDialog(){}
    private static int dp(Activity a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private static GradientDrawable surface(Activity a,int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(a,radius));return d;}
    private static TextView text(Activity a,String value,int size,int color,boolean bold){
        TextView v=new TextView(a);v.setText(value);Chrome.type(v,size);v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    private static TextView button(Activity a,String label,boolean primary){
        int color=a.getColor(primary?R.color.accent:R.color.paper);
        TextView b=text(a,label,16,a.getColor(primary?R.color.on_primary:R.color.ink),true);
        b.setGravity(Gravity.CENTER);b.setMinimumHeight(dp(a,48));b.setPadding(dp(a,8),dp(a,8),dp(a,8),dp(a,8));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(primary?0x20ffffff:0x18a8334d),surface(a,color,16),surface(a,Color.WHITE,16)));
        b.setFocusable(true);return b;
    }
    static Dialog show(Activity a,String title,String message,String negative,Runnable no,String positive,Runnable yes,Runnable cancelled,Runnable dismissed){
        if(a==null||a.isFinishing()||a.isDestroyed())return null;
        Dialog dialog=new Dialog(a);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card=new LinearLayout(a);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(a,22),dp(a,22),dp(a,22),dp(a,18));
        card.setBackground(surface(a,a.getColor(R.color.surface),28));
        TextView heading=text(a,title,24,a.getColor(R.color.ink),true);heading.setAccessibilityHeading(true);card.addView(heading,-1,-2);
        TextView detail=text(a,message,15,a.getColor(R.color.muted),false);
        detail.setLineSpacing(dp(a,3),1f);detail.setPadding(0,dp(a,12),0,dp(a,20));
        int max=Math.max(dp(a,100),a.getResources().getDisplayMetrics().heightPixels/3); ScrollView scroll=new ScrollView(a){@Override protected void onMeasure(int width,int height){super.onMeasure(width,View.MeasureSpec.makeMeasureSpec(max,View.MeasureSpec.AT_MOST));}};scroll.setFillViewport(false);scroll.addView(detail);

        card.addView(scroll,-1,-2);
        LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER);
        if(negative!=null&&!negative.isEmpty()){
            TextView cancel=button(a,negative,false);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.rightMargin=dp(a,10);
            row.addView(cancel,lp);cancel.setOnClickListener(v->{dialog.dismiss();if(no!=null)no.run();});
        }
        TextView confirm=button(a,positive,true);row.addView(confirm,new LinearLayout.LayoutParams(0,-2,1));confirm.setOnClickListener(v->{dialog.dismiss();if(yes!=null)yes.run();});
        card.addView(row,-1,-2);dialog.setContentView(card);
        dialog.setCanceledOnTouchOutside(false);dialog.setOnCancelListener(d->{if(cancelled!=null)cancelled.run();});
        dialog.setOnDismissListener(d->{if(dismissed!=null)dismissed.run();});
        Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(.32f);}
        dialog.show();if(w!=null){int width=Math.min(dp(a,430),a.getResources().getDisplayMetrics().widthPixels-dp(a,40));w.setLayout(width,WindowManager.LayoutParams.WRAP_CONTENT);}
        return dialog;
    }
}
