package org.unione.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared native assignment visual language. Existing accessibility and dialog actions are retained. */
final class AssignmentChrome {
    private AssignmentChrome(){}
    private static int dp(Context c,int value){return Math.round(value*c.getResources().getDisplayMetrics().density);}
    private static GradientDrawable shape(Context c,int color,int radius,int border){
        GradientDrawable d=new GradientDrawable();d.setColor(c.getColor(color));d.setCornerRadius(dp(c,radius));
        if(border!=0)d.setStroke(dp(c,1),c.getColor(border));return d;
    }
    private static ColorStateList states(Context c,int normal,int disabled){
        return new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{c.getColor(disabled),c.getColor(normal)});
    }
    static Button button(Context c){Button b=new Button(c);styleButton(b,false);return b;}
    static void styleButton(Button b,boolean primary){
        Context c=b.getContext();b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinHeight(dp(c,48));b.setMinimumHeight(dp(c,48));b.setTextSize(15);
        b.setPadding(dp(c,12),dp(c,8),dp(c,12),dp(c,8));b.setElevation(0);b.setStateListAnimator(null);
        b.setBackgroundTintList(null);b.setTextColor(states(c,primary?R.color.on_primary:R.color.accent,R.color.muted));
        StateListDrawable fill=new StateListDrawable();
        fill.addState(new int[]{-android.R.attr.state_enabled},shape(c,R.color.rule,22,0));
        fill.addState(new int[]{},shape(c,primary?R.color.accent:R.color.tint,22,0));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(primary?0x25ffffff:0x18a8334d),fill,null));
    }
    static void option(CompoundButton b){
        Context c=b.getContext();b.setMinHeight(dp(c,48));b.setMinimumHeight(dp(c,48));b.setTextSize(15);
        b.setTextColor(c.getColor(R.color.ink));b.setPadding(dp(c,12),dp(c,8),dp(c,12),dp(c,8));
        b.setButtonTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},
            new int[]{c.getColor(R.color.accent),c.getColor(R.color.muted)}));
        StateListDrawable fill=new StateListDrawable();
        fill.addState(new int[]{android.R.attr.state_checked},shape(c,R.color.tint,15,R.color.accent));
        fill.addState(new int[]{},shape(c,R.color.paper,15,R.color.rule));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x14a8334d),fill,null));
        b.setCompoundDrawablePadding(dp(c,8));
    }
    static void editor(EditText e){
        Context c=e.getContext();e.setTextColor(c.getColor(R.color.ink));e.setHintTextColor(c.getColor(R.color.muted));
        e.setTextSize(16);e.setPadding(dp(c,13),dp(c,12),dp(c,13),dp(c,12));e.setMinHeight(dp(c,48));e.setBackgroundTintList(null);
        StateListDrawable fill=new StateListDrawable();
        fill.addState(new int[]{android.R.attr.state_focused},shape(c,R.color.surface,16,R.color.accent));
        fill.addState(new int[]{},shape(c,R.color.paper,16,R.color.rule));
        e.setBackground(fill);
    }
    static void card(LinearLayout card){
        Context c=card.getContext();card.setPadding(dp(c,16),dp(c,12),dp(c,16),dp(c,16));
        card.setBackground(shape(c,R.color.surface,24,0));
    }
    /** Preserve the actual platform DialogInterface callbacks and choice semantics. */
    static final class Dialog extends AlertDialog.Builder {
        Dialog(Context c){super(c);}
        @Override public AlertDialog show(){
            AlertDialog dialog=super.show();Context c=getContext();Window w=dialog.getWindow();
            if(w!=null){
                w.setBackgroundDrawable(shape(c,R.color.surface,28,0));
                int width=Math.min(dp(c,420),c.getResources().getDisplayMetrics().widthPixels-dp(c,40));
                w.setLayout(Math.max(dp(c,220),width),android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                w.getDecorView().setClipToOutline(true);
            }
            Button positive=dialog.getButton(AlertDialog.BUTTON_POSITIVE);if(positive!=null)styleButton(positive,true);
            Button negative=dialog.getButton(AlertDialog.BUTTON_NEGATIVE);if(negative!=null)styleButton(negative,false);
            Button neutral=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);if(neutral!=null)styleButton(neutral,false);
            TextView message=dialog.findViewById(android.R.id.message);if(message!=null){message.setTextColor(c.getColor(R.color.ink));message.setTextSize(16);}
            return dialog;
        }
    }
}
