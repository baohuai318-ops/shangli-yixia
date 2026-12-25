package org.unione.app;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.animation.ValueAnimator;
import android.widget.ProgressBar;

/** Rounded, quiet progress treatment; displayed completion is never fabricated. */
final class SoftProgress extends ProgressBar {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private float shown;
    private long last;
    SoftProgress(Context c){super(c,null,android.R.attr.progressBarStyleHorizontal);}
    @Override protected synchronized void onDraw(Canvas canvas){
        if(getWidth()<=0||getHeight()<=0)return;
        long now=SystemClock.uptimeMillis();boolean motion=ValueAnimator.areAnimatorsEnabled()&&isShown();
        float dt=last==0?16:Math.min(50,now-last);last=now;
        float h=getHeight(),w=getWidth(),top=h*.17f,bottom=h*.83f,rad=(bottom-top)/2;
        paint.setShader(null);paint.setColor(getContext().getColor(R.color.rule));
        canvas.drawRoundRect(0,top,w,bottom,rad,rad,paint);
        float left=0,right;
        if(isIndeterminate()){
            // Moving capsule communicates activity without claiming a percentage.
            float phase=motion?(now%2400)/2400f:.5f;
            float eased=(float)((1-Math.cos(phase*Math.PI*2))/2);
            float length=w*.28f;left=eased*(w-length);right=left+length;
        }else{
            float target=Math.max(0,Math.min(1,(float)getProgress()/Math.max(1,getMax())));
            if(!motion)shown=target;
            else {shown+=(target-shown)*(1-(float)Math.exp(-dt/135f));if(Math.abs(shown-target)<.002f)shown=target;}
            right=w*shown;
        }
        if(right-left>0){
            paint.setShader(new LinearGradient(left,0,Math.max(left+1,right),0,0xffc95b75,0xffeab1bb,Shader.TileMode.CLAMP));
            canvas.drawRoundRect(left,top,right,bottom,rad,rad,paint);paint.setShader(null);
        }
        if(motion&&(isIndeterminate()||Math.abs(shown-(float)getProgress()/Math.max(1,getMax()))>.002f))postInvalidateOnAnimation();
    }
}