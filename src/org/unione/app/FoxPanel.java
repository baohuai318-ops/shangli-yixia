package org.unione.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.Random;

final class FoxPanel extends ScrollView {
    private final TextView caption,source;
    private final String[] words={"正在火速查询中…","别急，先伸个懒腰吧","再等等，小狐狸还在跑","正在整理，喝口水吧","稍等一下，正在核对信息"};
    private final Random random=new Random();
    private int last;
    private final Runnable change=new Runnable(){
        public void run(){
            if(!isShown())return;
            last=(last+1+random.nextInt(words.length-1))%words.length;
            if(ValueAnimator.areAnimatorsEnabled()){
                caption.animate().alpha(0).translationY(-3).setDuration(190).withEndAction(()->{
                    caption.setText(words[last]);caption.setTranslationY(4);caption.animate().translationY(0).alpha(1).setDuration(250).start();
                }).start();
            } else caption.setText(words[last]);
            postDelayed(this,3600);
        }
    };
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    FoxPanel(Activity a,String title,TextView detail,ProgressBar progress){
        super(a);
        source=detail;
        setFillViewport(true);setBackground(new CampusBackdrop(a));setVisibility(GONE);
        LinearLayout box=new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);box.setGravity(Gravity.CENTER);
        box.setPadding(dp(28),dp(12),dp(28),dp(68));addView(box);
        TextView h=new TextView(a);h.setText(title);h.setTextColor(a.getColor(R.color.ink));
        h.setTypeface(Typeface.DEFAULT_BOLD);h.setTextSize(23);h.setGravity(Gravity.CENTER);box.addView(h);
        box.addView(new Runner(a),dp(210),dp(116));
        int width=Math.min(dp(346),a.getResources().getDisplayMetrics().widthPixels-dp(56));
        ((ViewGroup)progress.getParent()).removeView(progress);
        box.addView(progress,width,dp(10));
        caption=new TextView(a);caption.setTextSize(16);caption.setTextColor(a.getColor(R.color.accent));
        caption.setPadding(0,dp(12),0,dp(8));caption.setGravity(Gravity.CENTER);
        caption.setText(words[last=random.nextInt(words.length)]);box.addView(caption);
        TextView line=new TextView(a);line.setTextSize(14);line.setTextColor(a.getColor(R.color.muted));line.setGravity(Gravity.CENTER);
        line.setText(detail.getText());line.setMaxLines(3);line.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(line,-1,-2);
        detail.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int i,int n,int k){}
            public void onTextChanged(CharSequence s,int i,int n,int k){line.setText(s);}
            public void afterTextChanged(android.text.Editable e){}
        });
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-1);lp.topMargin=dp(65);
        a.addContentView(this,lp);
    }
    void active(boolean yes){
        source.setVisibility(yes?GONE:VISIBLE);
        setVisibility(yes?VISIBLE:GONE);
        removeCallbacks(change);if(yes)postDelayed(change,3500);
    }
    @Override protected void onDetachedFromWindow(){removeCallbacks(change);super.onDetachedFromWindow();}

    private static class CampusBackdrop extends android.graphics.drawable.Drawable {
        private final Bitmap photo; private final boolean night;
        private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        CampusBackdrop(Activity a){photo=BitmapFactory.decodeResource(a.getResources(),R.drawable.sync_campus);night=(a.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;}
        @Override public void draw(Canvas canvas){
            Rect b=getBounds();float w=b.width(),h=b.height();
            if(w<=0||h<=0)return;
            brush.setShader(new LinearGradient(0,b.top,0,b.bottom,night?0xff211620:0xfff7e8ec,night?0xff19141b:0xfffaf5f7,Shader.TileMode.CLAMP));canvas.drawRect(b,brush);brush.setShader(null);
            if(photo!=null){
                float target=h*.66f;float scale=Math.max(w/photo.getWidth(),target/photo.getHeight());
                float iw=photo.getWidth()*scale,ih=photo.getHeight()*scale;
                canvas.save();canvas.clipRect(b.left,b.top,b.right,b.top+target);
                RectF dest=new RectF(b.left+(w-iw)/2,b.top+(target-ih)/2,b.left+(w+iw)/2,b.top+(target+ih)/2);
                brush.setAlpha(138);canvas.drawBitmap(photo,null,dest,brush);brush.setAlpha(255);
                brush.setShader(new LinearGradient(0,b.top,0,b.top+target,night?new int[]{0xa019141b,0xd019141b,0xff19141b}:new int[]{0x40fbf1f3,0xb4f9edf0,0xfff9f2f4},new float[]{0,.48f,1},Shader.TileMode.CLAMP));
                canvas.drawRect(b.left,b.top,b.right,b.top+target,brush);brush.setShader(null);canvas.restore();
            }
        }
        @Override public void setAlpha(int n){}
        @Override public void setColorFilter(ColorFilter f){}
        @Override public int getOpacity(){return android.graphics.PixelFormat.OPAQUE;}
    }

    static class Runner extends View{
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path=new Path();
        private boolean running=true;
        Runner(Activity a){super(a);}
        void setRunning(boolean value){if(running!=value){running=value;invalidate();}}
        void oval(Canvas c,int color,float x,float y,float w,float h){
            p.setColor(color);c.drawOval(x-w,y-h,x+w,y+h,p);
        }
        void tri(Canvas c,int color,float x,float y,float u,float v,float z,float w){
            path.reset();path.moveTo(x,y);path.lineTo(u,v);path.lineTo(z,w);path.close();p.setColor(color);c.drawPath(path,p);
        }
        void leg(Canvas c,float x,float swing,int color){
            c.save();c.translate(x,5);c.rotate(swing);
            p.setColor(color);c.drawRoundRect(-4,-1,4,20,4,4,p);
            oval(c,0xff55334a,1,20,5,3);c.restore();
        }
        @Override protected void onDraw(Canvas c){
            boolean move=running&&ValueAnimator.areAnimatorsEnabled()&&isShown()&&getWindowVisibility()==VISIBLE;
            double t=move?android.os.SystemClock.uptimeMillis()%660/660.0:0.10;
            float k=(float)Math.sin(t*Math.PI*2),bounce=4*k*k;
            c.scale(getWidth()/210f,getHeight()/116f);
            oval(c,0x204359b6,105,91,42-bounce,4);
            for(int j=0;j<3;j++)oval(c,0xffb6c7f8,47-((float)t*31+j*13)%36,60+j*10,6-j,1.35f);
            c.translate(105,63-bounce);
            int orange=0xffff812e,cream=0xfffff5db,dark=0xff392c45;
            c.save();c.translate(-16,-2);c.rotate(18+k*8);
            path.reset();path.moveTo(0,5);path.cubicTo(-20,20,-36,9,-46,-5);path.cubicTo(-28,-3,-21,-20,0,-4);path.close();
            p.setColor(orange);c.drawPath(path,p);c.clipPath(path);oval(c,cream,-49,0,18,18);c.restore();
            leg(c,-12,-k*56,0xffcc5725);leg(c,12,k*56,0xffcc5725);
            oval(c,orange,0,0,26,14);oval(c,cream,6,7,15,7);
            leg(c,-14,k*58,orange);leg(c,12,-k*58,orange);
            c.translate(21,-10);c.rotate(4*k);
            tri(c,orange,-18,-6,-22,-28,1,-13);tri(c,orange,2,-12,15,-26,16,0);
            tri(c,dark,-21,-20,-22,-28,-14,-22);tri(c,dark,10,-20,15,-26,15,-18);
            oval(c,orange,0,0,20,17);tri(c,orange,9,-10,28,3,9,12);
            oval(c,cream,6,9,15,8);tri(c,cream,5,2,28,3,12,15);
            oval(c,dark,10,-4,2,2.8f);oval(c,dark,26,3,3,2.6f);oval(c,0xffef5629,2,1,4,2);
            if(move)postInvalidateDelayed(33);
        }
    }
}