package org.unione.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Public student-life notices, no authenticated session. Runs in the default app process. */
public final class LifeNoticeJob extends JobService {
    static final int ID=62804;
    static final String CHANNEL="campus-life-public-notices";
    private static final String PREFS="public_campus_life_notice_watch";
    private static final String ENABLED="background-auto-update";
    private static final long PERIOD=3600000L;
    private static final int MAX_SEEN=2048;
    private final Handler main=new Handler(Looper.getMainLooper());
    private Thread worker;
    private JobParameters active;
    private int generation;

    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREFS,MODE_PRIVATE);}
    private static boolean optedIn(Context c){return c.getSharedPreferences("platforms",MODE_PRIVATE).getBoolean(ENABLED,false);}
    private static boolean enabled(Context c){return optedIn(c)&&prefs(c).getBoolean("active",false);}
    static boolean schedule(Context c,boolean optIn){
        if(!optIn||!optedIn(c)){cancel(c);return false;}
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);if(scheduler==null)return false;
        try{
            JobInfo old=scheduler.getPendingJob(ID);
            if(old!=null&&old.getIntervalMillis()==PERIOD&&prefs(c).getBoolean("active",false))return true;
            // Start new watch periods with a silent baseline. Failed scheduling remains inactive.
            if(old!=null)scheduler.cancel(ID);
            JobInfo job=new JobInfo.Builder(ID,new ComponentName(c,LifeNoticeJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true)
                    .setPeriodic(PERIOD).setPersisted(true).build();
            boolean success=scheduler.schedule(job)==JobScheduler.RESULT_SUCCESS;
            if(success){SharedPreferences state=prefs(c);SharedPreferences.Editor edit=state.edit().putBoolean("active",true);if(state.getString("watch","").isBlank())edit.putString("watch",UUID.randomUUID().toString());if(!edit.commit()){scheduler.cancel(ID);return false;}}
            return success;
        }catch(RuntimeException ignored){return false;}
    }
    static void cancel(Context c){
        prefs(c).edit().clear().commit();
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);if(scheduler!=null)scheduler.cancel(ID);
    }

    record Change(Set<String> seen,String watermark,List<CampusLifeInfo.Notice> fresh){}
    /** A date watermark prevents older, newly reappearing rows from being pushed.
     * A bounded title history prevents same-date reordering/reappearance duplicates. */
    static Change changes(Set<String> prior,String watermark,List<CampusLifeInfo.Notice> current,LocalDate today){
        boolean initialized=watermark!=null&&!watermark.isBlank();
        String floor=initialized?watermark:today.toString(), next=floor;
        LinkedHashSet<String> seen=new LinkedHashSet<>(prior==null?Set.of():prior);
        List<CampusLifeInfo.Notice> fresh=new ArrayList<>();
        for(CampusLifeInfo.Notice n:current){
            String date=n.date(),title=CampusLifeInfo.normalizeTitle(n.title());
            if(title.isBlank()||title.length()>250)continue;
            // Future-dated rows aren't trusted as today's publication or as a watermark.
            if(date.compareTo(today.toString())>0)continue;
            if(date.compareTo(next)>0)next=date;
            if(seen.add(title)&&initialized&&date.compareTo(floor)>=0)fresh.add(n);
        }
        // Keep the watch bounded without ever truncating a same-day title set. If it
        // exceeds the cap, suppress notification and reset to today's index silently.
        if(seen.size()>MAX_SEEN){seen.clear();fresh.clear();for(CampusLifeInfo.Notice n:current)seen.add(CampusLifeInfo.normalizeTitle(n.title()));next=today.toString();}
        return new Change(seen,next,List.copyOf(fresh));
    }

    @Override public boolean onStartJob(JobParameters params){
        if(active!=null||!enabled(this))return false;
        active=params;int gen=++generation;String watch=prefs(this).getString("watch","");
        worker=new Thread(()->{
            List<CampusLifeInfo.Notice> result=null;try{result=CampusLifeInfo.fetchNotices();}catch(Exception ignored){}
            List<CampusLifeInfo.Notice> finalResult=result;
            main.post(()->complete(gen,watch,finalResult));
        },"public-life-notice-job");
        worker.start();main.postDelayed(()->{if(active!=null&&gen==generation){Thread slow=worker;if(slow!=null)slow.interrupt();complete(gen,watch,null);}},15000);return true;
    }

    private void complete(int gen,String watch,List<CampusLifeInfo.Notice> result){
        if(active==null||gen!=generation)return;
        JobParameters params=active;active=null;worker=null;
        try{
            if(!enabled(this)||watch.isBlank()||!watch.equals(prefs(this).getString("watch",""))||result==null||result.isEmpty())return;
            CampusLifeInfo.savePublicCache(this,result,System.currentTimeMillis());
            SharedPreferences p=prefs(this);
            Change change=changes(p.getStringSet("seen",Set.of()),p.getString("watermark",""),result,LocalDate.now(ZoneId.of("Asia/Shanghai")));
            // Persist before delivery to prefer no duplicate notifications after a process kill.
            if(!p.edit().putStringSet("seen",change.seen()).putString("watermark",change.watermark()).commit()||!enabled(this))return;
            if(!change.fresh().isEmpty())notifyNew(change.fresh());
        }finally{jobFinished(params,false);}
    }

    private void notifyNew(List<CampusLifeInfo.Notice> notices){
        NotificationManager manager=getSystemService(NotificationManager.class);
        if(manager==null||!manager.areNotificationsEnabled())return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"生活通知",NotificationManager.IMPORTANCE_DEFAULT));
        NotificationChannel ch=manager.getNotificationChannel(CHANNEL);
        if(ch==null||ch.getImportance()==NotificationManager.IMPORTANCE_NONE)return;
        PendingIntent open=PendingIntent.getActivity(this,ID,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE);
        for(CampusLifeInfo.Notice n:notices){
            try{Notification notification=new Notification.Builder(this,CHANNEL).setSmallIcon(getApplicationInfo().icon)
                    .setContentTitle("生活通知").setContentText(n.title())
                    .setStyle(new Notification.BigTextStyle().bigText(n.title()))
                    .setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(open).setAutoCancel(true).build();
                manager.notify(CHANNEL,CampusLifeInfo.normalizeTitle(n.title()).hashCode(),notification);
            }catch(RuntimeException ignored){}
        }
    }

    @Override public boolean onStopJob(JobParameters p){
        ++generation;active=null;Thread t=worker;worker=null;if(t!=null)t.interrupt();return false;
    }
    @Override public void onDestroy(){++generation;active=null;Thread t=worker;worker=null;if(t!=null)t.interrupt();super.onDestroy();}
}