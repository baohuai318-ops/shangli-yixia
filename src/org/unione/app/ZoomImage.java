package org.unione.app;
import android.content.Context;
import android.graphics.*;
import android.view.*;
final class ZoomImage extends View {
    Bitmap image;float scale=1,x,y;
    final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    final ScaleGestureDetector pinch;
    final GestureDetector touch;
    ZoomImage(Context c){
        super(c);setContentDescription("校历图片，双击缩放，双指调整大小");
        pinch=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            public boolean onScale(ScaleGestureDetector d){zoom(scale*d.getScaleFactor(),d.getFocusX(),d.getFocusY());return true;}
        });
        pinch.setQuickScaleEnabled(false);
        touch=new GestureDetector(c,new GestureDetector.SimpleOnGestureListener(){
            public boolean onDown(MotionEvent e){return true;}
            public boolean onDoubleTap(MotionEvent e){zoom(scale>1.01f?1:3,e.getX(),e.getY());return true;}
            public boolean onScroll(MotionEvent a,MotionEvent b,float dx,float dy){
                if(!pinch.isInProgress()){x-=dx;y-=dy;clamp();}return true;
            }
        });
    }
    void set(Bitmap b){image=b;scale=1;x=y=0;if(b==null)invalidate();else clamp();}
    void focusRegion(float cx,float cy,float zoom){if(image==null||getWidth()==0||getHeight()==0)return;scale=zoom;x=getWidth()/2f-cx*image.getWidth()*fit()*scale;y=getHeight()/2f-cy*image.getHeight()*fit()*scale;clamp();}
    float fit(){return Math.min((float)getWidth()/image.getWidth(),(float)getHeight()/image.getHeight());}
    void zoom(float target,float px,float py){
        if(image==null)return;
        float s=Math.min(10,Math.max(1,target));x=px-(px-x)*s/scale;y=py-(py-y)*s/scale;scale=s;clamp();
    }
    static float bound(float offset,float window,float width){return width<=window?(window-width)/2:Math.max(window-width,Math.min(0,offset));}
    void clamp(){
        if(image==null)return;
        x=bound(x,getWidth(),image.getWidth()*fit()*scale);y=bound(y,getHeight(),image.getHeight()*fit()*scale);invalidate();
    }
    protected void onSizeChanged(int w,int h,int ow,int oh){clamp();}
    protected void onDraw(Canvas canvas){
        if(image==null)return;
        canvas.save();canvas.translate(x,y);canvas.scale(fit()*scale,fit()*scale);canvas.drawBitmap(image,0,0,paint);canvas.restore();
    }
    public boolean onTouchEvent(MotionEvent event){pinch.onTouchEvent(event);touch.onTouchEvent(event);return true;}
}