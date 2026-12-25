package org.unione.app;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Cross-process durable quarantine. Do not rely on SharedPreferences visibility
 * in the school WebView process for account switching. */
final class CampusOwnerGate {
    private CampusOwnerGate(){}
    static AtomicFile marker(Context c){return new AtomicFile(new File(c.getNoBackupFilesDir(),"registrar-owner-transition.json"));}
    static JSONObject transition(Context c){
        AtomicFile f=marker(c);
        if(!f.getBaseFile().exists()&&!new File(f.getBaseFile().getPath()+".bak").exists())return null;
        try{return new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8));}catch(Exception failure){return new JSONObject();}
    }
    static String state(Context c){JSONObject t=transition(c);if(t==null)return "";String s=t.optString("state","pending");return ("changed".equals(s)||"migrated".equals(s)||"pending".equals(s))?s:"pending";}
    static boolean blocked(Context c){return !state(c).isEmpty();}
    static void suspend(Context c){
        TaskBackgroundJob.cancel(c,SyncState.Source.USST);TaskBackgroundJob.cancel(c,SyncState.Source.CHAOXING);GradeWatchJob.cancel(c);
        LifeNoticeJob.cancel(c);
    }
    /** Only consume legacy migration if both independent atomic files agree
     * on the newly verified, salted owner proof. Never consume a true switch. */
    static void consumeMigration(Context c,LocalData data,JSONObject registrar){
        JSONObject t=transition(c);if(t==null||!"migrated".equals(t.optString("state"))||registrar==null)return;
        String owner=t.optString("verifiedOwner");if(!owner.matches("[0-9a-f]{64}")||!owner.equals(registrar.optString("verifiedOwner")))return;
        suspend(c);data.clear(SyncState.Source.USST);GradeWatchJob.clearOnLogout(c);
        c.getSharedPreferences("campus-services",0).edit().clear().commit();
        var edit=data.settings.edit().putString("campus-owner",owner).putBoolean("campus-connected",true);
        for(String k:data.settings.getAll().keySet())if(k.startsWith("campus-card-")||k.startsWith("campus-power-")||k.startsWith("official-major-")||k.equals("campus-spending")||k.equals("campus-dorm-reading")||k.equals("display-name")||k.equals("campus-student-name")||k.equals("campus-verified-name"))edit.remove(k);
        if(edit.commit())marker(c).delete();
    }
}
