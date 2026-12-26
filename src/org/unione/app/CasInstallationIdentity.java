package org.unione.app;

import android.content.Context;
import android.provider.Settings;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/** Real app-installation identity, bound to the Android profile, never to an account.
 * Similar persistence design to LiTang (GPL-3.0); no official-client identity is copied.
 * The server decides whether this device identifier is accepted for the current account.
 * A changed Android identity or damaged existing file fails closed (never silently rotates).
 */
final class CasInstallationIdentity {
    private CasInstallationIdentity() {}
    static boolean available(Context context){
        try{String actual=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.ANDROID_ID);
            return actual!=null&&actual.matches("[0-9a-fA-F]{1,16}")&&!actual.matches("0+");
        }catch(Exception ignored){return false;}
    }
    static synchronized String get(Context context) {
        try {
            String actual=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.ANDROID_ID);
            if(actual==null||!actual.matches("[0-9a-fA-F]{1,16}")||actual.matches("0+"))return null;
            String anchor=UpdatePolicy.hex(MessageDigest.getInstance("SHA-256").digest(
                ("org.unione.app/cas-installation/v1:"+actual).getBytes(StandardCharsets.UTF_8)));
            AtomicFile file=new AtomicFile(new File(context.getNoBackupFilesDir(),"cas-installation-v1"));
            if(file.getBaseFile().exists()||new File(file.getBaseFile().getPath()+".bak").exists()||new File(file.getBaseFile().getPath()+".new").exists()){
                String stored=new String(file.readFully(),StandardCharsets.UTF_8);
                String[] parts=stored.split("\n",-1);
                if(parts.length!=2||!MessageDigest.isEqual(parts[0].getBytes(StandardCharsets.US_ASCII),anchor.getBytes(StandardCharsets.US_ASCII))||!valid(parts[1]))return null;
                return parts[1];
            }
            String id=UUID.randomUUID().toString();
            FileOutputStream out=file.startWrite();
            try{out.write((anchor+"\n"+id).getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}
            catch(Exception failure){file.failWrite(out);return null;}
            return id;
        }catch(Exception failure){return null;}
    }
    static boolean valid(String id) {
        return id!=null&&id.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    }
}
