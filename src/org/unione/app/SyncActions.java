package org.unione.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;

/** Footer for synchronization and authentication pages, inside the inset-aware root. */
final class SyncActions {
    private SyncActions(){}
    static LinearLayout footer(Context c,Button back,Button primary,Button secondary){
        LinearLayout footer=new LinearLayout(c);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(dp(c,12),dp(c,8),dp(c,12),dp(c,10));
        GradientDrawable panel=new GradientDrawable();
        panel.setColor(c.getColor(R.color.paper));
        panel.setCornerRadii(new float[]{dp(c,20),dp(c,20),dp(c,20),dp(c,20),0,0,0,0});
        footer.setBackground(panel);
        boolean stack=c.getResources().getConfiguration().screenWidthDp<340||
                c.getResources().getConfiguration().fontScale>=1.35f;
        LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);
        footer.addView(row,new LinearLayout.LayoutParams(-1,-2));
        if(stack&&secondary!=null){
            row.addView(back,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams side=new LinearLayout.LayoutParams(0,-2,1);
            side.setMarginStart(dp(c,8));row.addView(secondary,side);
            LinearLayout.LayoutParams main=new LinearLayout.LayoutParams(-1,-2);
            main.topMargin=dp(c,8);footer.addView(primary,main);
        }else{
            row.addView(back,new LinearLayout.LayoutParams(-2,-2));
            LinearLayout.LayoutParams main=new LinearLayout.LayoutParams(0,-2,1);
            // Keep the weighted center slot even while the primary action is hidden.
            android.widget.FrameLayout primarySlot=new android.widget.FrameLayout(c);
            primarySlot.addView(primary,new android.widget.FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL));
            main.setMarginStart(dp(c,8));row.addView(primarySlot,main);
            if(secondary!=null){
                LinearLayout.LayoutParams side=new LinearLayout.LayoutParams(-2,-2);
                side.setMarginStart(dp(c,8));row.addView(secondary,side);
            }
        }
        return footer;
    }
    private static int dp(Context c,int n){return ButtonChrome.dp(c,n);}
}
