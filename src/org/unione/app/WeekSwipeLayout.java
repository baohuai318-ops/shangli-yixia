package org.unione.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/** Lets a horizontal week gesture take over the grid, without stealing vertical scroll or course taps. */
final class WeekSwipeLayout extends FrameLayout {
    interface Listener { void changeWeek(int step, float entryOffset); }
    private final boolean previous, next;
    private final Listener listener;
    private final float density;
    private final int slop;
    private int pointer = -1;
    private boolean dragging, rejected;
    private float downX, downY, startOffset;
    private VelocityTracker velocity;

    WeekSwipeLayout(Context context, boolean previous, boolean next, Listener listener) {
        super(context);
        this.previous = previous; this.next = next; this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClipChildren(true);
    }
    private View grid() { return getChildCount() == 0 ? null : getChildAt(0); }
    private void begin(MotionEvent e) {
        clearTracker(); velocity = VelocityTracker.obtain(); velocity.addMovement(e);
        pointer = e.getPointerId(0); dragging = rejected = false;
        downX=e.getX(); downY=e.getY();
        View child=grid();
        if(child!=null){child.animate().cancel();startOffset=child.getTranslationX();}else startOffset=0;
    }
    private void clearTracker(){if(velocity!=null){velocity.recycle();velocity=null;}}
    private float distance(MotionEvent e) { int i=e.findPointerIndex(pointer);return i<0?0:e.getX(i)-downX; }
    private boolean canStart(MotionEvent e) {
        int i=e.findPointerIndex(pointer); if(i<0||rejected)return false;
        float x=Math.abs(e.getX(i)-downX),y=Math.abs(e.getY(i)-downY);
        if(y>slop && y>=x){rejected=true;return false;}
        if(x>slop && x>y*1.3f){dragging=true;getParent().requestDisallowInterceptTouchEvent(true);return true;}
        return false;
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e){
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN: begin(e);return false;
            case MotionEvent.ACTION_MOVE: return dragging||canStart(e);
            case MotionEvent.ACTION_POINTER_DOWN: case MotionEvent.ACTION_CANCEL: case MotionEvent.ACTION_UP:
                if(!dragging)finish(false,0,0);return dragging;
            default:return dragging;
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){if(pointer==-1)begin(e);return true;}
        if(velocity!=null)velocity.addMovement(e);
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_MOVE:
                if(dragging||canStart(e)){
                    float dx=distance(e), x=startOffset+dx;
                    if((x>0&&!previous)||(x<0&&!next))x*=.18f;
                    View child=grid();if(child!=null)child.setTranslationX(Math.max(-getWidth(),Math.min(getWidth(),x)));
                } return true;
            case MotionEvent.ACTION_UP:
                float dx=distance(e),vx=0;if(velocity!=null){velocity.computeCurrentVelocity(1000);vx=velocity.getXVelocity(pointer);}
                finish(dragging,dx,vx);return true;
            case MotionEvent.ACTION_CANCEL: case MotionEvent.ACTION_POINTER_DOWN: case MotionEvent.ACTION_POINTER_UP:
                finish(false,0,0);return true;
            default:return true;
        }
    }
    private void finish(boolean commit,float dx,float vx){
        View child=grid();float width=Math.max(1,getWidth());
        // A deliberate flick can cross weeks before the full distance threshold, but not a tap.
        boolean fling=Math.abs(dx)>slop*2 && Math.abs(vx)>650*density && Math.signum(dx)==Math.signum(vx);
        int step=dx<0?1:-1;
        boolean change=commit && (Math.abs(dx)>width*.24f||fling) && (step<0?previous:next);
        pointer=-1;dragging=false; rejected=false; clearTracker();
        if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
        if(change){
            float remaining=width-(child==null?0:Math.abs(child.getTranslationX()));
            listener.changeWeek(step,step*Math.min(width*.48f,Math.max(0,remaining)));
        }else settle(0);
    }
    void enter(float offset){View child=grid();if(child==null||!ValueAnimator.areAnimatorsEnabled())return;child.setTranslationX(offset);settle(0);}
    private void settle(float target){
        View child=grid();if(child==null)return;child.animate().cancel();
        if(!ValueAnimator.areAnimatorsEnabled())child.setTranslationX(target);
        else child.animate().translationX(target).setDuration(230).setInterpolator(new DecelerateInterpolator(1.8f)).start();
    }
    @Override protected void onDetachedFromWindow(){clearTracker();View child=grid();if(child!=null)child.animate().cancel();super.onDetachedFromWindow();}
}
