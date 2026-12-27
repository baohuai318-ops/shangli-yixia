package org.unione.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Switch;
import android.widget.ImageView;
import android.widget.FrameLayout;
import java.time.*;
import org.json.*;
import android.widget.EditText;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static org.unione.app.SyncState.*;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private int PAPER,INK,MUTED,ACCENT,RULE;
    private static final String[] LABELS = {"首页","课程","生活","学习","我的"};


    private int selected;
    private boolean showNotices;
    private boolean showPastDue;
    private LinearLayout body;
    private LocalData data;private long cardRefreshRequested;private boolean cardUpdating,cardFailed;private TextView cardAmountView,cardUpdatedView;
    private long spendingRequested;private boolean spendingUpdating,spendingFailed;private TextView spendingSummaryView,spendingUpdatedView;
    private long dormRequested;private boolean dormUpdating,dormFailed;private TextView dormLightingTitle,dormLightingView,dormAirView,dormStampView;private LinearLayout dormLightingGroup,dormAirGroup;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Source> refreshQueue = new ArrayDeque<>();
    private boolean workOnlyQueue;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.of("Asia/Shanghai"));
    private final Runnable periodic=this::autoQuickTick;
    private final Runnable attendanceTick=this::attendanceCheck;
    private long attendanceLast,attendanceVerified;private int attendanceCount=-1,attendanceEpoch;private boolean attendanceBusy,attendanceFailed;private String attendanceTitle="";private final Set<Long> attendanceSeen=new HashSet<>();
    private void autoQuickTick(){
        if(resumed&&data!=null&&refreshQueue.isEmpty()&&!quickRefreshing)autoQuickRefresh();handler.postDelayed(this::askAssignmentNotifications,1200);
        scheduleRefresh();
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        Object retained=getLastNonConfigurationInstance();
        if(retained instanceof Integer previous)greetingQuote=new ForegroundQuoteSession(previous);
        PAPER=getColor(R.color.paper); INK=getColor(R.color.ink); MUTED=getColor(R.color.muted); ACCENT=getColor(R.color.accent); RULE=getColor(R.color.rule);
        palette=new int[]{getColor(R.color.course_blue),getColor(R.color.course_green),getColor(R.color.course_violet),getColor(R.color.course_gold),getColor(R.color.course_aqua),getColor(R.color.course_peach),getColor(R.color.course_rose),getColor(R.color.course_lime),getColor(R.color.course_periwinkle),getColor(R.color.course_cyan)};
        selected = saved == null ? 0 : saved.getInt("page");
        showNotices = saved != null && saved.getBoolean("notices");
        showPastDue = saved != null && saved.getBoolean("pastDue");
        if(saved!=null){quickSuspended=saved.getBoolean("account-transition");sub=saved.getInt("part");day=saved.getInt("day",day);if(saved.containsKey("focus"))focus=LocalDate.ofEpochDay(saved.getLong("focus"));}
        if(saved!=null){
            AcademicTerm retainedTerm=AcademicTerm.identify(saved.getString("schedule-term",""));
            if(retainedTerm!=null)scheduleTerm=retainedTerm;
            courseWeek=saved.getInt("schedule-week",0);semesterGrid=saved.getBoolean("schedule-grid",false);
        }
        firstReveal=saved==null;
        Chrome.install(this,brandSplash());
        Repository.read(this,d->{},()->{
            show();
            if(CampusOwnerGate.blocked(this))return;
            if(saved==null)Operations.foreground(this);handler.postDelayed(()->{if(data!=null&&hasWindowFocus())maybeBackgroundPrompt();},1800);
            if(saved==null&&!data.settings.getBoolean("campus-connected",false))campusLogin(true);else {refreshCardOnOpen();refreshDorm();if(selected==2)refreshSpending();autoQuickRefresh();scheduleRefresh();handler.postDelayed(this::askAssignmentNotifications,1200);}
        });
    }
    private boolean firstReveal;private long lastForegroundReload;
    private FrameLayout brandSplash(){
        FrameLayout splash=new FrameLayout(this);splash.setBackgroundColor(PAPER);
        LinearLayout center=column();center.setGravity(Gravity.CENTER);center.setPadding(dp(30),dp(30),dp(30),dp(30));
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_launcher);center.addView(icon,new LinearLayout.LayoutParams(dp(82),dp(82)));
        TextView brand=label("上理一下",32,INK,true);brand.setGravity(Gravity.CENTER);brand.setPadding(0,dp(18),0,dp(7));center.addView(brand);
        TextView small=label("你的校园日常",14,MUTED,false);small.setGravity(Gravity.CENTER);center.addView(small);
        splash.addView(center,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));return splash;
    }

    private void campusLogin(boolean startup){campusLogin(startup,false);}
    private void campusLogin(boolean startup,boolean planDetails) {
        if("changed".equals(CampusOwnerGate.state(this))){showOwnerGate();return;}
        if(!Operations.enabled("registrar")){Operations.message(this,"教务系统维护中");return;}
        suspendQuickRefresh();CampusOwnerGate.suspend(this);stopPrivateServices();startActivityForResult(new Intent(this, RegistrarActivity.class).putExtra("rules",Operations.rules()).putExtra("startup", startup).putExtra("planDetails",planDetails), 30);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("page", selected); out.putInt("part",sub); out.putInt("day",day); if(focus!=null)out.putLong("focus",focus.toEpochDay());
        out.putBoolean("notices", showNotices);
        out.putString("schedule-term",courseTerm().key());out.putInt("schedule-week",courseWeek);out.putBoolean("schedule-grid",semesterGrid);
        out.putBoolean("pastDue", showPastDue);out.putBoolean("account-transition",quickSuspended);
        super.onSaveInstanceState(out);
    }

    @Override public void onBackPressed() {
        if(data==null){finish();return;}
        if (sub!=0) {sub=0;show();} else if (selected == 0 && showPastDue) togglePastDue();
        else if (selected == 0) super.onBackPressed();
        else select(0);
    }

    private void select(int index) {
        projecting=false;sub=0; showPastDue=false;
        selected = index;
        show();
    }

    private void stopPrivateServices(){
        stopService(new Intent(this,CardRefreshService.class));stopService(new Intent(this,CardSpendingService.class));stopService(new Intent(this,DormRefreshService.class));
        cardUpdating=false;spendingUpdating=false;dormUpdating=false;cardRefreshRequested=spendingRequested=dormRequested=0;
    }
    private void showOwnerGate(){
        if(isFinishing()||isDestroyed())return;
        stopNavMotion();navMotion.snapTo(selected);
        suspendQuickRefresh();CampusOwnerGate.suspend(this);stopPrivateServices();activeScroll=null;
        if(data!=null)Reminders.scheduleTyped(this,data.settings,List.of());
        LinearLayout box=column();box.setPadding(dp(24),dp(44),dp(24),dp(24));box.setGravity(Gravity.CENTER_VERTICAL);box.setBackgroundColor(PAPER);
        boolean changed="changed".equals(CampusOwnerGate.state(this));
        box.addView(label(changed?"检测到不同校园账号":"请确认校园身份",25,INK,true));spaceIf(box,12);
        box.addView(label(changed?"为防止不同账号的数据混合，需要先退出并清除本地数据，再使用新账号登录。":"校园身份暂未确认。私有课程和成绩已暂时隐藏，请重新完成统一认证。",16,MUTED,false));spaceIf(box,24);
        if(!changed){TextView retry=touch("重新确认校园账号",16,ACCENT,()->campusLogin(false));box.addView(retry);spaceIf(box,16);}
        TextView reset=touch("退出并清除数据",16,ACCENT,()->new AlertDialog.Builder(this).setTitle("退出并清除数据？").setMessage("将清除本机登录状态、缓存及草稿，不影响学校服务器上的数据。").setNegativeButton("取消",null).setPositiveButton("清除",(d,n)->{Telemetry.choose(this,false);android.app.ActivityManager m=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);if(m==null||!m.clearApplicationUserData())Operations.message(this,"请在系统设置中清除应用数据");}).show());box.addView(reset);
        Chrome.install(this,box);
    }
    private void show() {
        if(data==null)return;
        if(CampusOwnerGate.blocked(this)){showOwnerGate();return;}
        stopNavMotion();greetingQuoteView=null;
        android.widget.FrameLayout root=new android.widget.FrameLayout(this); root.setClipChildren(false);root.setClipToPadding(selected==4&&sub==2);
        root.setBackgroundColor(PAPER);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll,new android.widget.FrameLayout.LayoutParams(-1,-1));
        LinearLayout page = column();
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(page);
        int screen = getResources().getDisplayMetrics().widthPixels;
        body = column();
        page.addView(body, new LinearLayout.LayoutParams(Math.min(screen, dp(620)), -1));
        int gutter=selected==1?dp(4):screen<dp(360)?dp(12):dp(20); body.setPadding(gutter,dp(20),gutter,dp(105));

        switch (selected) {
            case 0 -> home();
            case 1 -> courses();
            case 2 -> life(); case 3 -> study(); case 4 -> profile();
        }
        final FrameLayout.LayoutParams dropParams=new FrameLayout.LayoutParams(0,dp(56),Gravity.CENTER_VERTICAL);
        dropParams.leftMargin=dp(5);
        FrameLayout shell=new FrameLayout(this){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                // Size the lens in the initial measure, not a second layout pass.
                float cell=View.MeasureSpec.getSize(widthSpec)/(float)LABELS.length;
                dropParams.width=Math.max(1,Math.round(cell-dp(10)));
                super.onMeasure(widthSpec,heightSpec);
            }
        };
        shell.setClipChildren(false);
        boolean night=(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        GradientDrawable outline=new GradientDrawable();outline.setColor(0x01ffffff);outline.setCornerRadius(dp(32));
        shell.setBackground(outline);shell.setElevation(dp(8));shell.setClipToOutline(true);
        if(selected==4&&sub==2){GradientDrawable clean=new GradientDrawable();clean.setColor(getColor(R.color.surface));clean.setCornerRadius(dp(32));View base=new View(this);base.setBackground(clean);shell.addView(base,new FrameLayout.LayoutParams(-1,-1));}else shell.addView(new GlassBackdrop(this,scroll,dp(32),false,night,PAPER),new android.widget.FrameLayout.LayoutParams(-1,-1));
        android.widget.FrameLayout.LayoutParams navParams=new android.widget.FrameLayout.LayoutParams(-1,dp(68),Gravity.BOTTOM);
        navParams.setMargins(dp(14),0,dp(14),dp(10));root.addView(shell,navParams);
        View droplet;if(selected==4&&sub==2){droplet=new View(this);droplet.setBackground(ripple(getColor(R.color.tint),dp(28)));}else droplet=new GlassBackdrop(this,scroll,dp(28),true,night,PAPER);droplet.setElevation(dp(2));
        shell.addView(droplet,dropParams);
        LinearLayout navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER);navigation.setElevation(dp(3));shell.addView(navigation,new android.widget.FrameLayout.LayoutParams(-1,-1));
        final int targetIndex=selected;
        final int generation=navGeneration;
        navMotion.retarget(targetIndex);
        if(!android.animation.ValueAnimator.areAnimatorsEnabled())navMotion.snapTo(targetIndex);
        shell.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)->{
            if(generation!=navGeneration||right<=left)return;
            float cell=(right-left)/(float)LABELS.length;
            drawNavMotion(droplet,cell);
            if(navAnimator!=null||navMotion.settled())return;
            if(!android.animation.ValueAnimator.areAnimatorsEnabled()){
                navMotion.snapTo(targetIndex);drawNavMotion(droplet,cell);return;
            }
            // Each frame advances the same live spring state; a rebuild cancels only its clock,
            // not its position or velocity. Retargeting starts from the last rendered frame.
            android.animation.ValueAnimator clock=android.animation.ValueAnimator.ofFloat(0f,NavMotion.MAX_SECONDS);
            navAnimator=clock;
            clock.setDuration(Math.round(NavMotion.MAX_SECONDS*1000));
            clock.setInterpolator(new android.view.animation.LinearInterpolator());
            final float[] elapsed={0};
            clock.addUpdateListener(a->{
                if(generation!=navGeneration)return;
                float now=(float)a.getAnimatedValue();
                if(!android.animation.ValueAnimator.areAnimatorsEnabled()||now>=NavMotion.MAX_SECONDS)
                    navMotion.snapTo(targetIndex);
                else navMotion.advance(Math.max(0,now-elapsed[0]));
                elapsed[0]=now;
                drawNavMotion(droplet,shell.getWidth()/(float)LABELS.length);
            });
            clock.addListener(new android.animation.AnimatorListenerAdapter(){
                @Override public void onAnimationEnd(android.animation.Animator animation){
                    if(navAnimator==clock)navAnimator=null;
                }
            });
            clock.start();
        });
        for (int index = 0; index < LABELS.length; index++) {
            final int destination = index;
            boolean active = selected == index;
            LinearLayout tab = column();
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(0, dp(6), 0, dp(6));
            tab.setMinimumHeight(dp(56));
            tab.setSelected(active);
            tab.setContentDescription(LABELS[index]);
            tab.setFocusable(true);
            tab.setBackground(ripple(Color.TRANSPARENT, dp(26)));
            tab.setOnClickListener(view -> select(destination));
            tab.addView(new Icon(index, active ? ACCENT : MUTED), new LinearLayout.LayoutParams(dp(22), dp(22)));
            TextView label = label(LABELS[index], 12, active ? ACCENT : MUTED, active);
            label.setGravity(Gravity.CENTER);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tab.addView(label, new LinearLayout.LayoutParams(-1, -2));
            navigation.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
        }
        boolean entrance=firstReveal;firstReveal=false;
        if(entrance&&android.animation.ValueAnimator.areAnimatorsEnabled()){
            int count=Math.min(body.getChildCount(),9);
            for(int i=0;i<count;i++){
                View v=body.getChildAt(i);if(v.getVisibility()!=View.VISIBLE)continue;
                v.setAlpha(0);v.setTranslationY(dp(16));
                v.animate().alpha(1).translationY(0).setStartDelay(Math.min(i*24,130)).setDuration(340)
                 .setInterpolator(new android.view.animation.PathInterpolator(.18f,.75f,.25f,1f)).start();
            }
            shell.setAlpha(0);shell.setTranslationY(dp(10));shell.animate().alpha(1).translationY(0).setDuration(330).start();
            FrameLayout overlay=brandSplash();root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
            overlay.setElevation(dp(32));overlay.animate().alpha(0f).setDuration(200).withEndAction(()->root.removeView(overlay)).start();
        }
        Chrome.install(this,root);
        activeScroll=scroll;
        lastMinute=System.currentTimeMillis()/60000;
        addPress(root);

    }

    private final NavMotion navMotion=new NavMotion(LABELS.length);
    private android.animation.ValueAnimator navAnimator;
    private int navGeneration;
    private void stopNavMotion(){
        navGeneration++;
        if(navAnimator!=null){
            android.animation.ValueAnimator clock=navAnimator;
            navAnimator=null;clock.removeAllUpdateListeners();clock.removeAllListeners();clock.cancel();
        }
    }
    private void drawNavMotion(View droplet,float cell){
        droplet.setTranslationX(navMotion.position()*cell);
        float stretch=navMotion.stretch();
        droplet.setScaleX(1f+stretch);droplet.setScaleY(1f-stretch*.28f);
    }
    private ScrollView activeScroll;
    private long lastMinute;
    private void addPress(View v){
        if(v.isClickable()&&!(v instanceof Switch)&&!(v instanceof android.widget.SeekBar)&&!(v instanceof EditText)){
            v.setOnTouchListener((target,event)->{
                int action=event.getActionMasked();
                boolean down=action==android.view.MotionEvent.ACTION_DOWN;
                if(down||action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL){
                    target.animate().cancel();
                    if(android.animation.ValueAnimator.areAnimatorsEnabled()){
                        target.animate().scaleX(down?.97f:1f).scaleY(down?.97f:1f).setDuration(down?75:130)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                    }else{target.setScaleX(1f);target.setScaleY(1f);}
                }
                return false;
            });
        }
        if(v instanceof android.view.ViewGroup g)for(int i=0;i<g.getChildCount();i++)addPress(g.getChildAt(i));
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            if(CampusOwnerGate.blocked(MainActivity.this)){showOwnerGate();return;}
            if(resumed)Operations.foreground(MainActivity.this);
            if(activeScroll!=null&&selected==0&&!showPastDue&&lastMinute!=System.currentTimeMillis()/60000){
                int y=activeScroll.getScrollY();ScrollView page=activeScroll;
                lastMinute=System.currentTimeMillis()/60000;body.removeAllViews();home();addPress(body);
                page.post(()->page.scrollTo(0,y));
            }
            handler.postDelayed(this,60010-System.currentTimeMillis()%60000);
        }
    };
    private ForegroundQuoteSession greetingQuote=new ForegroundQuoteSession();
    private TextView greetingQuoteView;
    private String currentGreetingQuote(){
        return HomeGreeting.quote(Math.max(0,greetingQuote.index()));
    }
    @Override protected void onStart(){
        super.onStart();
        if(greetingQuote.needsQuote()){
            android.content.SharedPreferences prefs=getSharedPreferences("home-greeting",MODE_PRIVATE);
            HomeGreeting.QuoteDraw draw=HomeGreeting.drawQuote(prefs.getString("seen-quotes",""),
                    prefs.getInt("last-quote",-1),java.util.concurrent.ThreadLocalRandom.current());
            greetingQuote.use(draw.index());
            prefs.edit().putInt("last-quote",draw.index()).putString("seen-quotes",draw.seen()).apply();
            if(greetingQuoteView!=null)greetingQuoteView.setText(currentGreetingQuote());
        }
    }
    // An internal, full-screen Activity can stop MainActivity, even if the user has
    // not left the app; many such screens deliberately live in separate processes.
    private boolean internalScreenCoversHome(){
        try{
            android.app.ActivityManager manager=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
            if(manager!=null)for(android.app.ActivityManager.AppTask task:manager.getAppTasks()){
                android.app.ActivityManager.RecentTaskInfo info=task.getTaskInfo();
                if(info==null)continue;
                int taskId=android.os.Build.VERSION.SDK_INT>=29?info.taskId:info.id;
                if(taskId!=getTaskId())continue;
                android.content.ComponentName top=info.topActivity;
                return top!=null&&getPackageName().equals(top.getPackageName())
                        &&!getComponentName().equals(top);
            }
        }catch(RuntimeException ignored){}
        return false;
    }
    @Override protected void onStop(){
        greetingQuote.onStop(isChangingConfigurations(),internalScreenCoversHome());
        super.onStop();
    }
    @Override public Object onRetainNonConfigurationInstance(){
        return Integer.valueOf(greetingQuote.index());
    }
    @Override protected void onResume() {
        super.onResume(); UpdateInstaller.onResume(this); resumed=true;if(CampusOwnerGate.blocked(this)){CampusOwnerGate.suspend(this);stopPrivateServices();if(data!=null)showOwnerGate();return;}handler.post(attendanceTick);Telemetry.start(this);if(data==null)return;Operations.foreground(this);tick.run(); updateAlarms();refreshCardOnOpen();refreshDorm();if(selected==2)refreshSpending();autoQuickRefresh();if(System.currentTimeMillis()-lastForegroundReload>60000){lastForegroundReload=System.currentTimeMillis();Repository.read(this,next->{},()->{if(selected==0)quickHome();else if(selected==3&&sub==2){int y=activeScroll==null?0:activeScroll.getScrollY();show();ScrollView page=activeScroll;if(page!=null)page.post(()->page.scrollTo(0,y));}});}
        scheduleRefresh();
    }

    @Override protected void onPause() {
        handler.removeCallbacks(periodic);Telemetry.stop();stopAttendanceCheck(false);
        resumed=false;handler.removeCallbacks(tick); super.onPause();
    }

    @Override protected void onDestroy(){
        stopNavMotion();super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(focused)handler.postDelayed(()->{if(data!=null&&hasWindowFocus())maybeBackgroundPrompt();},1800);
    }

    private boolean backgroundPrompting;
    private void maybeBackgroundPrompt(){
        if(CampusOwnerGate.blocked(this)||data==null||!resumed||isFinishing()||isDestroyed()||!hasWindowFocus()||backgroundPrompting||!data.settings.getBoolean("campus-connected",false)||data.settings.getBoolean("background-update-asked",false))return;
        if(data.settings.getBoolean("background-auto-update",false)){data.settings.edit().putBoolean("background-update-asked",true).apply();return;}
        backgroundPrompting=true;
        Runnable skip=()->data.settings.edit().putBoolean("background-update-asked",true).apply();
        Runnable enable=()->{data.settings.edit().putBoolean("background-update-asked",true).putBoolean("background-auto-update",true).putBoolean(GradeWatchJob.CONFIG,true).apply();updateAlarms();
            if(!Reminders.allowed(this)&&android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},87);};
        if(UiDialog.show(this,"后台自动更新","在系统允许时，每小时检查新作业、成绩和校园通知，发现更新就提醒你。无需长驻后台，可在设置随时关闭。","暂不开启",skip,"开启",enable,skip,()->backgroundPrompting=false)==null)backgroundPrompting=false;
    }

    private void refreshCardOnOpen(){
        if(CampusOwnerGate.blocked(this)||data==null||!resumed||cardUpdating||!data.settings.getBoolean("campus-connected",false))return;
        long now=System.currentTimeMillis();if(now-cardRefreshRequested<45000)return;
        cardRefreshRequested=now;cardUpdating=true;cardFailed=false;renderCardBalance();
        android.os.ResultReceiver r=new android.os.ResultReceiver(handler){
            @Override protected void onReceiveResult(int code,Bundle result){
                cardUpdating=false;if(isDestroyed()||data==null||CampusOwnerGate.blocked(MainActivity.this)||!data.settings.getBoolean("campus-connected",false))return;
                String amount=result==null?"":result.getString("amount","");
                if(code==1&&amount.matches("[0-9]{1,7}(?:[.][0-9]{1,2})?")){String prior=displayName();var editor=data.settings.edit().putString("campus-card-balance",amount).putLong("campus-card-time",result.getLong("time",System.currentTimeMillis()));String name=result.getString("studentName","");if(name.matches("[一-龥·]{2,8}"))editor.putString("campus-verified-name",name);editor.apply();if(selected==0&&!prior.equals(displayName()))show();}else cardFailed=true;
                renderCardBalance();
            }
        };
        try{startService(new Intent(this,CardRefreshService.class).putExtra("receiver",r));}catch(Exception e){cardUpdating=false;cardFailed=true;renderCardBalance();}
        handler.postDelayed(()->{if(cardUpdating&&System.currentTimeMillis()-cardRefreshRequested>=44000){cardUpdating=false;cardFailed=true;renderCardBalance();}},50000);
    }
    private void renderCardBalance(){
        if(cardAmountView==null||cardUpdatedView==null||data==null)return;
        String card=data.settings.getString("campus-card-balance","");
        cardAmountView.setText(card.isBlank()?"—":card+" 元");
        long last=data.settings.getLong("campus-card-time",0);
        String info=last>0?"更新时间 "+TIME.format(Instant.ofEpochMilli(last)):"尚未取得学校真实余额";
        if(cardUpdating)info="正在自动刷新 · "+info;else if(cardFailed)info="本次未更新 · "+info;
        cardUpdatedView.setText(info);
    }
    private JSONObject spendingSnapshot(){try{return new JSONObject(data.settings.getString("campus-spending","{}"));}catch(Exception e){return new JSONObject();}}
    private void refreshSpending(){
        if(CampusOwnerGate.blocked(this)||data==null||!resumed||spendingUpdating||!data.settings.getBoolean("campus-connected",false))return;
        long now=System.currentTimeMillis();if(now-spendingRequested<45000)return;
        spendingRequested=now;spendingUpdating=true;spendingFailed=false;renderSpending();
        android.os.ResultReceiver receiver=new android.os.ResultReceiver(handler){@Override protected void onReceiveResult(int code,Bundle result){
            spendingUpdating=false;if(isDestroyed()||data==null||CampusOwnerGate.blocked(MainActivity.this)||!data.settings.getBoolean("campus-connected",false))return;
            if(code==1&&result!=null){try{JSONObject j=new JSONObject(result.getString("json","{}"));if(j.optLong("time")<=0||j.optJSONArray("rows")==null)throw new JSONException("incomplete");data.settings.edit().putString("campus-spending",j.toString()).apply();}catch(Exception e){spendingFailed=true;}}else spendingFailed=true;
            renderSpending();
        }};
        try{startService(new Intent(this,CardSpendingService.class).putExtra("receiver",receiver));}catch(Exception e){spendingUpdating=false;spendingFailed=true;renderSpending();}
        handler.postDelayed(()->{if(spendingUpdating&&System.currentTimeMillis()-spendingRequested>=45000){spendingUpdating=false;spendingFailed=true;renderSpending();}},50000);
    }
    private void renderSpending(){
        if(spendingSummaryView==null||spendingUpdatedView==null||data==null)return;JSONObject s=spendingSnapshot();JSONArray rows=s.optJSONArray("rows");long time=s.optLong("time",0);
        String total=s.optString("observedMonth","");
        spendingSummaryView.setText(rows==null?"—":(s.optBoolean("monthComplete",false)?"本月消费 ":"本月近期消费小计 ")+(total.isBlank()?"查看明细":total+" 元"));
        String info=time>0?"最近 "+s.optInt("rowsRead",0)+" 笔交易 · "+TIME.format(Instant.ofEpochMilli(time)):"尚未读取交易记录";
        spendingUpdatedView.setText((spendingUpdating?"更新中 · ":spendingFailed?"本次未更新 · ":"")+info);
    }
    private void spendingDetails(){
        JSONObject s=spendingSnapshot();JSONArray rows=s.optJSONArray("rows");List<String> items=new ArrayList<>();
        if(rows==null){items.add("尚未读取交易记录");refreshSpending();}else{
            items.add("最近 "+s.optInt("rowsRead",0)+" 笔交易中的成功校园卡消费\n更新时间 "+TIME.format(Instant.ofEpochMilli(s.optLong("time"))));
            String today=s.optString("observedToday","");if(!today.isBlank())items.add("今日已读取消费 "+today+" 元\n非完整账单");
            for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null)items.add((r.optString("merchant").isBlank()?"校园卡消费":r.optString("merchant"))+"    −"+r.optString("amount")+" 元\n"+r.optString("time"));}
            if(rows.length()==0)items.add("最近交易中没有已核实的成功消费");
        }DetailActivity.lines(this,"消费明细",items);
    }
    private JSONObject dormSnapshot(){try{return new JSONObject(data.settings.getString("campus-dorm-reading","{}"));}catch(Exception ignored){return new JSONObject();}}
    private void refreshDorm(){
        if(CampusOwnerGate.blocked(this)||data==null||!resumed||dormUpdating||!data.settings.getBoolean("campus-connected",false))return;
        long now=System.currentTimeMillis();if(now-dormRequested<45000)return;dormRequested=now;dormUpdating=true;dormFailed=false;renderDorm();
        android.os.ResultReceiver receiver=new android.os.ResultReceiver(handler){@Override protected void onReceiveResult(int code,Bundle b){
            dormUpdating=false;if(isDestroyed()||data==null||CampusOwnerGate.blocked(MainActivity.this)||!data.settings.getBoolean("campus-connected",false))return;
            if(code==1&&b!=null){try{JSONObject d=new JSONObject().put("time",b.getLong("time")).put("hasLighting",b.getBoolean("hasLighting")).put("lightingAvailable",b.getBoolean("lightingAvailable")).put("hasAir",b.getBoolean("hasAir")).put("airAvailable",b.getBoolean("airAvailable"));
                for(String key:new String[]{"lightingKwh","lightingMoney","airKwh","airMoney"}){String val=b.getString(key,"");if(val.matches("-?[0-9]{1,8}(?:[.][0-9]{1,4})?"))d.put(key,val);}
                if(d.optLong("time")<=0)throw new JSONException("missing time");data.settings.edit().putString("campus-dorm-reading",d.toString()).apply();
            }catch(Exception e){dormFailed=true;}}else dormFailed=true;renderDorm();
        }};
        try{startService(new Intent(this,DormRefreshService.class).putExtra("receiver",receiver));}catch(Exception e){dormUpdating=false;dormFailed=true;renderDorm();}
        handler.postDelayed(()->{if(dormUpdating&&System.currentTimeMillis()-dormRequested>=45000){dormUpdating=false;dormFailed=true;renderDorm();}},50000);
    }
    private String meter(JSONObject s,String kind,boolean has,boolean available){
        if(!has)return "未单独计量";if(!available)return "暂未更新";String k=s.optString(kind+"Kwh","");String m=s.optString(kind+"Money","");
        if(k.isBlank()&&m.isBlank())return "—";return (k.isBlank()?"—":k+" 度")+"   ·   "+(m.isBlank()?"—":m+" 元");
    }
    private void renderDorm(){
        if(data==null||dormLightingView==null||dormAirView==null||dormStampView==null)return;JSONObject d=dormSnapshot();long time=d.optLong("time",0);
        boolean hasAir=time>0&&d.optBoolean("hasAir"),hasLight=time<=0||d.optBoolean("hasLighting");
        if(dormLightingGroup!=null)dormLightingGroup.setVisibility(hasLight?View.VISIBLE:View.GONE);if(dormAirGroup!=null)dormAirGroup.setVisibility(hasAir?View.VISIBLE:View.GONE);
        if(dormLightingTitle!=null)dormLightingTitle.setText(hasAir?"照明":"剩余电量 · 剩余电费");
        dormLightingView.setText(time>0?meter(d,"lighting",true,d.optBoolean("lightingAvailable")):"—");
        dormAirView.setText(hasAir?meter(d,"air",true,d.optBoolean("airAvailable")):"");
        String stamp=time>0?"更新时间 "+TIME.format(Instant.ofEpochMilli(time)):"尚未读取宿舍电量";dormStampView.setText((dormUpdating?"更新中 · ":dormFailed?"本次未更新 · ":"")+stamp);
    }
    private void scheduleRefresh() {
        handler.removeCallbacks(periodic);
        if(resumed&&data!=null&&!CampusOwnerGate.blocked(this))handler.postDelayed(periodic,3*60_000L);
    }

    private void statusChips(AcademicTerm term){
        TextView name=label(term.label().replace(" 学年第 "," · 第").replace(" 学期","学期"),12,ACCENT,true);
        name.setBackground(ripple(getColor(R.color.tint),dp(24)));
        name.setPadding(dp(12),dp(8),dp(12),dp(8));
        body.addView(name,new LinearLayout.LayoutParams(-2,-2));
    }
    private void usageNotice(){
        LinearLayout card=column();card.setBackground(ripple(getColor(R.color.surface),dp(20)));card.setPadding(dp(15),dp(12),dp(15),dp(10));
        card.addView(label("每日匿名使用统计",15,INK,true));spaceIf(card,3);
        card.addView(label("仅统计日期、当天随机去重码与版本，您可选择参与或关闭。",13,MUTED,false));
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.END);TextView privacy=touch("了解详情",13,MUTED,()->PrivacyPolicy.show(this));privacy.setPadding(dp(8),dp(9),dp(8),dp(9));actions.addView(privacy);
        TextView off=touch("关闭统计",13,ACCENT,()->{Telemetry.choose(this,false);show();});off.setPadding(dp(10),dp(9),dp(10),dp(9));actions.addView(off);
        TextView okay=touch("参与统计",13,ACCENT,()->{Telemetry.choose(this,true);show();});okay.setPadding(dp(10),dp(9),dp(10),dp(9));actions.addView(okay);card.addView(actions);
        body.addView(card,-1,-2);space(12);
    }
    private void attendancePanel(){
        panel(getColor(R.color.surface),()->{
            boolean signedIn=linked(Source.USST);String caption=!signedIn?"校园认证":attendanceBusy&&attendanceCount<0?"查询中":attendanceFailed?"签到状态未能读取":attendanceCount<0?"查看活动":attendanceCount==0?"暂无进行中的签到":attendanceCount+" 项进行中";
            LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);LinearLayout left=column();left.addView(label("进行中的签到",17,INK,true));left.addView(label(caption,13,attendanceCount>0&&!attendanceFailed?ACCENT:MUTED,false));if(attendanceVerified>0&&!attendanceFailed)left.addView(label("更新于 "+java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(AcademicTerm.SHANGHAI).format(Instant.ofEpochMilli(attendanceVerified)),11,MUTED,false));
            if(attendanceCount>0&&!attendanceFailed&&!attendanceTitle.isBlank())left.addView(label(attendanceTitle,14,INK,false));line.addView(left,new LinearLayout.LayoutParams(0,-2,1));
            TextView action=touch(signedIn?"查看  ›":"去登录",14,ACCENT,()->{if(signedIn)startActivity(new Intent(this,AttendanceActivity.class));else open(4,1);});line.addView(action,-2,-2);body.addView(line,-1,-2);
        });
        if(resumed)handler.post(attendanceTick);
    }
    private void attendanceCheck(){
        handler.removeCallbacks(attendanceTick);if(!resumed||data==null||selected!=0||showPastDue||quickSuspended||!linked(Source.USST))return;
        long elapsed=android.os.SystemClock.elapsedRealtime(),wait=45_000L-(elapsed-attendanceLast);
        if(attendanceBusy||attendanceLast!=0&&wait>0){handler.postDelayed(attendanceTick,attendanceBusy?5000:wait);return;}
        attendanceLast=elapsed;attendanceBusy=true;int token=++attendanceEpoch;
        android.os.ResultReceiver receiver=new android.os.ResultReceiver(handler){@Override protected void onReceiveResult(int code,Bundle b){
            if(token!=attendanceEpoch||!resumed||data==null||!linked(Source.USST)||quickSuspended)return;attendanceBusy=false;
            if(code==1&&b!=null&&b.getLong("time",0)>0&&b.getLongArray("ids")!=null){long[] ids=b.getLongArray("ids");attendanceCount=ids.length;attendanceVerified=b.getLong("time");attendanceFailed=false;attendanceTitle=b.getString("title","");
                boolean fresh=false;for(long id:ids)if(id>0&&attendanceSeen.add(id))fresh=true;if(fresh){Toast.makeText(MainActivity.this,"有进行中的课堂签到",Toast.LENGTH_SHORT).show();if(Reminders.allowed(MainActivity.this))Reminders.send(MainActivity.this,"课堂签到","有新的签到活动，请在上课现场及时完成。");}
            }else{attendanceFailed=true;attendanceCount=-1;attendanceTitle="";}
            quickHome();handler.removeCallbacks(attendanceTick);handler.postDelayed(attendanceTick,45_000L);
        }};
        try{startService(new Intent(this,AttendanceStatusService.class).putExtra("receiver",receiver));}catch(RuntimeException unavailable){attendanceBusy=false;attendanceFailed=true;quickHome();handler.postDelayed(attendanceTick,45_000L);}
        handler.postDelayed(()->{if(token==attendanceEpoch&&attendanceBusy){attendanceBusy=false;attendanceFailed=true;attendanceCount=-1;attendanceTitle="";quickHome();handler.postDelayed(attendanceTick,45_000L);}},13000);
    }
    private void stopAttendanceCheck(boolean clear){handler.removeCallbacks(attendanceTick);attendanceEpoch++;attendanceBusy=false;stopService(new Intent(this,AttendanceStatusService.class));if(clear){attendanceCount=-1;attendanceTitle="";attendanceLast=0;attendanceVerified=0;attendanceFailed=false;attendanceSeen.clear();}}

    private void spaceIf(LinearLayout group,int height){group.addView(new View(this),new LinearLayout.LayoutParams(1,dp(height)));}
    private void home() {
        greetingQuoteView=null;
        heading(showPastDue ? "已截止或时间未知" : HomeGreeting.greet(LocalTime.now(AcademicTerm.SHANGHAI),displayName()));
        AcademicTerm term=AcademicTerm.now();
        if(!showPastDue){
            String date=java.time.LocalDate.now(AcademicTerm.SHANGHAI).format(DateTimeFormatter.ofPattern("M月d日 EEEE",Locale.SIMPLIFIED_CHINESE));
            greetingQuoteView=label(currentGreetingQuote(),15,ACCENT,false);body.addView(greetingQuoteView);space(4);body.addView(label(date,14,MUTED,false));space(8);statusChips(term);space(16);
        }
        Instant now = Instant.now();
        List<Map.Entry<Source, Item>> rows = new ArrayList<>();
        boolean anyAttempt = false;
        boolean confirmedEmpty = true;
        for (Source source : Source.values()) {
            Snapshot snapshot = data.sync.get(source);
            anyAttempt |= snapshot.outcome() != null;
            confirmedEmpty &= snapshot.outcome() == Outcome.COMPLETE && snapshot.items().isEmpty();
            for (Item item : snapshot.items()) {
                if (source == Source.CHAOXING && !belongsTo(item, term)) continue;
                rows.add(Map.entry(source, item));
            }
        }
        if (showPastDue) {
            action("返回作业与待办", false, this::togglePastDue);
            rows.removeIf(entry -> !pastDue(entry.getValue(), now));
            renderRows(rows);
            return;
        }
        boolean linked = Arrays.stream(Source.values()).anyMatch(this::linked);
        summaryPanel(rows);
        attendancePanel();
        if(showNotices)link("全校公告搜索","查找",()->startActivity(new Intent(this,CampusAnnouncementActivity.class)));
        if(!linked)action("连接平台",true,()->open(4,1));
        if (rows.isEmpty()) {
            space(20);
            TextView title = label(confirmedEmpty ? "暂无作业与通知"
                    : anyAttempt ? "暂时没有可查看的数据" : "连接平台后查看任务", 21, INK, true);
            title.setGravity(Gravity.CENTER);
            body.addView(title, new LinearLayout.LayoutParams(-1, -2));
            space(20);
        }

        if (rows.isEmpty()){
            if(linked&&!confirmedEmpty)action("查看未更新范围",false,()->open(4,1));
            return;
        }
        space(16);
        LinearLayout filters = new LinearLayout(this);
        filters.setGravity(Gravity.CENTER_VERTICAL);
        addFilter(filters, "作业", false);
        addFilter(filters, "通知", true);
        body.addView(filters, new LinearLayout.LayoutParams(-1, -2));
        long archived = rows.stream().filter(entry -> pastDue(entry.getValue(), now)).count();
        if (!showNotices && archived > 0) {
            space(8);
            link("已截止或时间未知",archived+" 项",this::togglePastDue);
        }
        rows.removeIf(entry -> entry.getValue().notice() != showNotices
                || (!showNotices && pastDue(entry.getValue(), now)));
        if (rows.isEmpty()) {
            space(16);
            String message = Arrays.stream(Source.values()).allMatch(source ->
                    data.sync.get(source).outcome() == Outcome.COMPLETE) ? "暂无" : "暂未读到";
            body.addView(label(!showNotices && archived > 0 ? "暂无未截止作业"
                    : message + (showNotices ? "通知" : "作业"), 16, MUTED, false));
        }
        renderRows(rows);
    }


    private int sub,day=LocalDate.now(AcademicTerm.SHANGHAI).getDayOfWeek().getValue();
    private LocalDate focus;
    private boolean gaps;
    private String termFilter="";
    private String displayName(){String verified=records.optString("studentName","");return verified.isBlank()?data.settings.getString("campus-verified-name",""):verified;}
    private JSONObject records=new JSONObject();
    private boolean resumed;
    void applyCache(LocalData next,JSONObject snapshot){
        data=next;
        if(snapshot!=null)records=snapshot;
        else Toast.makeText(this,"无法读取教务记录，请重新同步",Toast.LENGTH_LONG).show();
        if(resumed){handler.removeCallbacks(tick);lastMinute=System.currentTimeMillis()/60000;tick.run();updateAlarms();scheduleRefresh();}
    }
    private List<JSONObject> list(String key){
        ArrayList<JSONObject> a=new ArrayList<>();
        JSONArray items=records.optJSONArray(key);
        if(items!=null)for(int i=0;i<items.length();i++)if(items.optJSONObject(i)!=null)a.add(items.optJSONObject(i));
        return a;
    }
    private void open(int tab,int part){projecting=false;selected=tab;sub=part;showPastDue=false;show();}
    private void text(String t,int size,int color,boolean bold){body.addView(label(t,size,color,bold));}
    private void note(String t){text(t,14,MUTED,false);}
    private void section(String value){space(20);text(value,19,INK,true);space(12);}
    private void panel(int fill,Runnable content){
        LinearLayout parent=body;
        body=column();body.setBackground(ripple(fill,getResources().getDimensionPixelSize(R.dimen.card_radius)));body.setElevation(dp(1));parent.setClipChildren(false);parent.setClipToPadding(false);
        int pad=getResources().getConfiguration().screenWidthDp<360?dp(12):dp(16);body.setPadding(pad,dp(16),pad,dp(16));
        parent.addView(body,new LinearLayout.LayoutParams(-1,-2));
        content.run();body=parent;space(12);
    }
    private TextView touch(String title,int size,int color,Runnable click){
        TextView v=label(title,size,color,true);v.setGravity(Gravity.CENTER);
        v.setMinimumHeight(dp(44));v.setFocusable(true);
        v.setBackground(ripple(Color.TRANSPARENT,dp(12)));v.setOnClickListener(x->click.run());return v;
    }
    private void link(String title,String detail,Runnable click){
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(56));row.setPadding(dp(16),dp(8),dp(16),dp(8));
        row.setBackground(ripple(getColor(R.color.surface),dp(20)));row.setOnClickListener(x->click.run());row.setFocusable(true);
        boolean stack=getResources().getConfiguration().fontScale>1.3f && getResources().getConfiguration().screenWidthDp<410;
        if(stack) row.setOrientation(LinearLayout.VERTICAL);
        row.addView(label(title,16,INK,true),new LinearLayout.LayoutParams(stack?-1:0,-2,stack?0:1));
        TextView right=label(detail+"   ›",14,ACCENT,false);if(!stack)right.setMaxWidth(dp(148));row.addView(right);
        body.addView(row);space(8);
    }
    private void back(String name){body.addView(touch("‹  "+name,15,ACCENT,()->open(selected,0)),new LinearLayout.LayoutParams(-2,-2));}
    private void tabs(String[] names,int index,java.util.function.IntConsumer callback){
        LinearLayout row=new LinearLayout(this);row.setBackground(ripple(getColor(R.color.rule),dp(16)));row.setPadding(dp(4),dp(4),dp(4),dp(4));
        for(int i=0;i<names.length;i++){
            int n=i;TextView v=touch(names[i],14,i==index?ACCENT:MUTED,()->callback.accept(n));
            if(i==index)v.setBackground(ripple(getColor(R.color.surface),dp(12)));
            row.addView(v,new LinearLayout.LayoutParams(0,-2,1));
        }
        body.addView(row);space(12);
    }
    private ImageView campusPhoto(){
        ImageView photo=new ImageView(this);photo.setImageResource(R.drawable.sync_campus);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable clip=new GradientDrawable();clip.setColor(Color.WHITE);clip.setCornerRadius(dp(21));photo.setBackground(clip);photo.setClipToOutline(true);
        photo.setContentDescription("上海理工大学校园风景");return photo;
    }
    private void profile(){
        if(sub>0){back("我的");if(sub==1)connections();else settings();return;}
        heading("我的");
        FrameLayout campus=new FrameLayout(this);GradientDrawable clip=new GradientDrawable();clip.setColor(Color.WHITE);clip.setCornerRadius(dp(26));campus.setBackground(clip);campus.setClipToOutline(true);
        ImageView cover=campusPhoto();campus.addView(cover,new FrameLayout.LayoutParams(-1,-1));
        View fade=new View(this);fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xf0202932,0x801b2630,0x10000000}));campus.addView(fade,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout copy=column();copy.setGravity(Gravity.CENTER_VERTICAL);copy.setPadding(dp(18),dp(16),dp(18),dp(16));
        copy.addView(label("上海理工大学",23,Color.WHITE,true));copy.addView(label(AcademicTerm.now().label(),13,0xfff3f0f3,false));
        campus.addView(copy,new FrameLayout.LayoutParams(-1,-1));body.addView(campus,new LinearLayout.LayoutParams(-1,dp(135)));space(14);
        link("账号管理","校园账号与学习通",()->open(4,1));

        section("教务");
        if(Operations.enabled("registrar"))link("同步教务与一网畅学",records.length()>0?"重新同步":"校园认证",()->campusLogin(false));
        link("学期设置",weekLabel(),this::chooseDate);
        int lead=data.settings.getInt(Reminders.CONFIG,0);
        link("提醒设置","上课、考试与待办",()->open(4,2));
        if(!Reminders.allowed(this))link("新作业通知","授权",()->{if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},87);else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));});
        link("校历","教学日历",()->DetailActivity.open(this,"校历","calendar"));
        link("校园地图","查看校区",()->DetailActivity.open(this,"校园地图","map"));
        section("同步与存储");
        for(Source source:Source.values())link(name(source),summary(data.sync.get(source)),()->open(4,1));
        link("公告","",()->DetailActivity.lines(this,"公告",Operations.announcements()));
        link("设置","提醒、隐私与数据",()->open(4,2));
    }
    private void chooseName(){
        EditText input=new EditText(this);input.setSingleLine();input.setHint("输入姓名或称呼");input.setText(displayName());
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        new AlertDialog.Builder(this).setTitle("首页称呼").setMessage("仅保存在本机，用于首页问候。").setView(input)
            .setNegativeButton("取消",null).setPositiveButton("保存",(dialog,n)->{data.settings.edit().putString("display-name",input.getText().toString().trim()).apply();show();}).show();
    }
    private void chooseReminder(){
        DetailActivity.choose(this,"提醒时间",91,new String[]{"关闭","提前 10 分钟","提前 30 分钟","提前 60 分钟","发送测试通知"},null,null);
    }
    private void setLead(int n){
            if(n==4){
                if(Reminders.allowed(this))Reminders.send(this,"上理一下","测试通知已送达");
                else Toast.makeText(this,"请先开启提醒和系统通知",Toast.LENGTH_SHORT).show();
                return;
            }
            data.settings.edit().putInt(Reminders.CONFIG,new int[]{0,10,30,60}[n]).apply();
            if(n>0&&!Reminders.allowed(this)){
                if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},87);
                else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));
            }
            updateAlarms();show();
    }
    @Override public void onRequestPermissionsResult(int n,String[] p,int[] results){
        super.onRequestPermissionsResult(n,p,results);
        if(n==87&&data!=null){updateAlarms();show();}
    }
    private void updateAlarms(){
        if(data==null)return;if(CampusOwnerGate.blocked(this)){CampusOwnerGate.suspend(this);Reminders.scheduleTyped(this,data.settings,List.of());return;}data.settings.edit().putBoolean(GradeWatchJob.CONFIG,data.settings.getBoolean("background-auto-update",false)).apply();for(Source source:Source.values())TaskBackgroundJob.schedule(this,source,data.workRoster(source),data.settings.getBoolean("background-auto-update",false)&&linked(source)&&Reminders.allowed(this)&&Operations.enabled(source.name()));
        GradeWatchJob.schedule(this,data.settings.getBoolean("background-auto-update",false)&&linked(Source.USST)&&Reminders.allowed(this));
        LifeNoticeJob.schedule(this,data.settings.getBoolean("background-auto-update",false)&&Reminders.systemAllowed(this));
        List<Reminders.Event> events=new ArrayList<>();
        for(int i=0;i<21;i++){
            LocalDate d=today().plusDays(i);
            for(JSONObject r:scheduled(d,false)){
                Agenda.Slot slot=slot(r);long due=d.atStartOfDay(AcademicTerm.SHANGHAI).plusMinutes(slot.begin()).toInstant().toEpochMilli();
                events.add(new Reminders.Event(ReminderSettings.Kind.CLASS,due,slot.time()+" "+r.optString("name")+" "+room(r)));
            }
        }
        for(JSONObject r:exams()){
            Instant due=exam(r);if(due!=null)events.add(new Reminders.Event(ReminderSettings.Kind.EXAM,due.toEpochMilli(),r.optString("name")+" · "+TIME.format(due)+" "+room(r)));
        }
        for(Source src:Source.values())for(Item item:data.sync.get(src).items()){
            if(item.notice()||item.deadline()==null||item.deadlineRetained()||item.submission()==Submission.SUBMITTED)continue;
            if(src==Source.CHAOXING&&!belongsTo(item,AcademicTerm.now()))continue;
            events.add(new Reminders.Event(ReminderSettings.Kind.TASK,item.deadline().toEpochMilli(),item.title()+" 将于 "+(item.deadlineEstimated()?"约 ":"")+TIME.format(item.deadline())+" 截止"));
        }
        android.content.SharedPreferences prefs=data.settings;
        Repository.IO.execute(()->Reminders.scheduleTyped(getApplicationContext(),prefs,events));
    }
    private LocalDate today(){return LocalDate.now(AcademicTerm.SHANGHAI);}
    private LocalDate start(){return termStart(TeachingCalendar.termFor(today()));}
    private LocalDate termStart(AcademicTerm term){
        TeachingCalendar.TermWeeks calendar=TeachingCalendar.verified(term);
        if(calendar!=null)return calendar.start();
        return LocalDate.ofEpochDay(data.settings.getLong("start-"+term.key(),0));
    }
    private TeachingCalendar.TermWeeks timetableBounds(AcademicTerm term){
        TeachingCalendar.TermWeeks verified=TeachingCalendar.verified(term);if(verified!=null)return verified;
        LocalDate start=termStart(term);if(start.toEpochDay()==0)return null;
        int last=0;
        for(JSONObject row:termCourses(term)){
            String meeting=weekly(row);int split=meeting.indexOf('节');if(split<0)continue;
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("[0-9]{1,2}").matcher(meeting.substring(split+1));
            while(m.find()){int value=Integer.parseInt(m.group());if(value<=24)last=Math.max(last,value);}
        }
        return last==0?null:new TeachingCalendar.TermWeeks(monday(start),last,0,0,0,0,0,0);
    }
    private String weekLabel(){
        AcademicTerm term=TeachingCalendar.termFor(today());TeachingCalendar.TermWeeks bounds=timetableBounds(term);
        if(bounds==null)return "设置开学日";
        int week=bounds.weekOf(today());
        return week==0?(today().isBefore(bounds.start())?"尚未开学":"假期"):"第 "+week+" 周 "+bounds.phase(week);
    }
    private void chooseDate(){
        AcademicTerm term=selected==1?courseTerm():TeachingCalendar.termFor(today());
        TeachingCalendar.TermWeeks official=TeachingCalendar.verified(term);
        if(official!=null){
            new AssignmentChrome.Dialog(this).setTitle(term.label()).setMessage("学校校历："+official.start()+" 至 "+official.end()+"（共 "+official.weeks()+" 周）").setPositiveButton("完成",null).show();
            return;
        }
        LocalDate start=termStart(term),d=start.toEpochDay()==0?today():start;
        android.app.DatePickerDialog dialog=new android.app.DatePickerDialog(this,(v,y,m,n)->{
            data.settings.edit().putLong("start-"+term.key(),LocalDate.of(y,m+1,n).toEpochDay()).apply();semesterGrid=false;courseWeek=0;updateAlarms();show();
        },d.getYear(),d.getMonthValue()-1,d.getDayOfMonth());
        dialog.setTitle("设置该学期开学日");dialog.show();
    }
    private String weekly(JSONObject r){return r.optString("meeting").replace("星期","周").replace("礼拜","周").replace("周数:","").replace("周数：","");}
    private String room(JSONObject r){
        String name=r.optString("room");int at=name.indexOf("上课地点");
        return at<0?name:name.substring(at+4).replaceFirst("^[：: ]+","");
    }
    private List<JSONObject> termCourses(AcademicTerm term){
        List<JSONObject> rows=list("schedule");rows.removeIf(r->!term.equals(Forecast.term(r)));return rows;
    }
    private List<JSONObject> lessons(AcademicTerm term,int n){
        List<JSONObject> rows=termCourses(term);String key="一二三四五六日".substring(n-1,n);
        rows.removeIf(r->!weekly(r).startsWith("周"+key));return rows;
    }

    private AcademicTerm scheduleTerm;
    private int courseWeek;
    private boolean semesterGrid,timetableSyncPending;
    private String failedScheduleTerm="";
    private AcademicTerm courseTerm(){return scheduleTerm==null?TeachingCalendar.termFor(today()):scheduleTerm;}
    private LocalDate monday(LocalDate d){return d.minusDays(d.getDayOfWeek().getValue()-1);}
    private List<JSONObject> scheduled(LocalDate d,boolean all){return scheduled(TeachingCalendar.termFor(d),d,all);}
    private List<JSONObject> scheduled(AcademicTerm term,LocalDate d,boolean all){
        List<JSONObject> a=lessons(term,d.getDayOfWeek().getValue());
        TeachingCalendar.TermWeeks bounds=timetableBounds(term);
        int week=bounds==null?0:bounds.weekOf(d);
        if(!all&&week==0)return new ArrayList<>();
        a.removeIf(r->slot(r)==null||!all&&!Agenda.occurs(weekly(r),week));
        a.sort(Comparator.comparingInt(r->slot(r).first()));
        return a;
    }
    private Agenda.Slot slot(JSONObject r){return Agenda.parse(weekly(r));}
    private void openCourseWeek(LocalDate d){
        semesterGrid=false;scheduleTerm=TeachingCalendar.termFor(d);
        TeachingCalendar.TermWeeks bounds=timetableBounds(courseTerm());courseWeek=bounds==null?0:bounds.nearestWeek(d);select(1);
    }
    private void daySheet(LocalDate d,boolean all){
        List<String> lines=new ArrayList<>();
        for(JSONObject r:scheduled(courseTerm(),d,all))lines.add(r.optString("name")+"\n"+slot(r).time()+"  ·  "+room(r)+"\n"+weekly(r));
        DetailActivity.lines(this,(all?"":d.format(DateTimeFormatter.ofPattern("M月d日  ")))+"周"+"一二三四五六日".charAt(d.getDayOfWeek().getValue()-1)+"课表",lines);
    }
    private JSONObject scheduleState(AcademicTerm term){
        JSONObject states=records.optJSONObject("schedule-states");
        JSONObject state=states==null?null:states.optJSONObject(term.key());return state==null?new JSONObject():state;
    }
    private void chooseScheduleTerm(){
        AcademicTerm current=TeachingCalendar.termFor(today());
        Set<AcademicTerm> candidates=new HashSet<>();candidates.add(current);candidates.add(TeachingCalendar.next(current));candidates.add(TeachingCalendar.previous(current));candidates.add(TeachingCalendar.previous(TeachingCalendar.previous(current)));candidates.add(courseTerm());
        for(JSONObject row:list("schedule")){AcademicTerm found=Forecast.term(row);if(found!=null)candidates.add(found);}
        JSONObject states=records.optJSONObject("schedule-states");
        if(states!=null)states.keys().forEachRemaining(key->{AcademicTerm found=AcademicTerm.identify(key);if(found!=null)candidates.add(found);});
        List<AcademicTerm> terms=new ArrayList<>(candidates);terms.sort(Comparator.comparingInt(AcademicTerm::year).thenComparingInt(AcademicTerm::semester).reversed());
        String[] options=new String[terms.size()];for(int i=0;i<options.length;i++){AcademicTerm term=terms.get(i);options[i]=term.label()+(term.equals(current)?" · 当前":term.equals(TeachingCalendar.next(current))?" · 下学期":"");}
        new AssignmentChrome.Dialog(this).setTitle("切换学期").setSingleChoiceItems(options,terms.indexOf(courseTerm()),(dialog,index)->{
            dialog.dismiss();scheduleTerm=terms.get(index);courseWeek=0;show();
            if(termCourses(scheduleTerm).isEmpty()&&scheduleState(scheduleTerm).optString("state").isEmpty()&&data.settings.getBoolean("campus-connected",false))refreshScheduleTerm();
        }).setNegativeButton("取消",null).show();
    }
    private void refreshScheduleTerm(){
        if(timetableSyncPending)return;
        if(!Operations.enabled("registrar")){Operations.message(this,"教务系统维护中");return;}
        if("changed".equals(CampusOwnerGate.state(this))){showOwnerGate();return;}
        timetableSyncPending=true;failedScheduleTerm="";suspendQuickRefresh();CampusOwnerGate.suspend(this);stopPrivateServices();
        startActivityForResult(new Intent(this,RegistrarActivity.class).putExtra("rules",Operations.rules()).putExtra("scheduleTerm",courseTerm().key()),30);
    }
    private int[] palette;
    private int courseColor(String name){
        SortedSet<String> names=new TreeSet<>();
        for(JSONObject row:termCourses(courseTerm())){String n=row.optString("name");if(!n.isBlank())names.add(n);}
        int index=0;
        for(String n:names){if(n.equals(name))return palette[index%palette.length];index++;}
        return palette[Math.floorMod(name.hashCode(),palette.length)];
    }
    private int portalFilter;
    private void coursePortal(){
        back("课程表");heading("课程门户");
        tabs(new String[]{"双平台","一网畅学","学习通"},portalFilter,n->{portalFilter=n;show();});
        int count=0;for(Source source:Source.values()){
            if(portalFilter==1&&source!=Source.USST||portalFilter==2&&source!=Source.CHAOXING||!linked(source))continue;
            JSONArray roster;try{roster=new JSONArray(data.settings.getString("work-roster-"+source.name()+"-"+AcademicTerm.now().key(),"[]"));}catch(JSONException invalid){continue;}if(roster.length()==0)continue;section(name(source));Set<String> seen=new HashSet<>();
            for(int i=0;i<roster.length();i++){JSONObject course=roster.optJSONObject(i);if(course==null)continue;String url=course.optString("url"),title=course.optString("course");if(url.isBlank()||title.isBlank()||!seen.add(url))continue;count++;
                Class<?> detail=source==Source.USST?CoursePortalActivity.School.class:CoursePortalActivity.Chaoxing.class;
                link(title,"课程详情",()->startActivity(new Intent(this,detail).putExtra("courseUrl",url).putExtra("courseName",title).putExtra("term",AcademicTerm.now().key())));
            }
        }
        if(count==0)link("同步本学期课程","账号管理",()->open(4,1));
    }
    private void courses(){
        if(sub==2){coursePortal();return;}
        heading("课程");
        link("课程门户","资料与课堂活动",()->open(1,2));
        AcademicTerm term=courseTerm();TeachingCalendar.TermWeeks bounds=timetableBounds(term);
        link("学期",term.label()+"  ›",this::chooseScheduleTerm);
        JSONObject readState=scheduleState(term);String state=readState.optString("state");
        List<JSONObject> termRows=termCourses(term);
        link("同步此学期课表",readState.optLong("updated")>0?stamp(readState.optLong("updated")):"读取学校教务",this::refreshScheduleTerm);
        if(term.key().equals(failedScheduleTerm))note("本次未能完整读取该学期课表，已保留本机数据。");
        if("future-empty".equals(state))note("教务暂未返回该学期课表安排，可能尚未开放或排课；不代表未选课。已保留旧记录。");
        else if("partial".equals(state))note("学校返回部分课程，旧数据已保留。");
        List<JSONObject> pendingRows=new ArrayList<>();Set<String> pendingNames=new HashSet<>();
        boolean hasScheduled=false;
        for(JSONObject row:termRows){
            if(slot(row)!=null)hasScheduled=true;
            else if("待排课".equals(row.optString("meeting"))&&pendingNames.add(row.optString("code")+"|"+row.optString("name")))pendingRows.add(row);
        }
        if(!pendingRows.isEmpty()){
            section("已选待排课");
            for(JSONObject row:pendingRows)note(row.optString("name")+(row.optString("credit").isBlank()?"":" · "+row.optString("credit")+" 学分"));
            space(8);
        }
        if(!hasScheduled){
            note("empty".equals(state)?"学校暂未返回该学期课程安排。":termRows.isEmpty()?"尚无可显示的课表，请同步该学期。":"已选课程暂未安排上课时间。");return;
        }
        if(bounds==null){semesterGrid=true;link("设置该学期开学日","开启周课表",this::chooseDate);}
        tabs(new String[]{"周课表","学期课表"},semesterGrid?1:0,i->{if(i==0&&bounds==null){chooseDate();return;}semesterGrid=i==1;show();});
        int actualWeek=bounds==null?1:bounds.nearestWeek(today());
        int week=bounds==null?1:bounds.clamp(courseWeek<=0?actualWeek:courseWeek);
        LocalDate mon=bounds==null?monday(today()):bounds.monday(week);
        int days=semesterGrid?7:ReminderSettings.tableDays(data.settings);
        if(!semesterGrid&&bounds!=null){
            LinearLayout header=new LinearLayout(this);
            DateTimeFormatter df=DateTimeFormatter.ofPattern("M月d日");
            TextView previous=touch("‹",24,week>1?ACCENT:MUTED,()->{if(week>1){courseWeek=week-1;show();}});
            previous.setEnabled(week>1);header.addView(previous,dp(44),-2);
            String w="第 "+week+" / "+bounds.weeks()+" 周   ";
            header.addView(touch(w+mon.format(df)+" – "+mon.plusDays(days-1).format(df),15,INK,()->{courseWeek=actualWeek;show();}),new LinearLayout.LayoutParams(0,-2,1));
            TextView next=touch("›",24,week<bounds.weeks()?ACCENT:MUTED,()->{if(week<bounds.weeks()){courseWeek=week+1;show();}});
            next.setEnabled(week<bounds.weeks());header.addView(next,dp(44),-2);body.addView(header);
            String phase=bounds.phase(week);if(!phase.isBlank())note(phase);
            if(week==bounds.weeks())link("查看下一学期","切换学期",this::chooseScheduleTerm);
        }else note(term.label()+"  ·  全部周次");
        space(8);
        boolean all=semesterGrid;
        int maxActual=0;for(int i=0;i<days;i++)for(JSONObject row:scheduled(term,mon.plusDays(i),all))maxActual=Math.max(maxActual,slot(row).last());int periods=ReminderSettings.tablePeriods(data.settings,maxActual);
        LinearLayout grid=new LinearLayout(this);
        grid.setBackground(ripple(getColor(R.color.surface),dp(16)));
        int height=dp(55),top=dp(53);
        LinearLayout times=column();
        grid.addView(times,new LinearLayout.LayoutParams(dp(40),-2));
        TextView unit=label("节次",12,MUTED,true);unit.setGravity(Gravity.CENTER);times.addView(unit,-1,top);
        for(int i=1;i<=periods;i++){
            LinearLayout cell=column();cell.setGravity(Gravity.CENTER);
            TextView number=label(""+i,13,INK,true);number.setGravity(Gravity.CENTER);cell.addView(number);TextView time=label(Agenda.format(Agenda.START[i]),10,MUTED,false);
            time.setGravity(Gravity.CENTER);time.setAutoSizeTextTypeUniformWithConfiguration(8,11,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
            cell.addView(time,-1,dp(18));times.addView(cell,-1,height);
        }
        for(int i=0;i<days;i++){
            LocalDate d=mon.plusDays(i);
            LinearLayout col=column();
            grid.addView(col,new LinearLayout.LayoutParams(0,-2,1));
            boolean current=!all&&today().equals(d);
            if(current)col.setBackground(ripple(getColor(R.color.calendar_active),dp(12)));
            TextView date=touch("周"+"一二三四五六日".charAt(i)+(all?"":"\n"+d.format(DateTimeFormatter.ofPattern("M/d"))),12,current?ACCENT:INK,()->daySheet(d,all));
            date.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
            col.addView(date,-1,top);
            List<JSONObject> rows=scheduled(term,d,all);
            int cursor=1,index=0;
            while(cursor<=periods){
                if(index>=rows.size()||slot(rows.get(index)).first()>cursor){
                    View empty=new View(this);empty.setBackgroundColor(cursor%2==0?0x090d557e:0x00000000);
                    col.addView(empty,-1,height);cursor++;continue;
                }
                JSONObject r=rows.get(index++);
                int end=slot(r).last(),count=1;
                while(index<rows.size()&&slot(rows.get(index)).first()<=end){
                    end=Math.max(end,slot(rows.get(index++)).last());count++;
                }
                String name=r.optString("name");
                String display=count>1?name+"\n等 "+count+" 门":name+"\n"+room(r);
                TextView v=touch(display,12,INK,()->daySheet(d,all));
                v.setContentDescription(display+"  "+weekly(r));
                v.setPadding(dp(2),dp(4),dp(2),dp(4));
                v.setBackground(ripple(courseColor(name),dp(8)));
                v.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
                v.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,(end-cursor+1)*height-dp(2));
                lp.setMargins(dp(1),dp(1),dp(1),dp(1));col.addView(v,lp);cursor=end+1;
            }
        }
        body.addView(grid,new LinearLayout.LayoutParams(-1,-2));
        space(12);link("课程表设置",weekLabel(),()->open(4,2));
    }
    private Instant exam(JSONObject r){return ExamTime.read(r.optString("time"));}
    private List<JSONObject> exams(){
        List<JSONObject> a=list("exams");a.removeIf(r->{AcademicTerm t=Forecast.term(r);Instant time=exam(r);if(t==null&&time!=null)t=AcademicTerm.at(time.atZone(AcademicTerm.SHANGHAI).toLocalDate());return time==null||!AcademicTerm.now().equals(t);});a.sort(Comparator.comparing(this::exam,Comparator.nullsLast(Comparator.naturalOrder())));return a;
    }
    private LocalDate date(JSONObject r){return exam(r).atZone(AcademicTerm.SHANGHAI).toLocalDate();}
    private void summaryPanel(List<Map.Entry<Source,Item>> rows){
        LocalDate d=today();
        LocalTime clock=LocalTime.now(AcademicTerm.SHANGHAI);
        int minute=clock.getHour()*60+clock.getMinute();
        Instant now=Instant.now();
        List<JSONObject> c=scheduled(d,false);
        c.removeIf(r->slot(r).end()<=minute);
        List<Agenda.Slot> slots=new ArrayList<>();
        for(JSONObject r:c)slots.add(slot(r));
        List<String> tags=Agenda.labels(slots,minute);
        if(list("schedule").isEmpty())panel(getColor(R.color.mint),()->{
            text("课表尚未同步",18,INK,true);note("连接校园账号后即可查看今天和接下来的课程。");
        });
        else if(start().toEpochDay()==0)panel(getColor(R.color.mint),()->{text("设置本学期开学日",18,INK,true);note("设置后显示准确的每日课程和上课提醒。");body.setOnClickListener(v->chooseDate());});
        else if(tags.isEmpty())panel(getColor(R.color.mint),()->{
            text("今天，没课了",21,INK,true);
            List<JSONObject> tomorrow=scheduled(d.plusDays(1),false);
            note(HomeGreeting.tomorrow(tomorrow.isEmpty()?null:slot(tomorrow.get(0))));
            int shown=0;LocalDate[] target={d};
            for(int i=1;i<=14&&shown<2;i++){
                LocalDate next=d.plusDays(i);
                for(JSONObject r:scheduled(next,false)){
                    if(shown>=2)break;if(shown==0)target[0]=next;shown++;
                    space(8);text(next.format(DateTimeFormatter.ofPattern("M月d日 EEEE",Locale.SIMPLIFIED_CHINESE))+" · "+r.optString("name"),16,INK,true);
                    note(slot(r).time()+"   "+room(r));
                }
            }
            if(shown==0)note("未来两周没有已同步的课程。");
            body.setOnClickListener(v->openCourseWeek(target[0]));
        });
        else panel(getColor(R.color.mint),()->{
            text("今日课表   ›",15,getColor(R.color.secondary),true);
            for(int i=0;i<tags.size();i++){
                JSONObject r=c.get(i);space(8);
                text(tags.get(i)+"  "+r.optString("name"),18,INK,true);
                note(slot(r).time()+"   "+room(r));
            }
            body.setOnClickListener(v->openCourseWeek(d));
        });
        List<JSONObject> future=exams();
        future.removeIf(r->Agenda.days(now,exam(r))<0);
        if(!future.isEmpty())panel(getColor(R.color.exam_tint),()->{
            text("近期考试   ›",16,getColor(R.color.exam_mark),true);
            for(JSONObject r:future.subList(0,Math.min(2,future.size()))){
                long days=Agenda.days(now,exam(r));
                space(8);text((days==0?"今天考试":"倒计时 "+days+" 天")+"   "+r.optString("name"),16,INK,true);
                note(r.optString("time").replace("(","  ").replace(")","")+"  "+r.optString("room"));
            }
            body.setOnClickListener(v->{focus=date(future.get(0));open(3,1);});
        });
        LinearLayout row=new LinearLayout(this);
        if(quickRefreshing)row.addView(new FoxPanel.Runner(this),new LinearLayout.LayoutParams(dp(44),dp(25)));
        row.addView(touch(quickRefreshing?"更新中 "+quickFinished+"/"+quickTotal:"刷新任务",15,ACCENT,this::refreshAll),new LinearLayout.LayoutParams(0,-2,1));body.addView(row);
        String freshness=taskFreshness();if(!freshness.isBlank())body.addView(label(freshness,12,MUTED,false));
    }
    private void study(){
        illustratedTitle("学习",32,FeatureArt.Kind.STUDY);
        tabs(new String[]{"考试","成绩","培养计划"},Math.max(0,sub-1),n->open(3,n+1));
        if(sub<2)calendar();else if(sub==2)grades();else credits();
    }
    private void calendar(){
        long updated=records.optLong("updated-exams",0);if(updated>0)note("考试更新 "+stamp(updated));
        List<JSONObject> a=exams();
        if(a.isEmpty()){link("获取考试安排","同步教务",()->campusLogin(false));return;}
        if(focus==null)focus=a.stream().filter(r->exam(r)!=null&&!exam(r).isBefore(Instant.now())).findFirst().map(this::date).orElse(today());
        LocalDate first=focus.withDayOfMonth(1);
        panel(getColor(R.color.surface),()->{
            LinearLayout head=new LinearLayout(this);
            head.addView(touch("‹",26,ACCENT,()->{focus=first.minusMonths(1);show();}),dp(46),-2);
            head.addView(touch(first.format(DateTimeFormatter.ofPattern("yyyy 年 M 月")),18,INK,()->{focus=today();show();}),new LinearLayout.LayoutParams(0,-2,1));
            head.addView(touch("›",26,ACCENT,()->{focus=first.plusMonths(1);show();}),dp(46),-2);
            body.addView(head);
            int offset=first.getDayOfWeek().getValue()-1;
            for(int w=-1;w*7<offset+first.lengthOfMonth();w++){
                LinearLayout line=new LinearLayout(this);
                for(int i=0;i<7;i++){
                    int n=w*7+i-offset+1;
                    boolean valid=n>0&&n<=first.lengthOfMonth();
                    LocalDate d=valid?first.withDayOfMonth(n):null;
                    boolean marked=valid&&a.stream().anyMatch(r->exam(r)!=null&&date(r).equals(d));
                    TextView v=touch(w<0?"一二三四五六日".substring(i,i+1):valid?""+n:"",14,w<0?MUTED:marked?getColor(R.color.exam_mark):INK,()->{focus=d;show();});
                    v.setSingleLine();v.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);v.setEnabled(valid);
                    if(marked)v.setBackground(ripple(getColor(R.color.exam_tint),dp(14)));
                    if(focus.equals(d)){v.setBackground(ripple(ACCENT,dp(14)));v.setTextColor(getColor(R.color.on_primary));}
                    if(valid)v.setContentDescription(d+(marked?" 有考试":""));
                    line.addView(v,new LinearLayout.LayoutParams(0,dp(45),1));
                }
                body.addView(line);
            }
        });
        note("共 "+a.size()+" 场考试");
        section(focus.getMonthValue()+" 月 "+focus.getDayOfMonth()+" 日");
        boolean found=false;
        for(JSONObject r:a)if(exam(r)!=null&&focus.equals(date(r))){examRow(r);found=true;}
        if(!found)note("当天没有已同步的考试");
        section("其他日期");
        for(JSONObject r:a)if(exam(r)==null||!focus.equals(date(r)))examRow(r);
    }
    private void examRow(JSONObject r){
        panel(getColor(R.color.surface),()->{text(r.optString("time").replace("(","  ").replace(")",""),14,ACCENT,true);space(4);text(r.optString("name"),17,INK,true);note(r.optString("room","地点待定"));
            if(exam(r)!=null)body.setOnClickListener(v->{focus=date(r);show();});});
    }

    private String num(double x){return java.math.BigDecimal.valueOf(x).stripTrailingZeros().toPlainString();}
    private String semester(String raw){
        return raw.replaceFirst("^([0-9]{4})[-—]([0-9]{4}) *([12])$","$1–$2 第 $3 学期");
    }
    private boolean projecting;
    private void grades(){
        long updated=records.optLong("updated-grades",0);if(updated>0)note("成绩更新 "+stamp(updated));
        rankOverview();
        List<JSONObject> a=list("grades");
        a.sort(Comparator.comparing((JSONObject r)->r.optString("term")).reversed());
        Switch estimate=new Switch(this);estimate.setText("预估加权绩点");estimate.setTextColor(INK);
        estimate.setChecked(projecting);estimate.setTextSize(16);estimate.setTypeface(null,1);
        estimate.setPadding(dp(16),dp(12),dp(16),dp(12));estimate.setBackground(ripple(getColor(R.color.surface),dp(16)));
        body.addView(estimate,-1,-2);
        LinearLayout area=column();body.addView(area,-1,-2);
        Runnable render=()->{
            area.removeAllViews();LinearLayout parent=body;body=area;
            if(projecting)new Forecast(this,area,a,list("schedule"),new ArrayList<>(verifiedPlan().values()));
            else actualGrades(new ArrayList<>(a));
            body=parent;
        };
        estimate.setOnCheckedChangeListener((v,on)->{
            projecting=on;render.run();
            if(android.animation.ValueAnimator.areAnimatorsEnabled()){
                area.setAlpha(.45f);area.setTranslationY(dp(8));area.animate().alpha(1).translationY(0).setDuration(200).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }
        });render.run();
    }
    private void rankOverview(){
        int rank=data.settings.getInt("official-major-rank",0),total=data.settings.getInt("official-major-total",0);long stamp=data.settings.getLong("official-major-rank-time",0);
        panel(getColor(R.color.surface),()->{
            LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);LinearLayout content=column();line.addView(content,new LinearLayout.LayoutParams(0,-2,1));
            content.addView(label("专业排名",15,MUTED,true));content.addView(label(rank>0&&total>=rank?rank+" / "+total:"— / —",27,INK,true));
            if(stamp>0){String basis=data.settings.getString("official-major-rank-basis",""),term=data.settings.getString("official-major-rank-term",""),stat=data.settings.getString("official-major-rank-stat-time","");content.addView(label(basis.isBlank()?"官方排名 · "+TIME.format(Instant.ofEpochMilli(stamp)):"教务统计 · "+basis+(term.isBlank()?"":" · "+term),12,MUTED,false));if(!stat.isBlank())content.addView(label("统计时间 "+stat,12,MUTED,false));}
            TextView button=touch(rank>0?"刷新排名":"查询排名",14,ACCENT,()->startActivityForResult(new Intent(this,RankActivity.class).putExtra("query",true),95));button.setBackground(ripple(getColor(R.color.tint),dp(20)));button.setPadding(dp(12),dp(8),dp(12),dp(8));line.addView(button,-2,-2);body.addView(line,-1,-2);
        });
    }
    private void actualGrades(List<JSONObject> a){
        space(12);
        if(a.isEmpty()){link("获取成绩","同步教务",()->campusLogin(false));return;}
        TreeSet<String> terms=new TreeSet<>(Comparator.reverseOrder());
        for(JSONObject r:a)terms.add(semester(r.optString("term")));
        List<String> choices=new ArrayList<>();choices.add("全部已同步学期");choices.addAll(terms);
        link(termFilter.isEmpty()?choices.get(0):termFilter,"选择学期",()->DetailActivity.choose(this,"选择学期",90,choices.toArray(new String[0]),null,null));
        
        if(!termFilter.isEmpty())a.removeIf(r->!termFilter.equals(semester(r.optString("term"))));
        panel(getColor(R.color.grade_tint),()->{
            double credits=0,total=0;
            for(JSONObject r:a){
                double c=r.optDouble("credit",0),g=r.optDouble("gpa",-1);
                if(c>0&&g>=0){credits+=c;total+=c*g;}
            }
            note("已同步课程加权绩点");
            text(credits>0?String.format(Locale.ROOT,"%.2f",total/credits):"未提供",32,getColor(R.color.grade_blue),true);
            note(a.size()+" 门课程   ·   计入绩点 "+num(credits)+" 学分");
        });
        for(int i=0;i<a.size();i+=2){
            LinearLayout row=new LinearLayout(this);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(10);body.addView(row,rp);
            for(int j=0;j<2;j++){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(j==1)lp.leftMargin=dp(10);
                if(i+j>=a.size()){row.addView(new View(this),lp);continue;}
                JSONObject r=a.get(i+j);LinearLayout card=column();card.setBackground(ripple(getColor(R.color.surface),dp(22)));
                card.setPadding(dp(12),dp(12),dp(12),dp(12));card.setMinimumHeight(dp(124));row.addView(card,lp);
                TextView title=label(r.optString("name"),15,INK,true);title.setMinLines(2);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);card.addView(title);
                card.addView(label(r.optString("grade","—"),26,getColor(R.color.grade_blue),true));
                card.addView(label(r.optString("credit","—")+" 学分 · "+r.optString("gpa","—")+" 绩点",12,MUTED,false));
                card.addView(label(semester(r.optString("term")),12,MUTED,false));
                card.setOnClickListener(v->DetailActivity.lines(this,r.optString("name"),List.of("正式成绩  "+r.optString("grade","—"),"学分  "+r.optString("credit","—"),"绩点  "+r.optString("gpa","—"),"学期  "+semester(r.optString("term")))));
            }
        }
    }
    private void meter(double value,double goal,int color){
        android.widget.ProgressBar bar=…11675 tokens truncated…cx-onboarding-pending").putBoolean("cx-onboarding-offered",true).apply();
        if(linked(Source.CHAOXING))return;
        new AlertDialog.Builder(this).setTitle("同步学习通数据？")
            .setMessage("同步当前学期的作业与通知。也可以跳过，以后在『我的』→账号管理进行绑定。")
            .setNegativeButton("跳过",null).setPositiveButton("登录学习通",(d,n)->launch(Source.CHAOXING,false,false,null)).show();
    }
    private void heading(String text) {
        TextView heading = label(text, 32, INK, true);
        heading.setAccessibilityHeading(true);
        body.addView(heading);
        space(16);
    }

    private void rule() {
        View line = new View(this);
        line.setBackgroundColor(RULE);
        body.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
        space(16);
    }

    private void action(String name, boolean primary, Runnable onClick) {
        android.widget.Button view = new android.widget.Button(this);
        view.setText(name);
        view.setAllCaps(false);
        view.setTextSize(16);
        view.setTextColor(primary ? getColor(R.color.on_primary) : ACCENT);
        view.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));
        view.setMinimumHeight(dp(52));
        view.setPadding(dp(16), dp(12), dp(16), dp(12));
        view.setStateListAnimator(null);
        view.setElevation(0);
        view.setBackgroundTintList(null);
        view.setBackground(ripple(primary ? getColor(R.color.accent) : getColor(R.color.surface),dp(26)));
        view.setOnClickListener(clicked -> onClick.run());
        LinearLayout.LayoutParams buttonParams=new LinearLayout.LayoutParams(-1,-2);buttonParams.topMargin=dp(6);buttonParams.bottomMargin=dp(2);body.addView(view,buttonParams);
    }

    private RippleDrawable ripple(int fill, int radius) {
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(fill);
        surface.setCornerRadius(radius);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(getColor(R.color.surface));
        mask.setCornerRadius(radius);
        return new RippleDrawable(ColorStateList.valueOf(0x186b5963), surface, mask);
    }

    private void space(int height) {
        body.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private LinearLayout column() {
        LinearLayout result = new LinearLayout(this);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        Chrome.type(view,size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private int dp(int value) {
        int token=switch(value){case 4->R.dimen.gap_4;case 8->R.dimen.gap_8;case 12->R.dimen.gap_12;case 16->R.dimen.gap_16;case 20->R.dimen.gap_20;default->0;};
        if(token!=0)return getResources().getDimensionPixelSize(token);
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class Icon extends android.widget.ImageView {
        Icon(int index,int color){
            super(MainActivity.this);
            setImageResource(new int[]{R.drawable.nav_0,R.drawable.nav_1,R.drawable.nav_2,R.drawable.nav_3,R.drawable.nav_4}[index]);
            setColorFilter(color);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }
}
