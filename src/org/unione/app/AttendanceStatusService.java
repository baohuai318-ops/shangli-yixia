package org.unione.app;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import java.util.concurrent.*;
import java.util.*;

/** Foreground home only: the same authenticated student read-only query, no attendance writes. */
public final class AttendanceStatusService extends Service {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private Future<?> running;
    private int generation;
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        ResultReceiver receiver=intent==null?null:intent.getParcelableExtra("receiver");if(receiver==null){stopSelfResult(startId);return START_NOT_STICKY;}
        if(running!=null)running.cancel(true);int token=++generation;
        try{
            WebProfiles.prepare(true);CookieManager jar=CookieManager.getInstance();String baseline=jar.getCookie(AttendanceApi.ME),ua=WebSettings.getDefaultUserAgent(this);
            if(baseline==null||baseline.isBlank()){receiver.send(0,new Bundle());stopSelfResult(startId);return START_NOT_STICKY;}
            running=io.submit(()->{
                try{
                    AttendanceApi.Snapshot snapshot=AttendanceApi.refresh(url->{if(!AttendanceApi.allowed(url)||!baseline.equals(jar.getCookie(AttendanceApi.ME))||Thread.currentThread().isInterrupted())throw new java.io.IOException("session changed");return AttendanceApi.get(url,jar.getCookie(url),ua);});
                    Bundle b=new Bundle();List<Long> pending=new ArrayList<>();for(AttendanceApi.Event event:snapshot.events())if(!event.expired()&&event.state()!=AttendanceApi.State.CONFIRMED){pending.add(event.id());if(pending.size()==1)b.putString("title",event.title());}
                    long[] ids=new long[pending.size()];for(int i=0;i<pending.size();i++)ids[i]=pending.get(i);b.putLongArray("ids",ids);b.putLong("time",System.currentTimeMillis());
                    main.post(()->{if(token!=generation)return;generation++;try{receiver.send(baseline.equals(jar.getCookie(AttendanceApi.ME))?1:0,b);}catch(RuntimeException e){receiver.send(0,new Bundle());}stopSelfResult(startId);});
                }catch(Exception failure){if(failure instanceof AttendanceApi.ReadFailure rf)android.util.Log.i("AttendanceRead",rf.diagnostic());main.post(()->{if(token!=generation)return;generation++;receiver.send(0,new Bundle());stopSelfResult(startId);});}
            });
            main.postDelayed(()->{if(token!=generation)return;++generation;if(running!=null)running.cancel(true);receiver.send(0,new Bundle());stopSelfResult(startId);},12000);
        }catch(RuntimeException e){receiver.send(0,new Bundle());stopSelfResult(startId);}
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){generation++;main.removeCallbacksAndMessages(null);if(running!=null)running.cancel(true);io.shutdownNow();super.onDestroy();}
}