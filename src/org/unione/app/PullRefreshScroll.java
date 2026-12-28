package org.unione.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** One opt-in page-level pull gesture; the caller supplies its existing explicit refresh action. */
final class PullRefreshScroll extends ScrollView {
    private final LinearLayout indicator;
    private final FoxPanel.Runner fox;
    private final TextView hint;
    private final float slop;
    private final java.util.function.BooleanSupplier allowed;
    private final Runnable refreshAction;
    private final String accessibilityLabel;
    private float downX,downY,base;
    private boolean eligible,dragging,consuming;
    private android.animation.ValueAnimator settling;
    private static final int REFRESH_ACTION=0x01020001;
    PullRefreshScroll(Activity activity,java.util.function.BooleanSupplier allowed,Runnable refreshAction,String accessibilityLabel){
        super(activity);this.allowed=allowed;this.refreshAction=refreshAction;this.accessibilityLabel=accessibilityLabel;
        slop=android.view.ViewConfiguration.get(activity).getScaledTouchSlop();setOverScrollMode(View.OVER_SCROLL_NEVER);
        indicator=new LinearLayout(activity);indicator.setGravity(Gravity.CENTER);indicator.setVisibility(View.INVISIBLE);
        indicator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        fox=new FoxPanel.Runner(activity);fox.setRunning(false);indicator.addView(fox,dp(54),dp(34));
        hint=new TextView(activity);hint.setText("\u4e0b\u62c9\u5237\u65b0");Chrome.type(hint,12);hint.setTextColor(activity.getColor(R.color.muted));
        indicator.addView(hint,-2,-2);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private boolean canRefresh(){return isAttachedToWindow()&&allowed.getAsBoolean();}
    View indicator(){return indicator;}
    int indicatorHeight(){return dp(58);}
    private boolean controlOwnsTouch(View target,float rawX,float rawY){
        android.graphics.Rect bounds=new android.graphics.Rect();
        if(!target.getLocalVisibleRect(bounds))return false;
        int[] screen=new int[2];target.getLocationOnScreen(screen);bounds.offset(screen[0],screen[1]);
        if(!bounds.contains((int)rawX,(int)rawY))return false;
        if(target instanceof android.widget.SeekBar||target instanceof android.widget.Switch||target instanceof android.widget.EditText
                ||target instanceof android.widget.HorizontalScrollView||target instanceof android.webkit.WebView)return true;
        if(target instanceof android.view.ViewGroup group)
            for(int i=group.getChildCount()-1;i>=0;i--)if(controlOwnsTouch(group.getChildAt(i),rawX,rawY))return true;
        return false;
    }
    private float pulled(){return getChildCount()==0?0:getChildAt(0).getTranslationY();}
    private void position(float pixels){
        if(getChildCount()==0)return;
        float limit=dp(90),y=Math.max(0,Math.min(limit,pixels));
        getChildAt(0).setTranslationY(y);
        indicator.setTranslationY(Math.min(0,y-dp(58)));
        indicator.setAlpha(Math.min(1,y/dp(44)));
        indicator.setVisibility(y>0?View.VISIBLE:View.INVISIBLE);
        String text=y>=dp(58)?"\u677e\u624b\u5237\u65b0":"\u4e0b\u62c9\u5237\u65b0";if(!text.contentEquals(hint.getText()))hint.setText(text);
    }
    private void stopSettle(){if(settling!=null){settling.removeAllUpdateListeners();settling.removeAllListeners();settling.cancel();settling=null;}}
    private void settle(boolean fire){
        stopSettle();boolean refresh=fire&&canRefresh();fox.setRunning(refresh);
        float from=pulled();
        if(from>0&&android.animation.ValueAnimator.areAnimatorsEnabled()){
            android.animation.ValueAnimator a=android.animation.ValueAnimator.ofFloat(from,0);settling=a;
            a.setDuration(190);a.setInterpolator(new android.view.animation.PathInterpolator(.23f,1f,.32f,1f));
            a.addUpdateListener(v->position((float)v.getAnimatedValue()));
            a.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator v){if(settling==a){settling=null;fox.setRunning(false);position(0);}}});a.start();
        }else{fox.setRunning(false);position(0);}
        if(refresh){performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);refreshAction.run();}
    }
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){
        int action=event.getActionMasked();
        if(action==android.view.MotionEvent.ACTION_DOWN){
            base=pulled();stopSettle();fox.setRunning(false);downX=event.getX();downY=event.getY();
            eligible=!canScrollVertically(-1)&&canRefresh()&&!controlOwnsTouch(this,event.getRawX(),event.getRawY());dragging=false;consuming=false;
            if(!eligible&&base>0)settle(false);
        }else if(action==android.view.MotionEvent.ACTION_POINTER_DOWN){
            eligible=false;if(dragging){dragging=false;settle(false);}if(consuming)return true;
        }else if(action==android.view.MotionEvent.ACTION_MOVE&&eligible){
            float dx=event.getX()-downX,dy=event.getY()-downY;
            if(!dragging){
                if(PullRefreshMotion.relinquish(dx,dy,slop)){eligible=false;if(base>0)settle(false);}
                else if(PullRefreshMotion.starts(dx,dy,slop)){
                    dragging=true;consuming=true;
                    android.view.MotionEvent cancel=android.view.MotionEvent.obtain(event);cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                }
            }
            if(dragging){
                position(PullRefreshMotion.distance(base,dy,slop,dp(58),dp(90)));return true;
            }
            if(consuming)return true;
        }else if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL){
            boolean handled=consuming;
            if(dragging||base>0)settle(PullRefreshMotion.commit(dragging,action==android.view.MotionEvent.ACTION_UP,pulled(),dp(58)));
            dragging=eligible=consuming=false;if(handled)return true;
        }
        if(consuming)return true;
        boolean handled=super.dispatchTouchEvent(event);return handled||action==android.view.MotionEvent.ACTION_DOWN&&eligible;
    }
    @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){
        super.onInitializeAccessibilityNodeInfo(info);
        if(canRefresh())info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(REFRESH_ACTION,accessibilityLabel));
    }
    @Override public boolean performAccessibilityAction(int action,Bundle args){
        if(action==REFRESH_ACTION&&canRefresh()){refreshAction.run();return true;}return super.performAccessibilityAction(action,args);
    }
    @Override protected void onDetachedFromWindow(){stopSettle();fox.setRunning(false);position(0);super.onDetachedFromWindow();}
}
