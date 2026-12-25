package org.unione.app;

import android.app.Presentation;
import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Display;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.FrameLayout;

/**
 * Optional private, app-owned rendering host for a provider WebView. The virtual
 * display shows only this application's own Presentation; it does not capture,
 * mirror or attach anything to the user's physical display. Frames are discarded.
 * Call WebProfiles.prepare(...) before creating this host.
 */
final class OffscreenWebViewHost implements AutoCloseable {
    private static final int WIDTH=600, HEIGHT=1000, DENSITY_DPI=160, MAX_IMAGES=2;
    private final Handler main=new Handler(Looper.getMainLooper());
    private HandlerThread drainThread;
    private ImageReader reader;
    private VirtualDisplay display;
    private Presentation presentation;
    private WebView web;
    private boolean closed;

    /** Failure is explicit. A caller may elect its usual detached WebView fallback. */
    static final class OpenResult {
        final OffscreenWebViewHost host;
        final String failure;
        OpenResult(OffscreenWebViewHost host,String failure){this.host=host;this.failure=failure;}
        boolean available(){return host!=null&&host.isAvailable();}
    }

    private OffscreenWebViewHost(){}

    /** Must be invoked on the service/main thread, after selecting the WebView profile. */
    static OpenResult tryCreate(Context context){
        if(Looper.myLooper()!=Looper.getMainLooper())return new OpenResult(null,"offscreen host requires main thread");
        OffscreenWebViewHost host=new OffscreenWebViewHost();
        try{
            host.open(context);
            return new OpenResult(host,"");
        }catch(RuntimeException denied){
            // Never log provider pages, session metadata or exception messages.
            host.close();
            return new OpenResult(null,"private offscreen display unavailable ("+denied.getClass().getSimpleName()+")");
        }
    }

    private void open(Context context){
        DisplayManager manager=(DisplayManager)context.getSystemService(Context.DISPLAY_SERVICE);
        if(manager==null)throw new IllegalStateException("display manager unavailable");
        drainThread=new HandlerThread("UniOne offscreen frames");
        drainThread.start();
        reader=ImageReader.newInstance(WIDTH,HEIGHT,PixelFormat.RGBA_8888,MAX_IMAGES);
        reader.setOnImageAvailableListener(source->{
            // The surface is our own renderer output, not a screen capture. Do
            // not read any pixels or retain frames: close immediately to avoid
            // blocking the producer and to cap memory usage.
            Image latest=null;
            try{latest=source.acquireLatestImage();}
            catch(IllegalStateException closing){/* Reader may close during teardown. */}
            finally{if(latest!=null)try{latest.close();}catch(IllegalStateException closing){}}
        },new Handler(drainThread.getLooper()));

        int flags=DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY|DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION;
        display=manager.createVirtualDisplay("UniOne private work refresh",WIDTH,HEIGHT,DENSITY_DPI,reader.getSurface(),flags);
        if(display==null||display.getDisplay()==null||!display.getDisplay().isValid())throw new IllegalStateException("private display unavailable");
        int actualFlags=display.getDisplay().getFlags();
        if((actualFlags&Display.FLAG_PRIVATE)==0||(actualFlags&Display.FLAG_PRESENTATION)==0)
            throw new IllegalStateException("unexpected virtual display flags");

        presentation=new Presentation(context,display.getDisplay());
        presentation.requestWindowFeature(Window.FEATURE_NO_TITLE);
        // Use the Presentation's display-specific context, never the physical
        // activity window. WebView receives a real, full-sized attached View.
        FrameLayout root=new FrameLayout(presentation.getContext());
        web=new WebView(presentation.getContext());
        root.addView(web,new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT));
        presentation.setContentView(root);
        presentation.setOnDismissListener(dialog->{if(!closed)close();});
        presentation.show();
        Window window=presentation.getWindow();
        if(window!=null){
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);
        }
        // ViewRoot may dispatch attachment during the next main-loop traversal.
        // Do not mistake that normal delay for a failed Presentation.show().
        if(!isAvailable())throw new IllegalStateException("offscreen window unavailable");
    }

    WebView webView(){if(closed||web==null)throw new IllegalStateException("closed offscreen host");return web;}
    boolean isAvailable(){return !closed&&display!=null&&display.getDisplay()!=null&&display.getDisplay().isValid()&&presentation!=null&&presentation.isShowing()&&web!=null;}
    boolean isAttached(){return isAvailable()&&web.isAttachedToWindow();}

    /** Idempotent. The caller must not destroy webView() separately. */
    @Override public void close(){
        if(Looper.myLooper()!=Looper.getMainLooper()){main.post(this::close);return;}
        if(closed)return;closed=true;
        if(web!=null){
            WebView w=web;web=null;
            try{w.stopLoading();if(w.getParent() instanceof ViewGroup group)group.removeView(w);w.destroy();}
            catch(RuntimeException ignored){}
        }
        if(presentation!=null){Presentation p=presentation;presentation=null;try{p.setOnDismissListener(null);p.dismiss();}catch(RuntimeException ignored){}}
        if(display!=null){VirtualDisplay d=display;display=null;try{d.release();}catch(RuntimeException ignored){}}
        if(reader!=null){ImageReader r=reader;reader=null;try{r.setOnImageAvailableListener(null,null);r.close();}catch(RuntimeException ignored){}}
        if(drainThread!=null){HandlerThread t=drainThread;drainThread=null;t.quitSafely();}
    }
}
