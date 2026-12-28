package org.unione.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import android.widget.SeekBar;

/**
 * Native SeekBar interaction and accessibility with a thicker, theme-aware score scale.
 * No animation or snapping: the displayed thumb follows the native progress immediately.
 */
final class ForecastScoreSlider extends SeekBar {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final float labelSize;

    ForecastScoreSlider(Context context){
        super(context);
        density=getResources().getDisplayMetrics().density;
        labelSize=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,12,getResources().getDisplayMetrics());
        int inset=Math.round(dp(16));
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        setPadding(inset,0,inset,0);
        setBackground(null);
        setSplitTrack(false);
        setMinimumHeight(Math.round(dp(48)));
    }

    private float dp(float value){return value*density;}

    private void labelStyle(){
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(labelSize);
        paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        paint.setTextAlign(Paint.Align.CENTER);
    }

    /** Explicit measured height keeps the pass label clear even with large system text. */
    int preferredHeight(){
        labelStyle();
        Paint.FontMetrics fm=paint.getFontMetrics();
        return (int)Math.ceil(dp(51)+(fm.bottom-fm.top)+dp(5));
    }

    @Override protected synchronized void onDraw(Canvas canvas){
        float left=getPaddingLeft(),right=Math.max(left,getWidth()-getPaddingRight());
        if(right<=left)return;
        float y=dp(25),half=dp(6),r=dp(11);
        float thumb=ForecastTrackGeometry.x(left,right,getMax()>0?(float)getProgress()/getMax():0);
        // 60 is exactly 60/100 of the native horizontal drag interval, not 60% of the outer view.
        float pass=ForecastTrackGeometry.x(left,right,60f/100f);
        int accent=getContext().getColor(R.color.accent);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(R.color.rule));
        canvas.drawRoundRect(left,y-half,right,y+half,half,half,paint);
        if(thumb>left){
            paint.setColor(accent);
            canvas.drawRoundRect(left,y-half,thumb,y+half,half,half,paint);
        }

        if(isFocused()||isPressed()){
            paint.setColor(getContext().getColor(R.color.tint));
            canvas.drawCircle(thumb,y,r+dp(3),paint);
        }
        paint.setColor(getContext().getColor(R.color.surface));
        canvas.drawCircle(thumb,y,r,paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.3f));
        paint.setColor(accent);
        canvas.drawCircle(thumb,y,r-dp(1.15f),paint);

        // Tick and label sit below the thumb, visible even when the score is exactly 60.
        paint.setColor(getContext().getColor(R.color.muted));
        paint.setStrokeWidth(dp(1.8f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawLine(pass,dp(40),pass,dp(47),paint);
        labelStyle();
        Paint.FontMetrics fm=paint.getFontMetrics();
        canvas.drawText("60分",pass,dp(51)-fm.top,paint);
    }
}
