package org.unione.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.widget.Switch;
import java.util.HashMap;
import java.util.WeakHashMap;

/** Native Switch semantics and layout, with one shared, directly drawn jelly track. */
final class JellySwitch extends Switch {
    // Some existing settings listeners rebuild the entire settings page synchronously.
    // Keep only transient motion per activity/key so the replacement switch continues the same
    // transition. No settings, listener, checked state or persistence behavior is changed.
    private static final WeakHashMap<Context,HashMap<String,Transition>> ACTIVE=new WeakHashMap<>();
    private static final class Transition {
        final JellySwitchMotion.Frame from;final boolean target;final long start;
        Transition(JellySwitchMotion.Frame from,boolean target){this.from=from;this.target=target;start=SystemClock.uptimeMillis();}
        boolean finished(long now){return now-start>=JellySwitchMotion.DURATION_MS;}
        JellySwitchMotion.Frame frame(long now){return JellySwitchMotion.sample(from,target,(now-start)/(float)JellySwitchMotion.DURATION_MS);}
    }
    private String motionKey;
    private Transition transition;
    private JellyTrack jelly;
    private JellySwitchMotion.Frame dragFrame,releaseFrame;
    private boolean dragCandidate,dragging;
    private float dragX,dragY,dragStart;
    private final int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    JellySwitch(Context context,String motionKey){
        super(context);this.motionKey=motionKey;
        setShowText(false);setSplitTrack(false);setSwitchPadding(dp(10));setSwitchMinWidth(dp(52));
        setMinHeight(Math.max(getMinHeight(),dp(48)));
        setThumbDrawable(new Spacer(dp(24),dp(24)));
        jelly=new JellyTrack();setTrackDrawable(jelly);
        // Drop platform theme tint only, because the shared track owns the neutral/USST-red gradient.
        setThumbTintList(null);setTrackTintList(null);
    }
    private Transition remembered(){
        HashMap<String,Transition> map=ACTIVE.get(getContext());
        return motionKey==null||map==null?null:map.get(motionKey);
    }
    private void remember(Transition next){
        if(motionKey==null)return;
        if(next==null){
            HashMap<String,Transition> map=ACTIVE.get(getContext());
            if(map!=null&&map.get(motionKey)==transition)map.remove(motionKey);
        }else ACTIVE.computeIfAbsent(getContext(),ignored->new HashMap<>()).put(motionKey,next);
    }
    private JellySwitchMotion.Frame currentFrame(){
        if(releaseFrame!=null)return releaseFrame;if(dragFrame!=null)return dragFrame;
        Transition t=transition;long now=SystemClock.uptimeMillis();
        return t==null||!ValueAnimator.areAnimatorsEnabled()?JellySwitchMotion.rest(isChecked()):t.frame(now);
    }
    private void startMotion(JellySwitchMotion.Frame from,boolean target){
        Transition next=new Transition(from,target);transition=next;remember(next);invalidate();
    }
    @Override public void setChecked(boolean checked){
        if(jelly==null){super.setChecked(checked);return;}
        // Begin before super: a checked-change callback may synchronously replace this view.
        if(checked!=isChecked()&&isAttachedToWindow()&&ValueAnimator.areAnimatorsEnabled())startMotion(currentFrame(),checked);
        else if(checked!=isChecked()&&isAttachedToWindow()){remember(null);transition=null;}
        super.setChecked(checked);invalidate();
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();Transition t=remembered();long now=SystemClock.uptimeMillis();
        if(t!=null&&t.target==isChecked()&&!t.finished(now)&&ValueAnimator.areAnimatorsEnabled())transition=t;
        else{transition=null;invalidate();}
    }
    @Override protected void onDetachedFromWindow(){
        dragging=dragCandidate=false;dragFrame=releaseFrame=null;
        // The keyed transition is purely transient; a synchronously rebuilt row can take it over.
        super.onDetachedFromWindow();
    }
    @Override public void jumpDrawablesToCurrentState(){
        super.jumpDrawablesToCurrentState();
        // The platform calls this on visibility changes. Keep the custom transition only when attached;
        // reduced motion is checked on every actual draw.
        if(!isAttachedToWindow()){transition=null;dragging=dragCandidate=false;dragFrame=releaseFrame=null;}
        invalidate();
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent e){
        if(jelly==null)return super.onTouchEvent(e);
        int action=e.getActionMasked();
        if(action==android.view.MotionEvent.ACTION_DOWN){
            dragCandidate=dragging=false;dragFrame=releaseFrame=null;
            if(isEnabled()){
                Rect thumb=getThumbDrawable().getBounds();
                int slop=android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
                dragCandidate=e.getX()>=thumb.left-slop&&e.getX()<=thumb.right+slop&&e.getY()>=thumb.top-slop&&e.getY()<=thumb.bottom+slop;
                dragX=e.getX();dragY=e.getY();dragStart=currentFrame().position();
            }
        }else if(action==android.view.MotionEvent.ACTION_MOVE&&dragCandidate){
            float dx=e.getX()-dragX,dy=e.getY()-dragY;int slop=android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if(!dragging&&Math.abs(dy)>slop&&Math.abs(dy)>Math.abs(dx))dragCandidate=false;
            if(dragCandidate&&(dragging||Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy))){
                if(!dragging){dragging=true;remember(null);transition=null;}
                float travel=Math.max(1,jelly.getBounds().width()-dp(30));
                if(getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)dx=-dx;
                dragFrame=new JellySwitchMotion.Frame(Math.max(0,Math.min(1,dragStart+dx/travel)),0);
                invalidate();
            }
        }else if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL){
            boolean wasDragging=dragging;JellySwitchMotion.Frame from=dragFrame;
            dragging=dragCandidate=false;dragFrame=null;
            if(wasDragging&&from!=null){
                releaseFrame=from;Transition prior=transition;
                boolean handled;
                try{handled=super.onTouchEvent(e);}finally{releaseFrame=null;}
                // The platform decides checked state (threshold/velocity/cancel); settle visually to
                // that exact result without firing a second listener.
                if(prior==transition&&isAttachedToWindow()&&ValueAnimator.areAnimatorsEnabled())startMotion(from,isChecked());
                else invalidate();
                return handled;
            }
        }
        return super.onTouchEvent(e);
    }

    private class JellyTrack extends Drawable {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private int alpha=255;
        @Override public int getIntrinsicWidth(){return dp(52);}
        @Override public int getIntrinsicHeight(){return dp(32);}
        @Override public void draw(Canvas canvas){
            Rect b=getBounds();if(b.isEmpty())return;
            if(!ValueAnimator.areAnimatorsEnabled()&&!dragging){remember(null);transition=null;}
            Transition t=transition;long now=SystemClock.uptimeMillis();
            if(t!=null&&t.finished(now)){remember(null);transition=null;t=null;}
            JellySwitchMotion.Frame f=currentFrame();
            if(t!=null&&!dragging&&isShown()&&getWindowVisibility()==VISIBLE)JellySwitch.this.postInvalidateOnAnimation();
            float position=f.position(),colorProgress=Math.max(0,Math.min(1,position));
            boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
            int offTop=dark?0xff5d606b:0xffdcdde1,offBottom=dark?0xff454954:0xffc7c8ce;
            int onTop=dark?0xffe4a7b7:0xfff4cbd5,onBottom=dark?0xffc48296:0xffe3a5b3;
            int enabledAlpha=isEnabled()?255:125;
            float left=b.left,top=b.top,right=b.right,bottom=b.bottom,h=bottom-top,w=right-left;
            float radius=Math.min(h/2f,w/2f);
            if(radius<=0)return;
            paint.setAlpha(alpha*enabledAlpha/255);
            paint.setShader(new LinearGradient(left,top,left,bottom,blend(offTop,onTop,colorProgress),blend(offBottom,onBottom,colorProgress),Shader.TileMode.CLAMP));
            canvas.drawRoundRect(left,top,right,bottom,radius,radius,paint);
            paint.setShader(null);
            float r=Math.min(dp(12),Math.min(w/2f-1f,h/2f-1f));if(r<=0)return;
            float margin=Math.min(dp(4),Math.max(1,w/2f-r));float centerTravel=Math.max(0,w-2*(r+margin));
            if(JellySwitch.this.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)position=1-position;
            float cx=left+r+margin+centerTravel*position,cy=(top+bottom)/2;
            float halfWidth=r*(1+f.stretch()),halfHeight=r*(1-f.stretch()*.30f);
            halfWidth=Math.max(1,Math.min(halfWidth,Math.min(cx-left-1,right-cx-1)));
            halfHeight=Math.max(1,Math.min(halfHeight,h/2f-1));
            float round=Math.min(halfWidth,halfHeight);
            paint.setColor(0x31000000);paint.setAlpha((49*alpha*enabledAlpha)/(255*255));
            canvas.drawRoundRect(cx-halfWidth,cy-halfHeight+dp(1),cx+halfWidth,cy+halfHeight+dp(1),round,round,paint);
            paint.setColor(0xfffffbfc);paint.setAlpha(alpha*enabledAlpha/255);
            canvas.drawRoundRect(cx-halfWidth,cy-halfHeight,cx+halfWidth,cy+halfHeight,round,round,paint);
        }
        private int blend(int a,int b,float f){
            int r=Math.round(((a>>16)&255)*(1-f)+((b>>16)&255)*f),g=Math.round(((a>>8)&255)*(1-f)+((b>>8)&255)*f),bl=Math.round((a&255)*(1-f)+(b&255)*f);
            return 0xff000000|r<<16|g<<8|bl;
        }
        @Override public void setAlpha(int value){alpha=value;invalidateSelf();}
        @Override public void setColorFilter(ColorFilter filter){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    /** A transparent native thumb serves Switch's hit-testing, measurement and drag semantics. */
    private static class Spacer extends Drawable {
        private final int width,height;Spacer(int w,int h){width=w;height=h;}
        @Override public int getIntrinsicWidth(){return width;}
        @Override public int getIntrinsicHeight(){return height;}
        @Override public void draw(Canvas c){}
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(ColorFilter f){}
        @Override public int getOpacity(){return PixelFormat.TRANSPARENT;}
    }
}
