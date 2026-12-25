package org.unione.app;

import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;

/**
 * A small native glass lens for an overlay positioned above a separate content View.
 * The source is captured in memory only, with a padded low-resolution buffer;
 * API 33+ AGSL samples and refracts those actual backdrop pixels on the GPU.
 * Older/software-rendered devices get a readable opaque-translucent capsule.
 * Do not bind an ancestor containing this lens; bind only the content behind it.
 */
final class GlassBackdrop extends View {
    private final View source;
    private final float corner,density;
    private final boolean brand,night;
    private final int base;
    private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Paint edge=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape=new RectF();
    private final int[] xy=new int[2],src=new int[2];
    private final float sampleScale=.48f;
    private final float padding;
    private Bitmap snapshot;
    private boolean capturing,shaderFailed,ready,logged;
    private int lastX=Integer.MIN_VALUE,lastY,lastSourceX,lastSourceY,lastScrollX,lastScrollY,lastW,lastH;
    private long lastCapture;
    private final ViewTreeObserver.OnPreDrawListener listener=()->{capture();return true;};
    private Api33 renderer;

    GlassBackdrop(Context context,View source,float radiusPx,boolean brand,boolean night,int baseColor){
        super(context);this.source=source;this.corner=radiusPx;this.brand=brand;this.night=night;this.base=baseColor;
        density=getResources().getDisplayMetrics().density;padding=28*density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);setClickable(false);setFocusable(false);
        setWillNotDraw(false);
        edge.setStrokeWidth(Math.max(1f,.62f*density));edge.setStyle(Paint.Style.STROKE);
        if(Build.VERSION.SDK_INT>=33)initShader();
    }

    private boolean validSource(){
        if(source==null||source==this)return false;
        for(android.view.ViewParent p=getParent();p instanceof View;p=((View)p).getParent())if(p==source)return false;
        return source.isAttachedToWindow()&&source.getVisibility()==VISIBLE;
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();if(Build.VERSION.SDK_INT>=33&&renderer==null&&!shaderFailed)initShader();getViewTreeObserver().addOnPreDrawListener(listener);
    }
    @Override protected void onDetachedFromWindow(){
        ViewTreeObserver observer=getViewTreeObserver();if(observer.isAlive())observer.removeOnPreDrawListener(listener);
        // Do not recycle a bitmap that HWUI may still have queued. Drop all view-held references.
        snapshot=null;ready=false;renderer=null;fill.setShader(null);
        super.onDetachedFromWindow();
    }
    private void capture(){
        if(Build.VERSION.SDK_INT<33||shaderFailed||renderer==null||capturing||!validSource()||!isShown())return;
        int w=getWidth(),h=getHeight();if(w<=0||h<=0||w>2400||h>900)return;
        getLocationInWindow(xy);source.getLocationInWindow(src);
        int sx=source.getScrollX(),sy=source.getScrollY();
        long now=SystemClock.uptimeMillis();
        boolean changed=xy[0]!=lastX||xy[1]!=lastY||src[0]!=lastSourceX||src[1]!=lastSourceY||
                sx!=lastScrollX||sy!=lastScrollY||w!=lastW||h!=lastH;
        // Scroll/slide updates at ~30 fps. Idle content can still refresh on real invalidations;
        // invalidate only after a capture so no continuous busy-loop is installed.
        if(ready&&now-lastCapture<33)return;
        if(ready&&!changed&&now-lastCapture<650)return;
        capturing=true;
        try{
            int bw=Math.max(1,Math.round((w+2*padding)*sampleScale)),bh=Math.max(1,Math.round((h+2*padding)*sampleScale));
            if(snapshot==null||snapshot.getWidth()!=bw||snapshot.getHeight()!=bh){
                snapshot=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888);
            }
            snapshot.eraseColor(base);
            Canvas c=new Canvas(snapshot);c.scale(sampleScale,sampleScale);
            c.translate(src[0]-xy[0]+padding,src[1]-xy[1]+padding);
            c.clipRect(0,0,source.getWidth(),source.getHeight());
            c.translate(-sx,-sy);
            source.draw(c);
            updateShader(w,h,snapshot);
            lastX=xy[0];lastY=xy[1];lastSourceX=src[0];lastSourceY=src[1];lastScrollX=sx;lastScrollY=sy;
            lastW=w;lastH=h;lastCapture=now;ready=true;invalidate();
        }catch(RuntimeException e){ready=false;lastCapture=now;shaderFailed=true;fill.setShader(null);invalidate();}
        finally{capturing=false;}
    }
    private void initShader(){
        if(Build.VERSION.SDK_INT<33)return;
        try{renderer=new Api33();}
        catch(RuntimeException e){shaderFailed=true;renderer=null;android.util.Log.w("UniOneGlass","shader unavailable");}
    }
    private void updateShader(int w,int h,Bitmap bitmap){
        if(Build.VERSION.SDK_INT>=33&&renderer!=null)renderer.update(w,h,bitmap,density,sampleScale,padding,corner,brand,night);
    }
    // Isolate platform APIs unavailable on Android 12 and older.
    private static final class Api33 {
        final RuntimeShader shader=new RuntimeShader(AGSL);
        void update(int w,int h,Bitmap bitmap,float density,float scale,float padding,float radius,boolean brand,boolean night){
            BitmapShader backdrop=new BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
            backdrop.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            shader.setInputShader("background",backdrop);
            shader.setFloatUniform("viewport",w,h);
            shader.setFloatUniform("density",density);
            shader.setFloatUniform("sampleScale",scale);
            shader.setFloatUniform("pad",padding);
            shader.setFloatUniform("corner",Math.min(radius,Math.min(w,h)*.5f));
            shader.setFloatUniform("brand",brand?1f:0f);
            shader.setFloatUniform("nightMode",night?1f:0f);
        }
        Shader paintShader(){return shader;}
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);int w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
        float r=Math.min(corner,Math.min(w,h)*.5f);
        shape.set(0,0,w,h);
        if(Build.VERSION.SDK_INT>=33&&ready&&renderer!=null&&canvas.isHardwareAccelerated()){
            fill.setShader(renderer.paintShader());fill.setColor(Color.WHITE);if(!logged){logged=true;android.util.Log.i("UniOneGlass","real backdrop GPU active");}
        }else{
            fill.setShader(null);
            fill.setColor(brand?(night?0xf7553041:0xfaf5dce3):(night?0xf51d2934:0xf5ffffff));
        }
        canvas.drawRoundRect(shape,r,r,fill);
        // A precise, restrained edge rather than a large opaque gradient.
        edge.setColor(night?(brand?0x557cb6c3:0x557d93a7):(brand?0x99ffffff:0xcaffffff));
        float inset=edge.getStrokeWidth()*.5f;
        shape.inset(inset,inset);
        canvas.drawRoundRect(shape,Math.max(0,r-inset),Math.max(0,r-inset),edge);
    }

    // Original AGSL; no third-party shader source is bundled.
    // Rounded-box surface normal drives a narrow refraction band and directional highlights.
    // Weighted backdrop taps provide actual blur instead of painting a faux gradient.
    private static final String AGSL="""
        uniform shader background;
        uniform float2 viewport;
        uniform float density;
        uniform float sampleScale;
        uniform float pad;
        uniform float corner;
        uniform float brand;
        uniform float nightMode;

        half4 fetchPixel(float2 p) {
            return background.eval((p+float2(pad))*sampleScale);
        }
        half4 softFocus(float2 p,float k) {
            float2 X=float2(k,0.0);
            float2 Y=float2(0.0,k);
            half4 value=fetchPixel(p)*0.20;
            value+=(fetchPixel(p+X)+fetchPixel(p-X)+fetchPixel(p+Y)+fetchPixel(p-Y))*0.12;
            float2 D=float2(k*0.63,k*0.63);
            float2 E=float2(k*0.63,-k*0.63);
            value+=(fetchPixel(p+D)+fetchPixel(p-D)+fetchPixel(p+E)+fetchPixel(p-E))*0.06;
            value+=(fetchPixel(p+X*1.8)+fetchPixel(p-X*1.8)+fetchPixel(p+Y*1.8)+fetchPixel(p-Y*1.8))*0.02;
            return value;
        }
        half4 main(float2 p) {
            float2 center=p-viewport*0.5;
            float2 q=abs(center)-(viewport*0.5-float2(corner));
            float2 positive=max(q,float2(0.0));
            float d=length(positive)+min(max(q.x,q.y),0.0)-corner;
            float2 signs=sign(center);
            float2 n;
            if(length(positive)>0.001) {
                n=normalize(positive)*signs;
            } else if(q.x>q.y) {
                n=float2(signs.x,0.0);
            } else {
                n=float2(0.0,signs.y);
            }
            float thickness=mix(14.0,12.0,brand)*density;
            float rim=1.0-smoothstep(0.0,thickness,max(-d,0.0));
            float bend=mix(10.0,8.0,brand)*density*rim*rim;
            float2 lens=p-n*bend;
            half4 blurred=softFocus(lens,mix(7.0,5.0,brand)*density);
            float split=0.7*density*rim;
            // Subtle chromatic separation at the refractive rim, not rainbow decoration.
            half4 edgeA=fetchPixel(lens+n*split);
            half4 edgeB=fetchPixel(lens-n*split);
            half3 chroma=half3(edgeA.r,blurred.g,edgeB.b);
            half3 glass=mix(blurred.rgb,chroma,half(0.16*rim));
            half3 neutral=mix(half3(0.97,0.985,1.0),half3(0.09,0.13,0.18),half(nightMode));
            half3 rose=mix(half3(0.985,0.77,0.82),half3(0.34,0.13,0.22),half(nightMode));
            half3 tint=mix(neutral,rose,half(brand));
            glass=mix(glass,tint,half(mix(0.41,0.49,brand)));
            float light=dot(n,normalize(float2(-0.45,-0.88)));
            float spec=rim*rim*max(light,0.0);
            float shade=rim*rim*max(-light,0.0);
            glass=mix(glass,half3(1.0),half(spec*mix(0.45,0.22,nightMode)));
            glass=mix(glass,half3(0.07,0.10,0.16),half(shade*mix(0.10,0.15,nightMode)));
            return half4(clamp(glass,0.0,1.0),1.0);
        }
        """;
}
