package org.unione.app;
import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.function.*;
final class Repository {
    static final ExecutorService IO=Executors.newSingleThreadExecutor();
    static void read(MainActivity a, Consumer<LocalData> update, Runnable ready){
        Context c=a.getApplicationContext();
        IO.execute(()->{
            LocalData data=new LocalData(c);
            AtomicFile f=new AtomicFile(new File(c.getFilesDir(),RegistrarActivity.CACHE));
            JSONObject records=new JSONObject();
            try{if(f.getBaseFile().exists())records=new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8));}
            catch(Exception e){records=null;}
            CampusOwnerGate.consumeMigration(c,data,records);
            if(CampusOwnerGate.blocked(c)){CampusOwnerGate.suspend(c);records=new JSONObject();}
            else {update.accept(data);records=GradeWatchJob.mergeInto(c,records);}
            if(records!=null){long watch=c.getSharedPreferences("platforms",0).getLong(GradeWatchJob.LAST_SUCCESS,0);if(watch>records.optLong("updated-grades",0))try{records.put("updated-grades",watch);}catch(Exception ignored){}}
            JSONObject result=records;
            a.runOnUiThread(()->{
                if(a.isFinishing()||a.isDestroyed())return;
                a.applyCache(data,result);
                ready.run();
            });
        });
    }
}