package org.unione.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;

import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** Presentation-only feedback. System animator duration scale and input haptics settings apply. */
final class DetailMotion {
    private DetailMotion(){}
    static boolean enabled(){return ValueAnimator.areAnimatorsEnabled();}
    static ValueAnimator animate(float from,float to,long duration,ValueAnimator.AnimatorUpdateListener update){
        ValueAnimator animator=ValueAnimator.ofFloat(from,to);
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator(1.6f));
        animator.addUpdateListener(update);
        animator.start();
        return animator;
    }
    /** Retarget while dragging, preserve the actual computed endpoint. Never interpolate unknown values. */
    static final class Metric {
        private final TextView view;
        private ValueAnimator animator;
        private String target="";
        private float shown=Float.NaN;
        Metric(TextView view){
            this.view=view;
            view.setFontFeatureSettings("tnum");
            view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
                public void onViewAttachedToWindow(View v){}
                public void onViewDetachedFromWindow(View v){cancel();try{shown=Float.parseFloat(target);}catch(NumberFormatException ex){shown=Float.NaN;}view.setText(target);}
            });
        }
        private void cancel(){if(animator!=null){animator.cancel();animator=null;}}
        void set(String value){
            if(value.equals(target)&&enabled())return;
            cancel();
            target=value;
            float next;
            try{next=Float.parseFloat(value);}catch(NumberFormatException ex){next=Float.NaN;}
            if(!enabled()||!view.isAttachedToWindow()||!Float.isFinite(shown)||!Float.isFinite(next)){
                shown=next;view.setText(value);return;
            }
            animator=animate(shown,next,125,a->{
                shown=(float)a.getAnimatedValue();
                view.setText(a.getAnimatedFraction()>=1?value:String.format(Locale.ROOT,"%.2f",shown));
            });
        }
    }
    /** Called only in the existing verified receipt path, with haptic only for a new submission. */
    static void confirmed(Activity a,boolean newSubmission){
        if(a.isFinishing()||a.isDestroyed())return;
        LinearLayout art=new LinearLayout(a);
        art.setGravity(android.view.Gravity.CENTER);
        int density=Math.round(a.getResources().getDisplayMetrics().density*58);
        Checkmark mark=new Checkmark(a);
        art.addView(mark,new LinearLayout.LayoutParams(density,density));
        art.setPadding(0,Math.round(a.getResources().getDisplayMetrics().density*8),0,0);
        new AssignmentChrome.Dialog(a).setTitle("作业已提交").setView(art).setPositiveButton("完成",(d,n)->a.finish()).show();
        if(newSubmission)mark.performHapticFeedback(android.os.Build.VERSION.SDK_INT>=30?HapticFeedbackConstants.CONFIRM:HapticFeedbackConstants.VIRTUAL_KEY);
    }
    private static final class Checkmark extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path(),segment=new Path();
        private final PathMeasure measure=new PathMeasure();
        private float progress=1;
        private ValueAnimator animator;
        Checkmark(Activity a){super(a);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onAttachedToWindow(){
            super.onAttachedToWindow();
            if(enabled()){progress=0;animator=DetailMotion.animate(0,1,280,a->{progress=(float)a.getAnimatedValue();invalidate();});}
        }
        @Override protected void onDetachedFromWindow(){if(animator!=null)animator.cancel();super.onDetachedFromWindow();}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float s=Math.min(getWidth(),getHeight()),x=getWidth()/2f,y=getHeight()/2f;
            paint.setStyle(Paint.Style.FILL);paint.setColor(getContext().getColor(R.color.mint));canvas.drawCircle(x,y,s*.46f,paint);
            path.reset();path.moveTo(x-s*.2f,y);path.lineTo(x-s*.06f,y+s*.14f);path.lineTo(x+s*.23f,y-s*.16f);
            measure.setPath(path,false);segment.reset();measure.getSegment(0,measure.getLength()*progress,segment,true);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(s*.064f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(getContext().getColor(R.color.secondary));canvas.drawPath(segment,paint);
        }
    }
}


