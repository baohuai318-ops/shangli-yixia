package org.unione.app;

import android.webkit.WebView;
import android.view.ViewGroup;

/** Remove only the failed WebView. Never use or reload a dead renderer. */
final class WebRendererRecovery {
    private WebRendererRecovery(){}
    static void dispose(WebView view) {
        if(view==null)return;
        try { if(view.getParent() instanceof ViewGroup group)group.removeView(view); }
        catch(RuntimeException ignored){}
        try { view.destroy(); } catch(RuntimeException ignored){}
    }
}
