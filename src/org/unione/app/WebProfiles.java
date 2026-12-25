package org.unione.app;
import android.webkit.WebView;
final class WebProfiles {
    private static boolean ready;
    static synchronized void prepare(boolean school){
        if(ready)return;
        if(school)CampusSignIn.prepareProfile();else WebView.setDataDirectorySuffix("chaoxing");
        ready=true;
    }
}