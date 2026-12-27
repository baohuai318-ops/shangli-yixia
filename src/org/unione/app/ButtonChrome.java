package org.unione.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.Button;

/** One native, accessible action style across app-owned screens. */
final class ButtonChrome {
    enum Role { PRIMARY, TINT, SURFACE, BACK }
    private ButtonChrome(){}
    static int dp(Context c,int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    private static GradientDrawable fill(Context c,int color,int stroke){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);d.setCornerRadius(dp(c,24));
        if(stroke!=0)d.setStroke(dp(c,1),stroke);
        return d;
    }
    static Button create(Context c,String label,Role role){
        Button b=new Button(c);b.setText(label);style(b,role);return b;
    }
    static void style(Button b,Role role){
        Context c=b.getContext();int accent=c.getColor(R.color.accent),muted=c.getColor(R.color.muted);
        boolean primary=role==Role.PRIMARY,back=role==Role.BACK;
        int color=primary?c.getColor(R.color.on_primary):accent;
        int background=primary?accent:back?Color.TRANSPARENT:c.getColor(role==Role.SURFACE?R.color.surface:R.color.tint);
        int disabledFill=back?Color.TRANSPARENT:c.getColor(R.color.rule);
        b.setAllCaps(false);b.setMinWidth(dp(c,48));b.setMinimumWidth(dp(c,48));
        b.setMinHeight(dp(c,48));b.setMinimumHeight(dp(c,48));
        b.setTextSize(15);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);b.setPadding(dp(c,12),dp(c,8),dp(c,12),dp(c,8));
        b.setElevation(0);b.setTranslationZ(0);b.setStateListAnimator(null);b.setBackgroundTintList(null);
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{muted,color}));
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},fill(c,disabledFill,0));
        states.addState(new int[]{android.R.attr.state_focused},fill(c,background,primary?color:accent));
        states.addState(new int[]{},fill(c,background,0));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(primary?((color&0x00ffffff)|0x26000000):((accent&0x00ffffff)|0x1f000000)),states,fill(c,Color.WHITE,0)));
    }
}
