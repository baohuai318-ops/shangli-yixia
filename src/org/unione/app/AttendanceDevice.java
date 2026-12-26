package org.unione.app;

import android.content.Context;
import android.provider.Settings;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Only used on the :school worker. One binding across accounts, outside all account caches. */
final class AttendanceDevice {
    private AttendanceDevice() {}

    private static byte[] digest(String purpose,String value) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(
            ("org.unione.app/attendance/"+purpose+"/v1\0"+value).getBytes(StandardCharsets.UTF_8));
    }

    static synchronized boolean matches(Context context,String issued) {
        if(issued==null||issued.isBlank())return false;
        try {
            String scoped=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.ANDROID_ID);
            if(scoped==null||!scoped.matches("[0-9a-fA-F]{1,16}")||scoped.matches("0+"))return false;
            byte[] local=digest("device",scoped);
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            hash.update(local);
            byte[] expected=hash.digest(digest("binding",issued));
            AtomicFile file=new AtomicFile(new File(context.getNoBackupFilesDir(),"attendance-device-v1"));
            if(!file.getBaseFile().exists()){
                FileOutputStream out=file.startWrite();
                try {out.write(expected);file.finishWrite(out);}
                catch(Exception failure){file.failWrite(out);return false;}
            }
            return MessageDigest.isEqual(expected,file.readFully());
        }catch(Exception unavailable){return false;}
    }
}
