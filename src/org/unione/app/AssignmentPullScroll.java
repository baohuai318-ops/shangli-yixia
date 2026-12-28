package org.unione.app;

import android.animation.*;
import android.content.Context;
import android.os.Bundle;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.BooleanSupplier;

/** Top-only direct manipulation; the caller owns the actual status request. */
final class AssignmentPullScroll extends ScrollView {
    private static final int REFRESH_ACTION=0x01020002;
    private final TextView indicator;
    private final BooleanSupplier allowed;
    private final Runnable refresh;
    private final float density,slop;
    private float startX,startY,base;
    private boolean eligible,dragging,consuming,busy;
    private ValueAnimator animator;

    AssignmentPullScroll(Context c,TextView indicator,BooleanSupplier allowed,Runnable refresh){
        super(c);this.indicator=indicator;this.allowed=allowed;this.refresh=refresh;
        density=getResources().getDisplayMetrics().density;slop=ViewConfiguration.get(c).getScaledTouchSlop();
        setOverScrollMode(View.OVER_SCROLL_NEVER);
    }
    private float dp(float n){return n*density;}
    private boolean canRefresh(){return !busy&&allowed.getAsBoolean();}
    private float pulled(){return getChildCount()==0?0:getChildAt(0).getTranslationY();}
    private void position(float y){
        y=Math.max(0,Math.min(dp(90),y));if(getChildCount()>0)getChildAt(0).setTranslationY(y);
        indicator.setTranslationY(Math.min(0,y-dp(48)));
        indicator.setAlpha(Math.min(1,y/dp(40)));indicator.setVisibility(y>0?VISIBLE:INVISIBLE);
        String hint=busy?"正在刷新…":y>=dp(56)?"松手刷新":"下拉刷新";
        if(!hint.contentEquals(indicator.getText()))indicator.setText(hint);
    }
    private void stop(){
        if(animator!=null){animator.removeAllListeners();animator.removeAllUpdateListeners();animator.cancel();animator=null;}
    }
    private void settle(float target){
        stop();float from=pulled();
        if(!ValueAnimator.areAnimatorsEnabled()||Math.abs(from-target)<1){position(target);return;}
        ValueAnimator a=ValueAnimator.ofFloat(from,target);animator=a;a.setDuration(170);
        a.setInterpolator(new DecelerateInterpolator(1.5f));
        a.addUpdateListener(v->position((float)v.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator v){if(animator==a){animator=null;position(target);}}});
        a.start();
    }
    private void activate(){
        if(!canRefresh()){settle(busy?dp(48):0);return;}
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        refresh.run();
        settle(busy?dp(48):0);
    }
    void setBusy(boolean busy){this.busy=busy;settle(busy?dp(48):0);}
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            base=pulled();startX=event.getX();startY=event.getY();eligible=!canScrollVertically(-1)&&canRefresh()&&!editorAt(this,event.getRawX(),event.getRawY());
            dragging=consuming=false;
            if(eligible)stop();
        }else if(action==MotionEvent.ACTION_POINTER_DOWN){
            eligible=false;if(dragging){dragging=false;settle(busy?dp(48):0);}if(consuming)return true;
        }else if(action==MotionEvent.ACTION_MOVE&&eligible){
            float dx=event.getX()-startX,dy=event.getY()-startY;
            if(!dragging){
                if(dy< -slop||Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)){eligible=false;if(base>0)settle(0);}
                else if(dy>slop&&dy>Math.abs(dx)*1.2f){
                    dragging=consuming=true;MotionEvent cancel=MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                }
            }
            if(dragging){
                float y=base+Math.max(0,dy-slop)*.7f+Math.min(0,dy);
                if(y>dp(56))y=dp(56)+(y-dp(56))*.3f;position(y);return true;
            }
        }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            boolean handled=consuming;
            if(dragging&&action==MotionEvent.ACTION_UP&&pulled()>=dp(56))activate();
            else if(dragging||base>0)settle(busy?dp(48):0);
            eligible=dragging=consuming=false;if(handled)return true;
        }
        if(consuming)return true;
        boolean handled=super.dispatchTouchEvent(event);
        return handled||action==MotionEvent.ACTION_DOWN&&eligible;
    }

    // A drag beginning in a multiline editor or selectable question text belongs to that editor,
    // including selection handles. The title, card margin and remaining page still support pulls.
    private static boolean editorAt(View v,float x,float y){
        if(v.getVisibility()!=VISIBLE)return false;
        if(v instanceof android.widget.EditText||v instanceof TextView&&((TextView)v).isTextSelectable()){
            int[] p=new int[2];v.getLocationOnScreen(p);return x>=p[0]&&x<p[0]+v.getWidth()&&y>=p[1]&&y<p[1]+v.getHeight();
        }
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(editorAt(g.getChildAt(i),x,y))return true;}
        return false;
    }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
        super.onInitializeAccessibilityNodeInfo(info);
        if(canRefresh())info.addAction(new AccessibilityNodeInfo.AccessibilityAction(REFRESH_ACTION,"刷新这份作业"));
    }
    @Override public boolean performAccessibilityAction(int action,Bundle arguments){
        if(action==REFRESH_ACTION&&canRefresh()){activate();return true;}
        return super.performAccessibilityAction(action,arguments);
    }
    @Override protected void onDetachedFromWindow(){stop();position(0);super.onDetachedFromWindow();}
}
