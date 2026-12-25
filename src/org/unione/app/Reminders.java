package org.unione.app;

import android.app.*;
import android.content.*;
import android.os.Build;
import java.time.*;
import java.util.*;

public final class Reminders extends BroadcastReceiver {
    static final String CHANNEL="campus-time";
    static final String CONFIG="reminder-minutes";
    /** A real scheduled event time, not the notification firing time. */
    record Event(ReminderSettings.Kind kind,long due,String text){}
    private record AlarmKey(long at,ReminderSettings.Kind kind){}
    static boolean systemAllowed(Context c){
        NotificationManager m=c.getSystemService(NotificationManager.class);
        return m!=null&&m.areNotificationsEnabled();
    }
    private static String channel(ReminderSettings.Kind kind){return "campus-reminder-"+kind.key;}
    private static boolean allowed(Context c,ReminderSettings.Kind kind){
        NotificationManager m=c.getSystemService(NotificationManager.class);if(m==null||!m.areNotificationsEnabled())return false;
        NotificationChannel ch=m.getNotificationChannel(channel(kind));return ch==null||ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static boolean allowed(Context c){
        NotificationManager m=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=m.getNotificationChannel(CHANNEL);
        return m.areNotificationsEnabled()&&(ch==null||ch.getImportance()!=0);
    }
    static PendingIntent alarm(Context c,int n,String title,String text,long until){
        Intent i=new Intent(c,Reminders.class).putExtra("title",title).putExtra("text",text).putExtra("until",until);
        return PendingIntent.getBroadcast(c,n,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    static void schedule(Context c,SharedPreferences prefs,SortedMap<Long,String> events){
        AlarmManager a=c.getSystemService(AlarmManager.class);
        int old=prefs.getInt("alarmCount",0);
        for(int i=0;i<old;i++)a.cancel(alarm(c,i,"","",0));
        int count=0;
        if(allowed(c))for(Map.Entry<Long,String> entry:events.entrySet()){
            long at=entry.getKey();
            if(at<=System.currentTimeMillis())continue;
            int lead=prefs.getInt(CONFIG,0);
            if(lead<=0)break;
            a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,alarm(c,count++,"上理一下 · 日程提醒",entry.getValue(),at+lead*60000L));
            if(count==80)break;
        }
        prefs.edit().putInt("alarmCount",count).apply();
    }
    private static PendingIntent typedAlarm(Context c,int request,ReminderSettings.Kind kind,String text,long due,int lead){
        Intent i=new Intent(c,Reminders.class).putExtra("kind",kind.name()).putExtra("text",text).putExtra("until",due).putExtra("lead",lead);
        return PendingIntent.getBroadcast(c,request,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    /** Replaces prior alarms, groups simultanous events of the same category, never conflates categories. */
    static void scheduleTyped(Context c,SharedPreferences prefs,Collection<Event> events){
        AlarmManager alarm=c.getSystemService(AlarmManager.class);if(alarm==null)return;
        int old=Math.max(0,Math.min(prefs.getInt("alarmCount",0),200));
        for(int i=0;i<old;i++)alarm.cancel(alarm(c,i,"","",0));
        TreeMap<AlarmKey,String> groups=new TreeMap<>(Comparator.comparingLong(AlarmKey::at).thenComparing(AlarmKey::kind));
        long now=System.currentTimeMillis();int count=0;
        if(systemAllowed(c))for(Event item:events){
            if(item==null||item.kind()==null||item.due()<=now||item.text()==null||item.text().isBlank())continue;
            int lead=ReminderSettings.lead(prefs,item.kind());if(lead<=0||!allowed(c,item.kind()))continue;
            long at=item.due()-lead*60000L;
            // If the app reschedules inside the lead window, avoid a late duplicate alarm;
            // only arm future firing times and keep current upcoming status in the app.
            if(at<=now)continue;
            String message=item.text().length()>600?item.text().substring(0,600)+"…":item.text();
            groups.merge(new AlarmKey(at,item.kind()),message,(a,b)->a.length()<1200?a+"\n"+b:a);
        }
        for(Map.Entry<AlarmKey,String> entry:groups.entrySet()){
            AlarmKey key=entry.getKey();int lead=ReminderSettings.lead(prefs,key.kind());if(lead<=0)continue;
            try{alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,key.at(),typedAlarm(c,count,key.kind(),entry.getValue(),key.at()+lead*60000L,lead));count++;}
            catch(RuntimeException ignored){}
            if(count>=80)break;
        }
        prefs.edit().putInt("alarmCount",count).apply();
    }
    private static void sendTyped(Context c,ReminderSettings.Kind kind,String text){
        NotificationManager m=c.getSystemService(NotificationManager.class);
        if(m==null)return;
        m.createNotificationChannel(new NotificationChannel(channel(kind),kind.label,NotificationManager.IMPORTANCE_DEFAULT));
        if(!allowed(c,kind)||text==null||text.isBlank())return;
        PendingIntent open=PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(c,channel(kind)).setSmallIcon(c.getApplicationInfo().icon)
                .setContentTitle(kind.label).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build();
        m.notify("reminder-"+kind.key,text.hashCode(),n);
    }
    static void send(Context c,String title,String text){
        NotificationManager m=c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL,"上课和作业提醒",NotificationManager.IMPORTANCE_DEFAULT));
        if(!allowed(c))return;
        PendingIntent open=PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(c.getApplicationInfo().icon)
            .setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build();
        m.notify(text.hashCode(),n);
    }
    @Override public void onReceive(Context c,Intent intent){if(CampusOwnerGate.blocked(c))return;
        long until=intent.getLongExtra("until",0);if(until<=System.currentTimeMillis())return;
        SharedPreferences p=c.getSharedPreferences("platforms",0);
        String raw=intent.getStringExtra("kind");
        if(raw!=null){
            try{
                ReminderSettings.Kind kind=ReminderSettings.Kind.valueOf(raw);
                int lead=ReminderSettings.lead(p,kind);
                if(lead>0&&lead==intent.getIntExtra("lead",-1))sendTyped(c,kind,intent.getStringExtra("text"));
            }catch(IllegalArgumentException ignored){}
            return;
        }
        // Legacy pending alarms are cancelled on next typed scheduling pass.
        if(p.getInt(CONFIG,0)>0)send(c,intent.getStringExtra("title"),intent.getStringExtra("text"));
    }
}
