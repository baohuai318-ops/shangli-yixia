package org.unione.app;

import android.app.Activity;
import android.content.Intent;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

/** No background scanning or write operations. Uses only the user's current campus web session. */
public final class AttendanceActivity extends Activity {

    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.of("Asia/Shanghai"));
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private LinearLayout cards;
    private TextView status;
    private Button refresh;
    private CookieManager cookies;
    private String userAgent;
    private AttendanceApi.Snapshot snapshot;
    private AttendanceApi.Event lastOpened;
    private long lastUser;
    private String session;
    private boolean busy;
    private int generation;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private AttendanceWatch watch;
    private Switch watchToggle;
    private TextView watchLabel;
    private boolean visible;
    private final Runnable tick=()->{
        if(watch==null||!visible)return;
        if(!watch.canCheck(SystemClock.elapsedRealtime())){stopWatch();return;}
        refreshNow(true);
    };


    private int dp(int size){return Math.round(size*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);
        t.setText(s);Chrome.type(t,size);t.setTextColor(getColor(color));t.setLineSpacing(dp(2),1f);
        if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return t;
    }
    private GradientDrawable rounded(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(getColor(color));d.setCornerRadius(dp(radius));return d;
    }
    private Button button(String title,boolean primary,Runnable action){
        Button b=new Button(this);b.setText(title);Chrome.type(b,14);b.setAllCaps(false);
        b.setTextColor(getColor(primary?R.color.on_primary:R.color.accent));
        b.setBackground(rounded(primary?R.color.accent:R.color.tint,20));
        b.setStateListAnimator(null);b.setMinimumHeight(dp(44));b.setPadding(dp(12),dp(8),dp(12),dp(8));
        b.setOnClickListener(v->action.run());return b;
    }
    private void gap(LinearLayout target,int height){View v=new View(this);target.addView(v,new LinearLayout.LayoutParams(-1,dp(height)));}
    private void addButton(LinearLayout target,Button b){target.addView(b,new LinearLayout.LayoutParams(-1,dp(46)));}

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        // This Activity must run in :school, sharing exactly the campus profile.
        WebProfiles.prepare(true);
        cookies=CookieManager.getInstance();
        try{userAgent=android.webkit.WebSettings.getDefaultUserAgent(this);}catch(RuntimeException unavailable){userAgent=null;}
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.paper));
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(18),dp(10),dp(18),dp(8));
        Button back=button("返回",false,this::finish);
        bar.addView(back,new LinearLayout.LayoutParams(dp(68),dp(44)));
        TextView title=text("课堂签到",24,R.color.ink,true);
        title.setGravity(Gravity.CENTER);title.setAccessibilityHeading(true);
        bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        refresh=button("刷新",false,this::refreshNow);
        bar.addView(refresh,new LinearLayout.LayoutParams(dp(68),dp(44)));
        root.addView(bar,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(12),dp(20),dp(24));
        status=text("正在读取本人课堂签到活动…",15,R.color.muted,false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);body.addView(status);
        gap(body,12);
        LinearLayout watchBox=new LinearLayout(this);watchBox.setOrientation(LinearLayout.VERTICAL);
        watchBox.setPadding(dp(16),dp(12),dp(16),dp(12));watchBox.setBackground(rounded(R.color.surface,24));
        watchToggle=new Switch(this);watchToggle.setText("课堂提醒");Chrome.type(watchToggle,16);
        watchToggle.setTextColor(getColor(R.color.ink));watchToggle.setSaveEnabled(false);
        watchBox.addView(watchToggle);
        watchLabel=text("开启后，本页每30秒检查一次，5分钟后或离开本页时停止。",12,R.color.muted,false);
        watchBox.addView(watchLabel);body.addView(watchBox);
        watchToggle.setOnCheckedChangeListener((v,on)->{
            if(on){
                watch=new AttendanceWatch(SystemClock.elapsedRealtime(),AcademicTerm.now().key(),snapshot);
                watchLabel.setText(Reminders.systemAllowed(this)?"课堂提醒已开启。":"系统通知未开启，仅在本页显示新活动。");
                if(!busy)refreshNow(true);
            }else stopWatch();
        });
        gap(body,12);
        cards=new LinearLayout(this);cards.setOrientation(LinearLayout.VERTICAL);body.addView(cards);
        gap(body,12);

        gap(body,8);
        body.addView(text("当前仅支持查询和核对本人签到状态。扫码、数字口令及定位签到请本人通过官方 App 完成。",12,R.color.muted,false));
        scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Chrome.install(this,root);
    }

    @Override protected void onResume(){
        super.onResume();
        visible=true;
        if(!busy){
            if(lastOpened!=null&&lastUser>0)verify(lastOpened,lastUser,true);
            else refreshNow();
        }
    }
    @Override protected void onPause(){visible=false;stopWatch();super.onPause();}
    @Override protected void onDestroy(){generation++;stopWatch();io.shutdownNow();super.onDestroy();}
    private void stopWatch(){
        watch=null;handler.removeCallbacks(tick);
        if(watchToggle!=null&&watchToggle.isChecked())watchToggle.setChecked(false);
        if(watchLabel!=null)watchLabel.setText("开启后，本页每30秒检查一次，5分钟后或离开本页时停止。");
    }
    private void scheduleNext(){
        handler.removeCallbacks(tick);
        if(watch==null||!visible)return;
        long remaining=watch.until-SystemClock.elapsedRealtime();
        if(remaining<=0||!watch.canCheck(SystemClock.elapsedRealtime())){stopWatch();return;}
        handler.postDelayed(tick,Math.min(AttendanceWatch.PERIOD_MS,remaining));
    }
    private void notifyNew(int count){
        if(count<=0||!visible)return;
        watchLabel.setText("发现新课堂签到活动，请本人查看。");
        if(!Reminders.systemAllowed(this))return;
        NotificationManager manager=getSystemService(NotificationManager.class);
        if(manager==null)return;
        try{
            String channel="campus-attendance";
            manager.createNotificationChannel(new NotificationChannel(channel,"课堂签到提醒",NotificationManager.IMPORTANCE_HIGH));
            PendingIntent jump=PendingIntent.getActivity(this,6711,new Intent(this,AttendanceActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification notification=new Notification.Builder(this,channel).setSmallIcon(getApplicationInfo().icon)
                    .setContentTitle("课堂签到提醒").setContentText("发现新的课堂签到活动，请本人查看。")
                    .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(jump).setAutoCancel(true).build();
            manager.notify("attendance",6711,notification);
        }catch(RuntimeException ignored){}
    }

    private boolean alive(int token){return !isFinishing()&&!isDestroyed()&&generation==token;}
    private String currentCookie(){try{return cookies.getCookie(AttendanceApi.ME);}catch(RuntimeException unavailable){return null;}}
    private boolean unchanged(String captured){return captured!=null&&captured.equals(currentCookie());}
    private AttendanceApi.Reader authenticated(String captured){
        return url->{
            if(!AttendanceApi.allowed(url))throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.SESSION,AttendanceApi.Category.DENIED,0);
            if(!unchanged(captured))throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.SESSION,AttendanceApi.Category.CHANGED,0);
            String endpointCookie=cookies.getCookie(url);
            String result=AttendanceApi.get(url,endpointCookie,userAgent);
            if(!unchanged(captured))throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.SESSION,AttendanceApi.Category.CHANGED,0);
            return result;
        };
    }
    private void startBusy(String message){busy=true;refresh.setEnabled(false);status.setText(message);}
    private void stopBusy(){busy=false;refresh.setEnabled(true);}
    private void failed(int token,Exception error){
        runOnUiThread(()->{
            if(!alive(token))return;
            stopBusy();stopWatch();snapshot=null;session=null;lastOpened=null;lastUser=0;cards.removeAllViews();
            if(error instanceof AttendanceApi.ReadFailure problem){
                // Sanitized category/stage/status only: never log a Throwable, raw URL, cookie, UID or response.
                android.util.Log.i("AttendanceRead",problem.diagnostic());
                status.setText("学校签到状态暂不可获取 · "+problem.description()
                        +(problem.category==AttendanceApi.Category.LOGIN?"。请先同步一网畅学账号。":"。请在官方 App 完成签到。"));
            }else{
                android.util.Log.i("AttendanceRead","stage=SESSION category=UNCLASSIFIED");
                status.setText("学校签到状态暂不可获取，请稍后刷新。");
            }
        });
    }
    private void refreshNow(){refreshNow(false);}
    private void refreshNow(boolean quiet){
        if(busy){scheduleNext();return;}
        String captured=currentCookie();
        int token=++generation;
        if(!quiet){cards.removeAllViews();snapshot=null;session=null;}
        startBusy(quiet?"正在更新活动 · 暂显示上次结果":"正在读取本人课堂签到活动…");
        if(captured==null||captured.isBlank()){failed(token,new AttendanceApi.LoginRequired());return;}
        io.execute(()->{
            try{
                AttendanceApi.Snapshot result=AttendanceApi.refresh(authenticated(captured));
                runOnUiThread(()->{
                    if(!alive(token))return;
                    if(!unchanged(captured)){failed(token,new AttendanceApi.LoginRequired());return;}
                    snapshot=result;session=captured;stopBusy();
                    status.setText("更新时间 "+TIME.format(Instant.now()));render(result);
                    if(watch!=null&&visible){
                        AttendanceWatch.Result change=watch.accept(SystemClock.elapsedRealtime(),AcademicTerm.now().key(),result);
                        if(change.newActivities()>0)notifyNew(change.newActivities());
                        if(change.stop())stopWatch();else scheduleNext();
                    }
                });
            }catch(Exception e){failed(token,e);}
        });
    }
    private String stateText(AttendanceApi.State state){
        return switch(state){case CONFIRMED -> "官方已确认出勤";case NOT_CONFIRMED -> "官方记录尚未确认出勤";default -> "本人状态待核对";};
    }
    private void render(AttendanceApi.Snapshot result){
        cards.removeAllViews();
        if(result.events().isEmpty()){
            LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(20),dp(24),dp(20),dp(24));
            card.setBackground(rounded(R.color.surface,24));
            card.addView(text("当前没有签到活动",20,R.color.ink,true));
            gap(card,6);card.addView(text("以学校本次返回为准。",14,R.color.muted,false));cards.addView(card);return;
        }
        for(AttendanceApi.Event event:result.events()){
            LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(16),dp(16),dp(16),dp(16));row.setBackground(rounded(R.color.surface,24));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);cards.addView(row,lp);
            row.addView(text(event.title(),18,R.color.ink,true));gap(row,6);
            row.addView(text(event.type().title+(event.expired()?" · 已结束":""),14,R.color.muted,false));gap(row,6);
            row.addView(text(stateText(event.state()),16,event.state()==AttendanceApi.State.CONFIRMED?R.color.secondary:R.color.ink,true));
            gap(row,12);
            if(!event.expired()&&event.state()!=AttendanceApi.State.CONFIRMED){
                row.addView(text("应用内提交尚未验证",14,R.color.muted,false));gap(row,8);
            }
            if(event.courseId()>0&&result.userId()>0)addButton(row,button("核对本人记录",false,()->verify(event,result.userId(),false)));
        }
    }
    private void verify(AttendanceApi.Event event,long user,boolean returning){
        if(busy)return;
        lastOpened=null;lastUser=0;String captured=currentCookie();
        int token=++generation;
        if(captured==null||captured.isBlank()){failed(token,new AttendanceApi.LoginRequired());return;}
        startBusy("正在核对学校本人签到记录…");
        io.execute(()->{
            try{
                AttendanceApi.State result=AttendanceApi.verify(authenticated(captured),user,event);
                runOnUiThread(()->{
                    if(!alive(token))return;
                    if(!unchanged(captured)){failed(token,new AttendanceApi.LoginRequired());return;}
                    stopBusy();
                    String note=result==AttendanceApi.State.UNKNOWN
                            ?"尚不能核实签到结果，未将其标记为已签到。"
                            :stateText(result);
                    UiDialog.show(this,event.title(),note,null,null,"刷新活动",this::refreshNow,null,()->{
                        if(!isFinishing()&&!busy&&returning)refreshNow();
                    });
                    if(result!=AttendanceApi.State.UNKNOWN&&snapshot!=null&&snapshot.userId()==user){
                        List<AttendanceApi.Event> updated=new ArrayList<>();
                        for(AttendanceApi.Event old:snapshot.events())updated.add(old.id()==event.id()
                                ?new AttendanceApi.Event(old.id(),old.courseId(),old.title(),old.type(),old.expired(),result):old);
                        snapshot=new AttendanceApi.Snapshot(user,Collections.unmodifiableList(updated));
                        render(snapshot);
                    }
                    scheduleNext();
                    status.setText(note+" · "+TIME.format(Instant.now()));
                });
            }catch(Exception e){failed(token,e);}
        });
    }
}
