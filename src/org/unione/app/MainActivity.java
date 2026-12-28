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
        FrameLayout splash=brandSplash();Chrome.install(this,splash);
        if(saved==null&&android.animation.ValueAnimator.areAnimatorsEnabled()){
            View mark=((LinearLayout)splash.getChildAt(0)).getChildAt(0);
            mark.setScaleX(.91f);mark.setScaleY(.91f);
            mark.animate().scaleX(1f).scaleY(1f).setDuration(300)
                .setInterpolator(new android.view.animation.PathInterpolator(.23f,1f,.32f,1f)).start();
        }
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
        stopNavMotion();greetingQuoteView=null;if(selected!=3||sub!=3)creditsShown=false;
        android.widget.FrameLayout root=new android.widget.FrameLayout(this); root.setClipChildren(false);root.setClipToPadding(selected==4&&sub==2);
        root.setBackgroundColor(PAPER);
        HomeRefreshScroll refreshScroll=selected==0&&!showPastDue?new HomeRefreshScroll():null;
        ScrollView scroll=refreshScroll!=null?refreshScroll:new ScrollView(this);
        scroll.setFillViewport(true);
        if(refreshScroll!=null)root.addView(refreshScroll.indicator,new FrameLayout.LayoutParams(-1,dp(58),Gravity.TOP));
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
        final int targetIndex=selected;
        final int generation=navGeneration;
        NavigationDrag navigation=new NavigationDrag(shell,droplet,generation);
        navigation.setGravity(Gravity.CENTER);navigation.setElevation(dp(3));shell.addView(navigation,new android.widget.FrameLayout.LayoutParams(-1,-1));
        navMotion.retarget(targetIndex);
        if(!android.animation.ValueAnimator.areAnimatorsEnabled())navMotion.snapTo(targetIndex);
        shell.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)->{
            if(generation!=navGeneration||right<=left)return;
            drawNavMotion(droplet,(right-left)/(float)LABELS.length);
            if(!navigation.dragging)animateNav(shell,droplet,targetIndex,generation);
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
            // A single visual transition: content is already present and interactive.
            body.setAlpha(.72f);body.setTranslationY(dp(5));
            body.animate().alpha(1f).translationY(0).setDuration(220)
                .setInterpolator(new android.view.animation.PathInterpolator(.23f,1f,.32f,1f)).start();
            shell.setAlpha(.76f);shell.setTranslationY(dp(6));
            shell.animate().alpha(1f).translationY(0).setDuration(220).start();
            // Brand crossfade does not extend launch or block touches.
            FrameLayout overlay=brandSplash();overlay.setClickable(false);overlay.setFocusable(false);
            overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));overlay.setElevation(dp(32));
            overlay.animate().alpha(0f).setDuration(180).withEndAction(()->root.removeView(overlay)).start();
        }
        Chrome.install(this,root);
        activeScroll=scroll;
        lastMinute=System.currentTimeMillis()/60000;
        addPress(root);

    }

    private final NavMotion navMotion=new NavMotion(LABELS.length);
    private android.animation.ValueAnimator navAnimator;
    private int navGeneration;
    private void stopNavMotion(){navGeneration++;stopNavClock();}
    private void stopNavClock(){
        if(navAnimator!=null){
            android.animation.ValueAnimator clock=navAnimator;
            navAnimator=null;clock.removeAllUpdateListeners();clock.removeAllListeners();clock.cancel();
        }
    }
    private void animateNav(FrameLayout shell,View droplet,int destination,int generation){
        if(generation!=navGeneration||navAnimator!=null||navMotion.settled()||shell.getWidth()<=0)return;
        float cell=shell.getWidth()/(float)LABELS.length;
        if(!android.animation.ValueAnimator.areAnimatorsEnabled()){navMotion.snapTo(destination);drawNavMotion(droplet,cell);return;}
        android.animation.ValueAnimator clock=android.animation.ValueAnimator.ofFloat(0f,NavMotion.MAX_SECONDS);
        navAnimator=clock;clock.setDuration(Math.round(NavMotion.MAX_SECONDS*1000));
        clock.setInterpolator(new android.view.animation.LinearInterpolator());final float[] elapsed={0};
        clock.addUpdateListener(a->{
            if(generation!=navGeneration)return;
            float now=(float)a.getAnimatedValue();
            if(!android.animation.ValueAnimator.areAnimatorsEnabled()||now>=NavMotion.MAX_SECONDS)navMotion.snapTo(destination);
            else navMotion.advance(Math.max(0,now-elapsed[0]));
            elapsed[0]=now;drawNavMotion(droplet,shell.getWidth()/(float)LABELS.length);
        });
        clock.addListener(new android.animation.AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(android.animation.Animator animation){if(navAnimator==clock)navAnimator=null;}
        });clock.start();
    }
    private final class NavigationDrag extends LinearLayout {
        private final FrameLayout shell;private final View lens;private final int generation;
        private final float slop=android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private float downX,downY,start;private boolean dragging,eligible;
        private android.view.VelocityTracker tracker;
        NavigationDrag(FrameLayout shell,View lens,int generation){super(MainActivity.this);this.shell=shell;this.lens=lens;this.generation=generation;}
        private void track(android.view.MotionEvent e){if(tracker==null)tracker=android.view.VelocityTracker.obtain();tracker.addMovement(e);}
        private void recycleTracker(){if(tracker!=null){tracker.recycle();tracker=null;}}
        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e){
            int action=e.getActionMasked();
            if(action==android.view.MotionEvent.ACTION_DOWN){downX=e.getX();downY=e.getY();eligible=true;dragging=false;recycleTracker();track(e);}
            else if(action==android.view.MotionEvent.ACTION_MOVE&&eligible){
                float dx=e.getX()-downX,dy=e.getY()-downY;
                if(Math.abs(dy)>slop&&Math.abs(dy)>Math.abs(dx)){eligible=false;recycleTracker();}
                else if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.15f&&getWidth()>0){
                    stopNavClock();start=navMotion.position();float touched=downX/cell()-.5f;
                    if(Math.abs(touched-start)>.5f)start=touched;
                    dragging=true;track(e);getParent().requestDisallowInterceptTouchEvent(true);moveLens(e.getX());return true;
                }else track(e);
            }else if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL||action==android.view.MotionEvent.ACTION_POINTER_DOWN){eligible=false;recycleTracker();}
            return false;
        }
        private float cell(){return getWidth()/(float)LABELS.length;}
        private void moveLens(float x){if(cell()<=0)return;navMotion.dragTo(start+(x-downX)/cell());drawNavMotion(lens,cell());}
        @Override public boolean onTouchEvent(android.view.MotionEvent e){
            if(!dragging)return super.onTouchEvent(e);
            int action=e.getActionMasked();
            if(action==android.view.MotionEvent.ACTION_MOVE){track(e);moveLens(e.getX());return true;}
            if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL||action==android.view.MotionEvent.ACTION_POINTER_DOWN){
                boolean commit=action==android.view.MotionEvent.ACTION_UP;int dest=selected;
                if(commit&&cell()>0){
                    track(e);moveLens(e.getX());tracker.computeCurrentVelocity(1000);
                    float velocity=Math.max(-7f,Math.min(7f,tracker.getXVelocity()/cell()));
                    dest=Math.max(0,Math.min(LABELS.length-1,Math.round(navMotion.position()+velocity*.08f)));
                    navMotion.releaseTo(dest,android.animation.ValueAnimator.areAnimatorsEnabled()?velocity:0f);
                }else navMotion.releaseTo(dest,0f);
                recycleTracker();dragging=eligible=false;getParent().requestDisallowInterceptTouchEvent(false);
                if(commit&&dest!=selected){performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);select(dest);}
                else animateNav(shell,lens,dest,generation);
                return true;
            }
            return true;
        }
        @Override protected void onDetachedFromWindow(){recycleTracker();super.onDetachedFromWindow();}
    }
    private void drawNavMotion(View droplet,float cell){
        droplet.setTranslationX(navMotion.position()*cell);
        float stretch=navMotion.stretch();
        droplet.setScaleX(1f+stretch);droplet.setScaleY(1f-stretch*.28f);
    }
    private final class HomeRefreshScroll extends ScrollView {
        private final LinearLayout indicator;
        private final FoxPanel.Runner fox;
        private final TextView hint;
        private final float slop=android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private float downX,downY,base;
        private boolean eligible,dragging,consuming;
        private android.animation.ValueAnimator settling;
        private static final int REFRESH_ACTION=0x01020001;
        HomeRefreshScroll(){
            super(MainActivity.this);setOverScrollMode(View.OVER_SCROLL_NEVER);
            indicator=new LinearLayout(MainActivity.this);indicator.setGravity(Gravity.CENTER);indicator.setVisibility(View.INVISIBLE);
            indicator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            fox=new FoxPanel.Runner(MainActivity.this);fox.setRunning(false);indicator.addView(fox,dp(54),dp(34));
            hint=label("\u4e0b\u62c9\u5237\u65b0",12,MUTED,false);indicator.addView(hint,-2,-2);
        }
        private boolean canRefresh(){return selected==0&&!showPastDue&&data!=null&&!quickSuspended&&!quickRefreshing&&refreshQueue.isEmpty()&&!CampusOwnerGate.blocked(MainActivity.this);}
        private float pulled(){return getChildCount()==0?0:getChildAt(0).getTranslationY();}
        private void position(float pixels){
            if(getChildCount()==0)return;
            float limit=dp(90),y=Math.max(0,Math.min(limit,pixels));
            getChildAt(0).setTranslationY(y);
            indicator.setTranslationY(Math.min(0,y-dp(58)));
            indicator.setAlpha(Math.min(1,y/dp(44)));
            indicator.setVisibility(y>0?View.VISIBLE:View.INVISIBLE);
            String text=y>=dp(58)?"\u677e\u624b\u5237\u65b0":"\u4e0b\u62c9\u5237\u65b0";if(!text.contentEquals(hint.getText()))hint.setText(text);
        }
        private void stopSettle(){if(settling!=null){settling.removeAllUpdateListeners();settling.removeAllListeners();settling.cancel();settling=null;}}
        private void settle(boolean fire){
            stopSettle();boolean refresh=fire&&canRefresh();fox.setRunning(refresh);
            float from=pulled();
            if(from>0&&android.animation.ValueAnimator.areAnimatorsEnabled()){
                android.animation.ValueAnimator a=android.animation.ValueAnimator.ofFloat(from,0);settling=a;
                a.setDuration(190);a.setInterpolator(new android.view.animation.PathInterpolator(.23f,1f,.32f,1f));
                a.addUpdateListener(v->position((float)v.getAnimatedValue()));
                a.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator v){if(settling==a){settling=null;fox.setRunning(false);position(0);}}});a.start();
            }else{fox.setRunning(false);position(0);}
            if(refresh){performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);refreshAll();}
        }
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){
            int action=event.getActionMasked();
            if(action==android.view.MotionEvent.ACTION_DOWN){
                base=pulled();stopSettle();fox.setRunning(false);downX=event.getX();downY=event.getY();
                eligible=!canScrollVertically(-1)&&canRefresh();dragging=false;consuming=false;
                if(!eligible&&base>0)settle(false);
            }else if(action==android.view.MotionEvent.ACTION_POINTER_DOWN){
                eligible=false;if(dragging){dragging=false;settle(false);}if(consuming)return true;
            }else if(action==android.view.MotionEvent.ACTION_MOVE&&eligible){
                float dx=event.getX()-downX,dy=event.getY()-downY;
                if(!dragging){
                    if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)||dy< -slop){eligible=false;if(base>0)settle(false);}
                    else if(dy>slop&&dy>Math.abs(dx)*1.2f){
                        dragging=true;consuming=true;
                        android.view.MotionEvent cancel=android.view.MotionEvent.obtain(event);cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                    }
                }
                if(dragging){
                    float distance=base+Math.max(0,dy-slop)*.6f+Math.min(0,dy);
                    float threshold=dp(58);if(distance>threshold)distance=threshold+(distance-threshold)*.3f;
                    position(distance);return true;
                }
                if(consuming)return true;
            }else if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL){
                boolean handled=consuming;
                if(dragging||base>0)settle(dragging&&action==android.view.MotionEvent.ACTION_UP&&pulled()>=dp(58));
                dragging=eligible=consuming=false;if(handled)return true;
            }
            if(consuming)return true;
            boolean handled=super.dispatchTouchEvent(event);return handled||action==android.view.MotionEvent.ACTION_DOWN&&eligible;
        }
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);
            if(canRefresh())info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(REFRESH_ACTION,"\u5237\u65b0\u4efb\u52a1"));
        }
        @Override public boolean performAccessibilityAction(int action,Bundle args){
            if(action==REFRESH_ACTION&&canRefresh()){refreshAll();return true;}return super.performAccessibilityAction(action,args);
        }
        @Override protected void onDetachedFromWindow(){stopSettle();fox.setRunning(false);position(0);super.onDetachedFromWindow();}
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
        SensitiveValue.show(cardAmountView,"balance",card.isBlank()?"—":card+" 元",!card.isBlank());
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
        SensitiveValue.show(spendingSummaryView,"spending",rows==null?"—":(s.optBoolean("monthComplete",false)?"本月消费 ":"本月近期消费小计 ")+(total.isBlank()?"查看明细":total+" 元"),rows!=null&&!total.isBlank());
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
        SensitiveValue.show(dormLightingView,"dorm-lighting",time>0?meter(d,"lighting",true,d.optBoolean("lightingAvailable")):"—",time>0&&d.optBoolean("lightingAvailable")&&(!d.optString("lightingMoney").isBlank()||!d.optString("lightingKwh").isBlank()));
        SensitiveValue.show(dormAirView,"dorm-air",hasAir?meter(d,"air",true,d.optBoolean("airAvailable")):"",hasAir&&d.optBoolean("airAvailable")&&(!d.optString("airMoney").isBlank()||!d.optString("airKwh").isBlank()));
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
        boolean signedIn=linked(Source.USST);
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));row.setPadding(dp(16),dp(6),dp(12),dp(6));
        row.setBackground(ripple(getColor(R.color.surface),getResources().getDimensionPixelSize(R.dimen.card_radius)));
        row.setElevation(dp(1));row.setFocusable(true);
        LinearLayout title=column();title.addView(label("\u8fdb\u884c\u4e2d\u7684\u7b7e\u5230",16,INK,true));
        String caption=!signedIn?"\u6821\u56ed\u8ba4\u8bc1":attendanceBusy&&attendanceCount<0?"\u67e5\u8be2\u4e2d":attendanceFailed?"\u7b7e\u5230\u72b6\u6001\u672a\u80fd\u8bfb\u53d6":attendanceCount>0?attendanceCount+" \u4e2a\u6d3b\u52a8":"";
        if(attendanceCount>0&&!attendanceFailed&&!attendanceTitle.isBlank()){
            TextView activity=label(attendanceTitle,13,MUTED,false);activity.setMaxLines(1);activity.setEllipsize(TextUtils.TruncateAt.END);title.addView(activity);
        }
        row.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        if(!caption.isEmpty()){
            TextView status=label(caption,12,attendanceCount>0&&!attendanceFailed?ACCENT:MUTED,false);status.setMaxWidth(dp(130));status.setGravity(Gravity.END);row.addView(status,-2,-2);
        }
        TextView arrow=label("\u203a",24,MUTED,false);arrow.setGravity(Gravity.CENTER);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow,dp(22),-2);
        if(attendanceVerified>0&&!attendanceFailed)row.setContentDescription("\u8fdb\u884c\u4e2d\u7684\u7b7e\u5230 "+caption+" "+attendanceTitle+" \u66f4\u65b0\u4e8e "+java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(AcademicTerm.SHANGHAI).format(Instant.ofEpochMilli(attendanceVerified)));
        row.setOnClickListener(v->{if(signedIn)startActivity(new Intent(this,AttendanceActivity.class));else open(4,1);});
        body.addView(row,-1,-2);space(12);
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
        boolean allKnown=linked&&Arrays.stream(Source.values()).filter(this::linked).allMatch(source->data.sync.get(source).outcome()==Outcome.COMPLETE);
        boolean allTasksDone=allKnown&&rows.stream().filter(entry->!entry.getValue().notice()).allMatch(entry->entry.getValue().submission()==Submission.SUBMITTED);
        boolean allDone=allTasksDone&&!quickRefreshing&&quickFailed==0;
        if(!allTasksDone)restFoxPlayed=false;
        homeModules();
        if(showNotices)link("全校公告搜索","查找",()->startActivity(new Intent(this,CampusAnnouncementActivity.class)));
        if(!linked)action("连接平台",true,()->open(4,1));
        if (rows.isEmpty()) {
            space(20);
            TextView title = label(confirmedEmpty ? "暂无作业与通知"
                    : anyAttempt ? "暂时没有可查看的数据" : "连接平台后查看任务", 21, INK, true);
            title.setGravity(Gravity.CENTER);
            body.addView(title, new LinearLayout.LayoutParams(-1,-2));
            if(allDone&&!showNotices)addRestFox();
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
        if(allDone&&!showNotices)addRestFox();
    }
    private boolean restFoxPlayed;
    private void addRestFox(){
        int hour=LocalTime.now(AcademicTerm.SHANGHAI).getHour();boolean sleeping=hour>=23||hour<6;
        FoxPanel.Resting fox=new FoxPanel.Resting(this,sleeping,!restFoxPlayed);restFoxPlayed=true;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(82),dp(45));lp.gravity=Gravity.CENTER_HORIZONTAL;body.addView(fox,lp);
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
    private TextView touch(String title,int size,int color,Runnable click){return cardTouch(title,size,color,x->click.run());}
    private TextView cardTouch(String title,int size,int color,View.OnClickListener click){
        TextView v=label(title,size,color,true);v.setGravity(Gravity.CENTER);
        v.setMinimumHeight(dp(44));v.setFocusable(true);
        v.setBackground(ripple(Color.TRANSPARENT,dp(12)));v.setOnClickListener(click);return v;
    }
    private void link(String title,String detail,Runnable click){cardLink(title,detail,x->click.run());}
    private void cardLink(String title,String detail,View.OnClickListener click){
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(56));row.setPadding(dp(16),dp(8),dp(16),dp(8));
        row.setBackground(ripple(getColor(R.color.surface),dp(20)));row.setOnClickListener(click);row.setFocusable(true);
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
    private float weekEntryOffset;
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
    private void daySheet(View from,LocalDate d,boolean all){
        List<String> lines=new ArrayList<>();
        for(JSONObject r:scheduled(courseTerm(),d,all))lines.add(r.optString("name")+"\n"+slot(r).time()+"  ·  "+room(r)+"\n"+weekly(r));
        DetailActivity.linesFrom(this,from,(all?"":d.format(DateTimeFormatter.ofPattern("M月d日  ")))+"周"+"一二三四五六日".charAt(d.getDayOfWeek().getValue()-1)+"课表",lines);
    }
    private JSONObject scheduleState(AcademicTerm term){
        JSONObject states=records.optJSONObject("schedule-states");
        JSONObject state=states==null?null:states.optJSONObject(term.key());return state==null?new JSONObject():state;
    }
    private void chooseScheduleTerm(){
        AcademicTerm current=TeachingCalendar.termFor(today());
        Set<AcademicTerm> candidates=new HashSet<>(ScheduleTermCache.availableTerms(current,records));candidates.add(courseTerm());
        List<AcademicTerm> terms=new ArrayList<>(candidates);terms.sort(Comparator.comparingInt(AcademicTerm::year).thenComparingInt(AcademicTerm::semester).reversed());
        String[] options=new String[terms.size()];for(int i=0;i<options.length;i++){AcademicTerm term=terms.get(i);options[i]=term.label()+(term.equals(current)?" · 当前":term.equals(TeachingCalendar.next(current))?" · 下学期":"");}
        new AssignmentChrome.Dialog(this).setTitle("切换学期").setSingleChoiceItems(options,terms.indexOf(courseTerm()),(dialog,index)->{
            dialog.dismiss();scheduleTerm=terms.get(index);courseWeek=0;show();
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
                cardLink(title,"课程详情",v->CardActivity.launch(this,v,new Intent(this,detail).putExtra("courseUrl",url).putExtra("courseName",title).putExtra("term",AcademicTerm.now().key()),-1));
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
            TextView number=label(""+i,13,INK,true);number.setGravity(Gravity.CENTER);cell.addView(number);TextView time=label(new Agenda.Slot(i,i).time().replace("–","\n～"),10,MUTED,false);
            time.setGravity(Gravity.CENTER);time.setMaxLines(2);time.setIncludeFontPadding(false);
            time.setAutoSizeTextTypeUniformWithConfiguration(8,11,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
            cell.addView(time,-1,dp(30));times.addView(cell,-1,height);
        }
        for(int i=0;i<days;i++){
            LocalDate d=mon.plusDays(i);
            LinearLayout col=column();
            grid.addView(col,new LinearLayout.LayoutParams(0,-2,1));
            boolean current=!all&&today().equals(d);
            if(current)col.setBackground(ripple(getColor(R.color.calendar_active),dp(12)));
            TextView date=cardTouch("周"+"一二三四五六日".charAt(i)+(all?"":"\n"+d.format(DateTimeFormatter.ofPattern("M/d"))),12,current?ACCENT:INK,x->daySheet(x,d,all));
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
                TextView v=cardTouch(display,12,INK,x->daySheet(x,d,all));
                v.setContentDescription(display+"  "+weekly(r));
                v.setOnLongClickListener(anchor->CardQuickActions.show(this,anchor,name,display+"  "+weekly(r),v::performClick));
                v.setPadding(dp(2),dp(4),dp(2),dp(4));
                v.setBackground(ripple(courseColor(name),dp(8)));
                v.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
                v.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,(end-cursor+1)*height-dp(2));
                lp.setMargins(dp(1),dp(1),dp(1),dp(1));col.addView(v,lp);cursor=end+1;
            }
        }
        if (!all && bounds != null) {
            WeekSwipeLayout pager=new WeekSwipeLayout(this,week>1,week<bounds.weeks(),(step,offset)->{
                int oldY=activeScroll==null?0:activeScroll.getScrollY();
                courseWeek=bounds.clamp(week+step);weekEntryOffset=offset;show();
                ScrollView nextScroll=activeScroll;if(nextScroll!=null)nextScroll.post(()->nextScroll.scrollTo(0,oldY));
            });
            pager.addView(grid,new FrameLayout.LayoutParams(-1,-2));
            body.addView(pager,new LinearLayout.LayoutParams(-1,-2));
            if(weekEntryOffset!=0){float offset=weekEntryOffset;weekEntryOffset=0;pager.enter(offset);}
        } else {weekEntryOffset=0;body.addView(grid,new LinearLayout.LayoutParams(-1,-2));}
        space(12);link("课程表设置",weekLabel(),()->open(4,2));
    }
    private Instant exam(JSONObject r){return ExamTime.read(r.optString("time"));}
    private List<JSONObject> exams(){
        List<JSONObject> a=list("exams");a.removeIf(r->{AcademicTerm t=Forecast.term(r);Instant time=exam(r);if(t==null&&time!=null)t=AcademicTerm.at(time.atZone(AcademicTerm.SHANGHAI).toLocalDate());return time==null||!AcademicTerm.now().equals(t);});a.sort(Comparator.comparing(this::exam,Comparator.nullsLast(Comparator.naturalOrder())));return a;
    }
    private LocalDate date(JSONObject r){return exam(r).atZone(AcademicTerm.SHANGHAI).toLocalDate();}
    private void homeModules(){
        List<HomeLayout.Module> modules=HomeLayout.order(data.settings);
        boolean status=false;
        for(HomeLayout.Module module:modules){
            if(module==HomeLayout.Module.ATTENDANCE&&!status){homeTaskStatus();status=true;}
            if(HomeLayout.hidden(data.settings,module))continue;
            switch(module){case COURSES->homeSchedule();case EXAMS->homeExams();case ATTENDANCE->attendancePanel();}
        }
        if(!status)homeTaskStatus();
    }
    private void homeSchedule(){
        LocalDate d=today();
        LocalTime clock=LocalTime.now(AcademicTerm.SHANGHAI);
        int minute=clock.getHour()*60+clock.getMinute();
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
    }
    private void homeExams(){
        Instant now=Instant.now();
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
    }
    private void homeTaskStatus(){
        if(quickRefreshing){
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(new FoxPanel.Runner(this),new LinearLayout.LayoutParams(dp(44),dp(25)));
            row.addView(label("\u6b63\u5728\u66f4\u65b0 "+quickFinished+"/"+quickTotal,13,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));body.addView(row);
        }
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
        Switch estimate=new JellySwitch(this,"grades:estimate");estimate.setText("预估加权绩点");estimate.setTextColor(INK);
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
            content.addView(label("专业排名",15,MUTED,true));TextView rankValue=label("",27,INK,true);SensitiveValue.show(rankValue,"rank",rank>0&&total>=rank?rank+" / "+total:"— / —",rank>0&&total>=rank);content.addView(rankValue);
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
        
        List<JSONObject> counted=GradeAttempts.effective(a);
        if(!termFilter.isEmpty()){
            a.removeIf(r->!termFilter.equals(semester(r.optString("term"))));
            counted.removeIf(r->!termFilter.equals(semester(r.optString("term"))));
        }
        List<JSONObject> shown=termFilter.isEmpty()?counted:a;
        panel(getColor(R.color.grade_tint),()->{
            double credits=0,total=0;
            for(JSONObject r:counted){
                double c=r.optDouble("credit",0),g=GradeAttempts.effectivePoints(r);
                if(c>0&&g>=0){credits+=c;total+=c*g;}
            }
            note("已同步课程加权绩点");
            TextView gpaValue=label("",32,getColor(R.color.grade_blue),true);SensitiveValue.show(gpaValue,"gpa",credits>0?String.format(Locale.ROOT,"%.2f",total/credits):"未提供",credits>0);body.addView(gpaValue);
            note(shown.size()+" 门课程   ·   计入绩点 "+num(credits)+" 学分");
            if(counted.size()<a.size())note("已通过补考的原挂科记录不重复计入绩点。");
        });
        for(int i=0;i<shown.size();i+=2){
            LinearLayout row=new LinearLayout(this);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=dp(10);body.addView(row,rp);
            for(int j=0;j<2;j++){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(j==1)lp.leftMargin=dp(10);
                if(i+j>=shown.size()){row.addView(new View(this),lp);continue;}
                JSONObject r=shown.get(i+j);LinearLayout card=column();card.setBackground(ripple(getColor(R.color.surface),dp(22)));
                card.setPadding(dp(12),dp(12),dp(12),dp(12));card.setMinimumHeight(dp(124));row.addView(card,lp);
                TextView title=label(r.optString("name"),15,INK,true);title.setMinLines(2);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);card.addView(title);
                card.addView(label(r.optString("grade","—"),26,getColor(R.color.grade_blue),true));
                card.addView(label(r.optString("credit","—")+" 学分 · "+(r.has("effectiveGpa")?num(GradeAttempts.effectivePoints(r))+" 绩点(换算)":r.optString("gpa","—")+" 绩点"),12,MUTED,false));
                card.addView(label(semester(r.optString("term")),12,MUTED,false));
                card.setOnClickListener(v->DetailActivity.linesFrom(this,v,r.optString("name"),List.of("正式成绩  "+r.optString("grade","—"),"学分  "+r.optString("credit","—"),"绩点  "+(r.has("effectiveGpa")?num(GradeAttempts.effectivePoints(r))+" (换算)":r.optString("gpa","—")),"学期  "+semester(r.optString("term")))));
            }
        }
    }
    private void meter(double value,double goal,int color){
        android.widget.ProgressBar bar=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);bar.setProgress(goal>0?(int)Math.round(value*1000/goal):0);
        bar.setProgressTintList(ColorStateList.valueOf(color));bar.setProgressBackgroundTintList(ColorStateList.valueOf(getColor(R.color.rule)));
        body.addView(bar,new LinearLayout.LayoutParams(-1,dp(16)));
    }
    private record Studying(double total,Map<String,Double> perModule,int unknown,boolean hasSchedule,Set<String> activeNames,List<JSONObject> catalogueRows){
        double forTitles(Set<String> titles){double v=0;for(String title:titles)v+=perModule.getOrDefault(title,0d);return v;}
    }
    private Studying studyingCredits(){
        Map<String,JSONObject> active=new LinkedHashMap<>();
        Set<String> published=new HashSet<>(),ambiguous=new HashSet<>();
        for(JSONObject row:list("schedule"))if(AcademicTerm.now().equals(Forecast.term(row))&&!row.optString("name").isBlank()){
            String key=RegistrarPlanDirect.courseKey(row);
            JSONObject old=active.putIfAbsent(key,row);
            if(old!=null&&!RegistrarPlanDirect.matches(row,old))ambiguous.add(key);
        }
        for(JSONObject row:list("grades"))if(AcademicTerm.now().equals(Forecast.term(row))&&ForecastPolicy.reported(row.optString("grade"),row.optDouble("gpa",-1),row.optString("studyStatus")))published.add(RegistrarPlanDirect.courseKey(row));
        Map<String,Double> byModule=new HashMap<>();double total=0;int unknown=0;Set<String> matched=new HashSet<>();
        Map<String,JSONObject> verified=verifiedPlan();List<JSONObject> catalogueRows=new ArrayList<>();
        boolean verifiedDetails=records.optBoolean("planVerified")&&!records.optBoolean("planTreePartial");
        boolean completeSchedule="complete".equals(scheduleState(AcademicTerm.now()).optString("state"));
        for(var entry:active.entrySet()){
            String key=entry.getKey();
            if(published.contains(key))continue;
            JSONObject r=verified.get(key);
            if(ambiguous.contains(key)){unknown++;continue;}
            if(!RegistrarPlanDirect.matches(entry.getValue(),r)){
                // Only the documented 2-credit general-catalogue course may
                // be projected from the actual schedule when the plan has no
                // concrete matching row. Never override a contradictory row.
                if(r!=null||!verifiedDetails||!completeSchedule||list("plan").stream().anyMatch(x->key.equals(RegistrarPlanDirect.courseKey(x))||entry.getValue().optString("name").trim().equals(x.optString("name").trim()))){unknown++;continue;}
                try{r=RegistrarPlanDirect.catalogueStudy(entry.getValue(),list("modules"),AcademicTerm.now());}
                catch(org.json.JSONException impossible){r=null;}
                if(r==null){unknown++;continue;}
                catalogueRows.add(r);
            }
            double credit=r.optDouble("credit");String module=RegistrarPlanDirect.moduleKey(r);
            if(!Double.isFinite(credit)||credit<0||credit>30||module.isBlank()){unknown++;continue;}
            matched.add(key);total+=credit;byModule.merge(module,credit,Double::sum);
        }
        // One unrecognized course must not erase all independently matched credits.
        boolean known=!active.isEmpty()&&verifiedDetails&&completeSchedule;
        return new Studying(known?total:0,known?byModule:Map.of(),unknown,known,matched,known?catalogueRows:List.of());
    }
    private Map<String,JSONObject> verifiedPlan(){
        return records.optBoolean("planVerified")&&!records.optBoolean("planTreePartial")?RegistrarPlanDirect.coursesByCode(list("plan")):Map.of();
    }
    private boolean creditsShown,animateCreditBars;
    private void creditMeter(double earned,double inStudy,double goal,int color){
        View bar=new View(this){
            final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
            final boolean reveal=animateCreditBars&&goal>0;
            float fraction=reveal?0:1;
            android.animation.ValueAnimator animator;
            @Override protected void onAttachedToWindow(){super.onAttachedToWindow();if(reveal&&DetailMotion.enabled()){animator=DetailMotion.animate(0,1,350,a->{fraction=(float)a.getAnimatedValue();invalidate();});}else {fraction=1;invalidate();}}
            @Override protected void onDetachedFromWindow(){if(animator!=null){animator.cancel();animator=null;}fraction=1;super.onDetachedFromWindow();}
            @Override protected void onDraw(Canvas c){
                float w=getWidth(),h=getHeight(),radius=h/2f;
                pen.setColor(getColor(R.color.rule));c.drawRoundRect(0,0,w,h,radius,radius,pen);
                if(goal<=0)return;
                float a=(float)Math.max(0,Math.min(1,earned/goal))*w*fraction,b=(float)Math.max(0,Math.min(1,(earned+inStudy)/goal))*w*fraction;
                Path clip=new Path();clip.addRoundRect(0,0,w,h,radius,radius,Path.Direction.CW);c.save();c.clipPath(clip);
                pen.setColor(Color.argb(92,Color.red(color),Color.green(color),Color.blue(color)));c.drawRect(0,0,b,h,pen);
                pen.setColor(color);c.drawRect(0,0,a,h,pen);c.restore();
            }
        };bar.setContentDescription("深色已获学分，浅色在修学分");body.addView(bar,new LinearLayout.LayoutParams(-1,dp(12)));
    }
    private void credits(){
        List<JSONObject> a=list("modules");
        if(a.isEmpty()){note("需要从教务系统更新模块学分。");link("同步培养计划","校园认证",()->campusLogin(false));return;}
        animateCreditBars=!creditsShown;creditsShown=true;
        Map<String,String> labels=RegistrarPlanDirect.moduleLabels(a);
        if(records.optBoolean("planTreePartial")){
            JSONObject preview=records.optJSONObject("plan-preview");
            note(preview==null?"仅显示可核实的模块，培养计划尚未完整读取。":"本次模块未读全，以下保留上次的培养计划。");
            if(preview!=null)link("本次读到的模块","仅供核对",()->{
                List<String> lines=new ArrayList<>();
                JSONArray modules=preview.optJSONArray("modules");
                if(modules!=null)for(int i=0;i<modules.length();i++){
                    JSONObject m=modules.optJSONObject(i);
                    if(m!=null)lines.add("　".repeat(Math.max(0,Math.min(16,m.optInt("depth")-1)))+m.optString("title")+" · 已获 "+DetailActivity.number(m,"earned")+" / 要求 "+DetailActivity.number(m,"required"));
                }
                DetailActivity.lines(this,"部分模块 · 未计入总数",lines);
            });
            link("重新同步培养计划","校园认证",()->campusLogin(false,true));
        }else if(!records.optBoolean("planVerified")&&!list("plan").isEmpty()){
            note("课程明细尚未完整核实，暂不计入在修学分。");
            link("重新加载培养计划明细","校园认证",()->campusLogin(false,true));
        }
        int base=a.stream().mapToInt(r->r.optInt("depth")).min().getAsInt();Studying studying=studyingCredits();
        panel(getColor(R.color.mint),()->{
            JSONObject root=records.optJSONObject("planRoot");
            if(root!=null&&root.has("left")){
                double have=root.optDouble("earned"),goal=root.optDouble("required");
                note("已获 + 本学期在修 / 教务总要求");
                text(num(have)+" + "+(studying.hasSchedule()?num(studying.total()):"—")+" / "+num(goal),29,getColor(R.color.secondary),true);
                creditMeter(have,studying.total(),goal,getColor(R.color.secondary));
                note("深色 已获学分   ·   浅色 在修学分");
                text("总学分缺口 "+DetailActivity.number(root,"left")+" 学分",15,INK,true);
                note("毕业还需满足各项要求，以教务认定为准。");
            }else note("教务总要求尚未核实，请同步培养计划。");
            if(studying.unknown()>0)note("以上仅统计已匹配学分，"+studying.unknown()+" 门在修课程待核实");
        });
        tabs(new String[]{"全部模块","只看未修满"},gaps?1:0,n->{gaps=n==1;show();});
        int[] colors={getColor(R.color.module_blue),getColor(R.color.module_violet),getColor(R.color.secondary),getColor(R.color.exam_mark)};
        int count=0;
        for(int i=0;i<a.size();i++){
            JSONObject r=a.get(i);if(r.optInt("depth")!=base||gaps&&RegistrarPlanDirect.moduleSatisfied(r,a))continue;
            int j=i+1;while(j<a.size()&&a.get(j).optInt("depth")>base)j++;
            List<JSONObject> children=a.subList(i+1,j);
            int color=colors[count++%4];
            Set<String> titles=new HashSet<>();titles.add(RegistrarPlanDirect.moduleKey(r));for(JSONObject child:children)titles.add(RegistrarPlanDirect.moduleKey(child));
            double inStudy=studying.forTitles(titles);
            panel(getColor(R.color.surface),()->{
                text(labels.get(RegistrarPlanDirect.moduleKey(r))+"   ›",17,INK,true);
                if(r.has("left"))creditMeter(r.optDouble("earned"),inStudy,r.optDouble("required"),color);
                text(DetailActivity.number(r,"earned")+" + "+(studying.hasSchedule()?num(inStudy):"—")+" / "+DetailActivity.number(r,"required")+" 学分",15,color,true);
                note(RegistrarPlanDirect.status(r,RegistrarPlanDirect.moduleSatisfied(r,a)));
                body.setOnClickListener(v->{
                    try{
                        if(list("plan").isEmpty()){campusLogin(false,true);return;}
                        JSONObject detail=new JSONObject();
                        JSONArray plan=new JSONArray();
                        for(JSONObject course:list("plan"))if(titles.contains(RegistrarPlanDirect.moduleKey(course)))plan.put(course);
                        for(JSONObject course:studying.catalogueRows())if(titles.contains(RegistrarPlanDirect.moduleKey(course)))plan.put(course);
                        detail.put("moduleLabels",new JSONObject(labels)).put("top",r).put("children",new JSONArray(children)).put("plan",plan)
                          .put("active",new JSONArray(studying.activeNames()))
                          .put("detailsVerified",records.optBoolean("planVerified")&&!records.optBoolean("planTreePartial")).put("studyingKnown",studying.hasSchedule())
                          .put("studyingByModule",new JSONObject(studying.perModule()));
                        DetailActivity.open(this,labels.get(RegistrarPlanDirect.moduleKey(r)),"module",detail);
                    }catch(org.json.JSONException e){Operations.message(this,"读取模块失败，请重新同步");}
                });
            });
        }
        if(count==0)note(records.optBoolean("planTreePartial")?"未读全，无法判断所有模块是否修满。":"未发现有缺口的模块");
        note("在修学分尚未获得；模块上限和正式认定以教务为准。");
        space(12);
        link("培养计划课程",list("plan").isEmpty()?"加载明细":"按模块查看",()->{
            if(list("plan").isEmpty()){campusLogin(false,true);return;}
            Map<String,List<String>> courses=new TreeMap<>();
            for(JSONObject row:list("plan")){
                String group=RegistrarPlanDirect.moduleKey(row);
                if(group.isBlank())group=row.optString("requirement");
                courses.computeIfAbsent(group,x->new ArrayList<>()).add(row.optString("name")+" · "+row.optString("credit")+" 学分");
            }
            List<String> details=new ArrayList<>();
            courses.forEach((name,items)->details.add(labels.getOrDefault(name,name)+"\n"+String.join("\n",items)));
            DetailActivity.lines(this,"培养计划课程",details);
        });
    }
    private void illustratedTitle(String title,int size,FeatureArt.Kind kind){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label(title,size,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        row.addView(new FeatureArt(this,kind,56),new LinearLayout.LayoutParams(dp(56),dp(56)));
        body.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private void life(){
        heading("生活");
        panel(getColor(R.color.surface),()->{
            illustratedTitle("校园一卡通",18,FeatureArt.Kind.CARD);
            cardAmountView=label("",28,INK,true);body.addView(cardAmountView);cardUpdatedView=label("",14,MUTED,false);body.addView(cardUpdatedView);renderCardBalance();
            action("校园卡充值",false,()->CampusServiceLinks.showRecharge(this));
            spendingSummaryView=label("",17,INK,true);body.addView(spendingSummaryView);spendingUpdatedView=label("",12,MUTED,false);body.addView(spendingUpdatedView);renderSpending();action("消费明细",false,this::spendingDetails);
        });
        panel(getColor(R.color.surface),()->{
            illustratedTitle("宿舍电费",18,FeatureArt.Kind.DORM);
            dormLightingGroup=column();dormLightingTitle=label("剩余电量 · 剩余电费",14,MUTED,true);dormLightingGroup.addView(dormLightingTitle);dormLightingView=label("",22,INK,true);dormLightingGroup.addView(dormLightingView);body.addView(dormLightingGroup);
            dormAirGroup=column();dormAirGroup.setPadding(0,dp(12),0,0);dormAirGroup.addView(label("空调",14,MUTED,true));dormAirView=label("",20,INK,true);dormAirGroup.addView(dormAirView);dormAirGroup.setVisibility(View.GONE);body.addView(dormAirGroup);
            dormStampView=label("",12,MUTED,false);body.addView(dormStampView);renderDorm();
        });
        panel(getColor(R.color.surface),()->{
            illustratedTitle("校园生活指南",18,FeatureArt.Kind.CARD);
            link("食堂导览","查看",()->CampusLifeInfo.showDining(this));
            link("空教室查询","查看",()->startActivity(new Intent(this,ClassroomLibraryActivity.class)));
            link("专用及通宵自习室","查看",()->CampusLifeInfo.showStudy(this));
            link("后勤生活通知","查看",()->CampusLifeInfo.showNotices(this));
            link("全校公告搜索","查找",()->startActivity(new Intent(this,CampusAnnouncementActivity.class)));
        });
        refreshCardOnOpen();refreshDorm();refreshSpending();
    }
    private void togglePastDue() {
        showPastDue = !showPastDue;
        show();
    }

    private ArrayList<String> currentCourseNames(){
        LinkedHashSet<String> names=new LinkedHashSet<>();
        for(JSONObject row:list("schedule"))if(AcademicTerm.now().equals(Forecast.term(row))&&!row.optString("name").isBlank())names.add(row.optString("name").trim());
        return new ArrayList<>(names);
    }
    private ArrayList<String> knownCourseNames(){
        LinkedHashSet<String> names=new LinkedHashSet<>();
        for(String key:new String[]{"schedule","grades","plan"})for(JSONObject row:list(key))if(!row.optString("name").isBlank())names.add(row.optString("name").trim());
        return new ArrayList<>(names);
    }
    private boolean belongsTo(Item item, AcademicTerm term) {
        Set<String> roster=CourseTermMatcher.names(currentCourseNames());
        if(!roster.isEmpty())return roster.contains(CourseTermMatcher.name(item.course()))&&(item.term().isBlank()||item.term().equals(term.key()));
        for(Iterator<String> it=pending().keys();it.hasNext();){String id=it.next();if(item.id().startsWith(id+"/")&&!data.settings.getBoolean(choice(id),true))return false;}
        if (!item.term().isBlank()) return item.term().equals(term.key());
        return term.equals(AcademicTerm.identify(item.course()));
    }

    private boolean pastDue(Item item, Instant now) {
        return !item.notice() && (item.deadline() == null || !item.deadline().isAfter(now));
    }

    private void renderRows(List<Map.Entry<Source, Item>> rows) {
        rows.sort(Comparator.comparing((Map.Entry<Source, Item> entry) ->
                    entry.getValue().submission() == Submission.SUBMITTED)
                .thenComparing(entry -> entry.getValue().deadline(), Comparator.nullsLast(Comparator.naturalOrder())));
        for (Map.Entry<Source, Item> entry : rows) {
            space(16);
            displayItem(entry.getKey(), entry.getValue());
        }
    }

    private void addFilter(LinearLayout filters, String text, boolean notices) {
        TextView filter = label(text, 16, showNotices == notices ? ACCENT : MUTED, showNotices == notices);
        filter.setGravity(Gravity.CENTER);
        filter.setMinimumHeight(dp(48));
        filter.setSelected(showNotices == notices);
        filter.setBackground(ripple(showNotices == notices ? getColor(R.color.surface) : Color.TRANSPARENT, dp(8)));
        filter.setFocusable(true);
        filter.setOnClickListener(view -> {
            if (showNotices != notices) {
                showNotices = notices;
                show();
            }
        });
        filters.addView(filter, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void displayItem(Source source, Item item) {
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16),dp(14),dp(12),dp(14));row.setBackground(ripple(getColor(R.color.surface),dp(24)));
        LinearLayout textColumn=column();row.addView(textColumn,new LinearLayout.LayoutParams(0,-2,1));
        TextView course=label(name(source)+" · "+item.course().replaceFirst("[(]20[0-9]{2}-20[0-9]{2}-[12][)]-.*$",""),13,MUTED,false);
        course.setMaxLines(2);course.setEllipsize(TextUtils.TruncateAt.END);textColumn.addView(course);
        TextView title=label(item.title(),18,INK,true);title.setPadding(0,dp(5),0,dp(5));textColumn.addView(title);
        if(!item.notice()){
            boolean overdue=item.deadline()!=null&&item.deadline().isBefore(Instant.now())&&item.submission()==Submission.NOT_SUBMITTED;
            String deadline=item.deadline()==null?"截止时间未知":(item.deadlineRetained()?"上次截止 ":item.deadlineEstimated()?"约截止 ":"截止 ")+TIME.format(item.deadline());
            textColumn.addView(label(deadline+(overdue?" · 已逾期":""),13,overdue?getColor(R.color.warning):MUTED,false));
            String state=switch(item.submission()){case SUBMITTED->"已提交";case NOT_SUBMITTED->"未提交";case UNKNOWN->"提交状态未知";};
            textColumn.addView(label(state,13,switch(item.submission()){case SUBMITTED->getColor(R.color.secondary);case NOT_SUBMITTED->getColor(overdue?R.color.warning:R.color.exam_mark);case UNKNOWN->MUTED;},false));
        }
        TextView details=touch("详情",14,ACCENT,()->{if(item.readOnly()){DetailActivity.linesFrom(this,row,item.title(),List.of(item.course(),item.deadline()==null?"截止时间未知":(item.deadlineEstimated()?"约截止 ":"截止 ")+TIME.format(item.deadline()),"已读取平台待办；正文及应用内提交入口尚未确认。"));}else if(!item.notice())AssignmentActivity.open(this,row,source,item,source==Source.CHAOXING&&!CourseTermMatcher.names(currentCourseNames()).isEmpty()&&CourseTermMatcher.names(currentCourseNames()).contains(CourseTermMatcher.name(item.course()))&&belongsTo(item,AcademicTerm.now())?AcademicTerm.now().key():"");else DetailActivity.linesFrom(this,row,item.title(),List.of(item.course(),"课程通知 · "+name(source)));});
        details.setContentDescription(item.notice()?"通知详情":"作业详情");details.setPadding(dp(14),0,dp(14),0);details.setBackground(ripple(getColor(R.color.tint),dp(22)));
        LinearLayout.LayoutParams btn=new LinearLayout.LayoutParams(-2,-2);btn.leftMargin=dp(10);row.addView(details,btn);
        row.setOnClickListener(anchor->details.performClick());
        row.setOnLongClickListener(anchor->CardQuickActions.show(this,anchor,item.title(),item.course()+"  "+item.title(),details::performClick));
        body.addView(row,new LinearLayout.LayoutParams(-1,-2));space(10);
    }
    private JSONObject pending(){
        try{return new JSONObject(data.settings.getString("pending-"+AcademicTerm.now().key(),"{}"));}
        catch(JSONException e){return new JSONObject();}
    }
    private String choice(String id){return "cx-choice-"+AcademicTerm.now().key()+"-"+id;}
    private void confirmCourses(){
        JSONObject map=pending();
        ArrayList<String> ids=new ArrayList<>();map.keys().forEachRemaining(ids::add);
        String[] titles=new String[ids.size()];boolean[] current=new boolean[ids.size()];
        for(int i=0;i<titles.length;i++){
            String id=ids.get(i);titles[i]=map.optString(id);current[i]=data.settings.getBoolean(choice(id),false);
        }
        DetailActivity.choose(this,"本学期课程",92,titles,current,ids.toArray(new String[0]));
    }
    private void connections() {
        heading("账号管理");
        rule();
        body.addView(label("上海理工大学", 22, INK, true));
        body.addView(label("教务与一网畅学支持共享校园认证；部分生活服务需要单独授权", 15, MUTED, false));
        space(8);
        if(Operations.enabled("registrar"))action("校园统一认证", true, () -> campusLogin(false));
        space(20);
        for (Source source : new Source[]{Source.USST, Source.CHAOXING}) {
            rule();
            Snapshot snapshot = data.sync.get(source);
            body.addView(label(name(source), 22, INK, true));
            if (source == Source.CHAOXING) body.addView(label(AcademicTerm.now().label(), 14, MUTED, false));
            space(8);
            body.addView(label(summary(snapshot), 15, MUTED, false));
            if (snapshot.lastComplete() != null) {
                body.addView(label("上次完整同步 " + TIME.format(snapshot.lastComplete()), 14, MUTED, false));
            }
            if (snapshot.detail() != null && !snapshot.detail().isBlank()) {
                if (snapshot.outcome() == Outcome.PARTIAL) {
                    space(8);
                    action("查看未更新范围",false,()->DetailActivity.lines(this,"未更新范围",List.of(snapshot.detail())));
                } else {
                    body.addView(label(snapshot.detail(), 14, getColor(R.color.warning), false));
                }
            }
            space(12);
            if(!Operations.enabled(source.name())){note("平台维护中");continue;}
            if (source == Source.CHAOXING) {
                if(currentCourseNames().isEmpty()&&pending().length()>0)link("确认本学期课程","未标学期 "+pending().length()+" 门",this::confirmCourses);
                String portalAction = snapshot.outcome() == Outcome.SIGN_IN_REQUIRED ? "重新登录"
                    : linked(source) ? "重新连接学习通" : "连接" + name(source);
                action(portalAction, false, () -> launch(source, false, false, null));
            }
            if(source==Source.USST&&snapshot.outcome()==Outcome.SIGN_IN_REQUIRED)action("重新授权一网畅学",false,()->launch(Source.USST,true,false,null));
            if (linked(source)) {
                space(8);
                action("刷新任务", false, () -> launch(source, true, false, null));
            }
            space(24);
        }
    }

    private void settings() {
        heading("设置");
        link("\u9996\u9875\u5e03\u5c40","\u8c03\u6574",()->HomeLayout.edit(this,data.settings));
        ReminderSettings.renderTimetable(this,body,data.settings,start(),()->{courseWeek=0;updateAlarms();show();});
        if(android.os.Build.VERSION.SDK_INT>=33){
            Switch recents=new JellySwitch(this,"settings:recents");recents.setText("\u9690\u85cf\u540e\u53f0\u4efb\u52a1\u9884\u89c8");recents.setTextColor(INK);Chrome.type(recents,16);
            recents.setPadding(0,dp(10),0,dp(10));recents.setChecked(SensitiveValue.hideRecents(this));
            recents.setOnCheckedChangeListener((button,on)->{boolean stored=SensitiveValue.chooseRecents(this,on);if(stored!=on){recents.setChecked(stored);Toast.makeText(this,"\u672a\u80fd\u4fdd\u5b58\u663e\u793a\u8bbe\u7f6e",Toast.LENGTH_SHORT).show();}});
            body.addView(recents);note("\u5728\u591a\u4efb\u52a1\u754c\u9762\u9690\u85cf\u5e94\u7528\u9884\u89c8\uff0c\u4e0d\u5f71\u54cd\u6b63\u5e38\u622a\u56fe\u3002");
        }
        ReminderSettings.render(this,body,data.settings,()->{updateAlarms();show();},()->{if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},87);else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));});
        String version;try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){version="未知";}final String currentVersion=version;
        link("上理一下","版本 "+currentVersion,()->DetailActivity.lines(this,"关于 上理一下",List.of("上理一下 "+currentVersion+"\n上海理工大学非官方校园助手\n应用完全免费，原创代码按 GPL-3.0 开源。校园卡充值和其他官方服务费用依照服务提供方规则。")));
        link("开源仓库","GitHub",()->CampusServiceLinks.openPublicLink(this,"https://github.com/baohuai318-ops/shangli-yixia"));
        if(!getString(R.string.config_url).isEmpty())link("检查更新","",()->Operations.check(this,true));
        link("清理校历和地图缓存","保留登录和学习记录",()->{
            android.webkit.WebView cache=new android.webkit.WebView(this);
            cache.clearCache(true);cache.destroy();
            Toast.makeText(this,"已清理公开页面缓存",Toast.LENGTH_SHORT).show();
        });
        link("隐私政策","查看",()->PrivacyPolicy.show(this));
        if(Telemetry.available(this)){

            Switch stats=new JellySwitch(this,"settings:stats");stats.setText(Telemetry.LABEL);stats.setTextSize(16);stats.setPadding(0,dp(10),0,dp(10));
            stats.setChecked(Telemetry.enabled(this));
            stats.setOnCheckedChangeListener((button,on)->Telemetry.choose(this,on));body.addView(stats);
            note("默认开启，每日匿名统计活跃安装及版本，可随时关闭");
        }
        rule();
        body.addView(label("服务地址", 20, INK, true));
        space(12);
        LinearLayout services = column();
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(getColor(R.color.surface));
        panel.setCornerRadius(dp(16));
        services.setBackground(panel);
        services.setPadding(dp(16), 0, dp(16), 0);
        body.addView(services);
        serviceRow(services, "本科教务系统", "jwgl.usst.edu.cn");
        View divider = new View(this);
        divider.setBackgroundColor(RULE);
        services.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        serviceRow(services, "统一认证", "ids6.usst.edu.cn");
        space(20);
        rule();
        Switch background=new JellySwitch(this,"settings:background");background.setText("后台自动更新");background.setTextSize(16);background.setPadding(0,dp(10),0,dp(10));
        background.setChecked(data.settings.getBoolean("background-auto-update",false));
        background.setOnCheckedChangeListener((button,on)->{
            data.settings.edit().putBoolean("background-update-asked",true).putBoolean("background-auto-update",on).putBoolean(GradeWatchJob.CONFIG,on).apply();if(on&&!Reminders.allowed(this)&&android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},87);updateAlarms();
        });body.addView(background);
        note("每小时检查作业、成绩和校园通知，系统休眠时可能延迟");
        if(data.settings.getBoolean("background-auto-update",false)){
            for(Source source:Source.values()){
                long attempt=data.settings.getLong("background-last-attempt-"+source.name(),0),success=data.settings.getLong("background-last-success-"+source.name(),0);
                if(attempt>0){int total=data.settings.getInt("background-total-courses-"+source.name(),0),ok=data.settings.getInt("background-success-courses-"+source.name(),0);
                    note(name(source)+" · "+(ok==total&&total>0?"检查完成":ok>0?"部分更新":"本次未更新")+" · "+TIME.format(Instant.ofEpochMilli(attempt)));}
            }
            long notice=data.settings.getLong("background-last-notice-success",0);if(notice>0)note("一网畅学通知 · "+TIME.format(Instant.ofEpochMilli(notice)));
            long grade=data.settings.getLong(GradeWatchJob.LAST_ATTEMPT,0);if(grade>0)note(data.settings.getString(GradeWatchJob.STATUS,"成绩检查")+" · "+TIME.format(Instant.ofEpochMilli(grade)));
        }
        space(24);
        rule();
        body.addView(label("本地数据", 22, INK, true));
        space(12);
        action("退出登录并清除数据",false,()->new AlertDialog.Builder(this)
            .setTitle("退出并清除数据？")
            .setMessage("清除 上理一下 内的全部登录会话、课表、作业草稿与本地缓存，不会删除学校服务器上的数据。下次打开需重新登录。")
            .setNegativeButton("取消",null).setPositiveButton("退出并清除",(d,n)->{Telemetry.choose(this,false);
                suspendQuickRefresh();android.app.ActivityManager manager=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
                if(manager==null||!manager.clearApplicationUserData()){quickSuspended=false;Operations.message(this,"未能清除，请在系统设置中重试");}
            }).show());
    }

    private void serviceRow(LinearLayout group, String name, String domain) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(16), 0, dp(16));
        boolean stack = getResources().getConfiguration().screenWidthDp < 370
                || getResources().getConfiguration().fontScale > 1.1f;
        if (stack) row.setOrientation(LinearLayout.VERTICAL);
        row.addView(label(name, 16, INK, false), new LinearLayout.LayoutParams(stack ? -1 : 0, -2, stack ? 0 : 1));
        row.addView(label(domain, 15, MUTED, false));
        group.addView(row);
    }

    private boolean linked(Source source) {
        if(CampusOwnerGate.blocked(this))return false;
        if (source == Source.USST && data.settings.contains("campus-connected"))
            return data.settings.getBoolean("campus-connected", false);
        return data.settings.getBoolean("linked-" + source, false);
    }

    private String name(Source source) {
        return source == Source.USST ? "一网畅学" : "学习通";
    }

    private String summary(Snapshot snapshot) {
        if (snapshot.outcome() == null) return "尚未同步";
        return switch (snapshot.outcome()) {
            case COMPLETE -> "同步完成";
            case PARTIAL -> "部分内容未更新";
            case FAILED -> "同步失败";
            case SIGN_IN_REQUIRED -> "需要重新登录";
        };
    }

    private static final java.util.concurrent.atomic.AtomicLong QUICK_GENERATION=new java.util.concurrent.atomic.AtomicLong();
    private boolean quickRefreshing,quickSuspended,manualRefreshFeedback;private int quickFinished,quickTotal,quickFailed,quickSources;
    private final EnumMap<Source,Integer> quickSourceFailed=new EnumMap<>(Source.class);
    private String stamp(long ms){if(ms<=0)return "未同步";return java.time.format.DateTimeFormatter.ofPattern("M/d HH:mm",Locale.SIMPLIFIED_CHINESE).withZone(AcademicTerm.SHANGHAI).format(Instant.ofEpochMilli(ms));}
    private String taskFreshness(){
        if(data==null)return "";ArrayList<String> parts=new ArrayList<>();
        for(Source source:Source.values())if(linked(source)){long time=data.settings.getLong((showNotices?"notice-last-success-":"work-last-success-")+source.name(),0);
            if(time==0&&data.sync.get(source).lastComplete()!=null)time=data.sync.get(source).lastComplete().toEpochMilli();
            if(!showNotices){long bg=data.settings.getLong("background-last-success-"+source.name(),0);int all=data.settings.getInt("background-total-courses-"+source.name(),0),success=data.settings.getInt("background-success-courses-"+source.name(),0);if(all>0&&success==all)time=Math.max(time,bg);}
            parts.add(name(source)+" "+stamp(time));}
        return String.join("  ·  ",parts);
    }
    private void quickHome(){
        if(CampusOwnerGate.blocked(this)){showOwnerGate();return;}
        if(selected!=0||activeScroll==null||isFinishing()||isDestroyed())return;
        int y=activeScroll.getScrollY();ScrollView page=activeScroll;body.removeAllViews();home();addPress(body);page.post(()->page.scrollTo(0,y));
    }
    private long lastQuickStart;
    private void askAssignmentNotifications(){
        if(data==null||!resumed||!hasWindowFocus()||!linked(Source.USST)&&!linked(Source.CHAOXING)||data.settings.getBoolean("new-assignment-notification-asked",false))return;
        data.settings.edit().putBoolean("new-assignment-notification-asked",true).apply();
        if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},87);
        }
    }
    private void suspendQuickRefresh(){
        stopAttendanceCheck(true);QUICK_GENERATION.incrementAndGet();quickSuspended=true;quickRefreshing=false;manualRefreshFeedback=false;quickSources=quickTotal=quickFinished=quickFailed=0;quickSourceFailed.clear();
        stopService(new Intent(this,SchoolWorkRefreshService.class));stopService(new Intent(this,CxWorkRefreshService.class));
    }
    private static boolean quickGenerationValid(long generation,Source source,android.content.SharedPreferences prefs){
        if(generation!=QUICK_GENERATION.get())return false;
        return source==Source.USST&&prefs.contains("campus-connected")?prefs.getBoolean("campus-connected",false):prefs.getBoolean("linked-"+source,false);
    }
    private boolean quickLive(long generation,Source source){return quickRefreshing&&!quickSuspended&&data!=null&&!isDestroyed()&&!isFinishing()&&quickGenerationValid(generation,source,data.settings);}
    private void autoQuickRefresh(){
        if(!resumed||data==null||quickSuspended||quickRefreshing||!refreshQueue.isEmpty()||System.currentTimeMillis()-lastQuickStart<20_000L)return;
        if(!linked(Source.USST)&&!linked(Source.CHAOXING))return;
        quickRefreshAll(false);
    }
    private void quickRefreshAll(){quickRefreshAll(true);}
    private void quickRefreshAll(boolean manual){
        if(quickSuspended||quickRefreshing||data==null)return;
        EnumMap<Source,JSONArray> plans=new EnumMap<>(Source.class);quickTotal=quickFinished=quickFailed=0;quickSourceFailed.clear();
        for(Source source:Source.values())if(linked(source)&&Operations.enabled(source.name())){
            JSONArray r=data.workRoster(source);if(r.length()>0){plans.put(source,r);quickTotal+=r.length();}
        }
        if(plans.isEmpty()){if(manual)Toast.makeText(this,"请先在账号管理完成首次同步",Toast.LENGTH_SHORT).show();return;}
        manualRefreshFeedback=manual;
        quickRefreshing=true;lastQuickStart=System.currentTimeMillis();quickSources=plans.size();quickHome();
        long generation=QUICK_GENERATION.incrementAndGet();plans.forEach((source,roster)->quickBatch(source,roster,0,generation));
    }
    private boolean showFoxFailure(){
        if(!resumed||selected!=0||activeScroll==null||!(activeScroll.getParent() instanceof FrameLayout parent))return false;
        LinearLayout pill=new LinearLayout(this);pill.setGravity(Gravity.CENTER_VERTICAL);pill.setPadding(dp(9),dp(7),dp(13),dp(7));pill.setElevation(dp(12));pill.setBackground(ripple(getColor(R.color.surface),dp(22)));pill.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FoxPanel.Runner fox=new FoxPanel.Runner(this);fox.setRunning(false);pill.addView(fox,dp(45),dp(28));
        TextView message=label("\u90e8\u5206\u4f5c\u4e1a\u672a\u66f4\u65b0\uff0c\u7a0d\u540e\u91cd\u8bd5",13,INK,false);message.setMaxWidth(dp(220));pill.addView(message,-2,-2);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);lp.topMargin=dp(12);lp.setMargins(dp(14),dp(12),dp(14),0);parent.addView(pill,lp);
        if(DetailMotion.enabled()){pill.setAlpha(0);pill.animate().alpha(1).setDuration(150).start();}
        pill.postDelayed(()->{if(pill.getParent()==parent)parent.removeView(pill);},2400);
        return true;
    }
    private void quickBatch(Source source,JSONArray roster,int offset,long generation){
        if(!quickLive(generation,source))return;
        if(offset>=roster.length()){
            if(quickSourceFailed.getOrDefault(source,0)==0&&data!=null){android.content.SharedPreferences prefs=data.settings;Repository.IO.execute(()->{if(quickGenerationValid(generation,source,prefs))prefs.edit().putLong("work-last-success-"+source.name(),System.currentTimeMillis()).apply();});}
            if(--quickSources<=0){
                quickRefreshing=false;quickHome();updateAlarms();
                boolean feedback=manualRefreshFeedback;manualRefreshFeedback=false;
                if(quickFailed>0){if(!feedback||!showFoxFailure())Toast.makeText(this,"部分作业未更新，保留已有记录",Toast.LENGTH_SHORT).show();}
                else if(feedback&&resumed&&selected==0&&activeScroll!=null)activeScroll.performHapticFeedback(android.os.Build.VERSION.SDK_INT>=30?android.view.HapticFeedbackConstants.CONFIRM:android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            }
            return;
        }
        JSONArray group=new JSONArray();int end=Math.min(offset+3,roster.length());
        for(int j=offset;j<end;j++)group.put(roster.optJSONObject(j));
        int[] found={0};boolean[] finished={false};String token=UUID.randomUUID().toString();Class<?> service=source==Source.USST?SchoolWorkRefreshService.class:CxWorkRefreshService.class;
        android.os.ResultReceiver receiver=new android.os.ResultReceiver(handler){
            @Override protected void onReceiveResult(int code,Bundle r){
                if(r==null||finished[0]||!quickLive(generation,source)||!token.equals(r.getString("batchId")))return;
                if(code==3){finished[0]=true;int absent=Math.max(0,end-offset-found[0]);quickFailed+=absent;quickFinished+=absent;quickSourceFailed.merge(source,absent,Integer::sum);quickBatch(source,roster,end,generation);return;}
                if(!"course".equals(r.getString("event"))||found[0]>=end-offset)return;
                found[0]++;quickFinished++;if(code!=1){quickFailed++;quickSourceFailed.merge(source,1,Integer::sum);}
                String rows=r.getString("rows"),id=r.getString("id"),title=r.getString("course"),url=r.getString("url");
                if((code==1||code==2)&&rows!=null&&id!=null&&title!=null&&url!=null){
                    Repository.read(MainActivity.this,next->{if(quickGenerationValid(generation,source,next.settings))next.mergeCourseWork(source,id,title,url,rows,code==1,r.getString("canonicalUrl"));},()->{if(quickGenerationValid(generation,source,data.settings)){quickHome();updateAlarms();}});
                }else quickHome();
            }
        };
        try{startService(new Intent(this,service).putExtra("batchId",token).putExtra("courses",group.toString()).putExtra("receiver",receiver));}
        catch(Exception e){finished[0]=true;quickFailed+=end-offset;quickFinished+=end-offset;quickSourceFailed.merge(source,end-offset,Integer::sum);quickBatch(source,roster,end,generation);return;}
        handler.postDelayed(()->{if(finished[0]||!quickLive(generation,source))return;finished[0]=true;int absent=Math.max(0,end-offset-found[0]);quickFailed+=Math.max(1,absent);quickFinished+=absent;quickSourceFailed.merge(source,Math.max(1,absent),Integer::sum);stopService(new Intent(this,service));quickBatch(source,roster,end,generation);},22000L);
    }

    private void refreshAll() {
        if (!refreshQueue.isEmpty()||quickRefreshing) return;
        if(!showNotices){quickRefreshAll();return;}
        workOnlyQueue=false;
        for (Source source : Source.values()) {
            if (linked(source)&&Operations.enabled(source.name())) refreshQueue.add(source);
        }
        refreshNext();
    }

    private void refreshNext() {
        Source source = refreshQueue.poll();
        if (source != null) launch(source, true, false, null,workOnlyQueue);
    }

    private void launch(Source source, boolean sync, boolean clear, String url) {launch(source,sync,clear,url,false);}
    private void launch(Source source, boolean sync, boolean clear, String url,boolean workOnly) {
        if(CampusOwnerGate.blocked(this)){showOwnerGate();return;}
        if(!clear&&!Operations.enabled(source.name())){Operations.message(this,"平台维护中");refreshNext();return;}
        suspendQuickRefresh();if(!sync||clear)TaskBackgroundJob.cancel(this,source);if(source==Source.CHAOXING&&!sync&&!clear)CxNativeDrafts.clearAll(this);Class<?> platform = source == Source.USST ? PlatformActivity.School.class : PlatformActivity.Chaoxing.class;
        Intent intent = new Intent(this, platform).putExtra("rules",Operations.rules()).putExtra("sync", sync).putExtra("clear", clear).putExtra("workOnly",workOnly);
        if (url != null) intent.putExtra("url", url);
        if(!clear&&source==Source.CHAOXING){
            if(data!=null)intent.putExtra("priorCxRoster",data.workRoster(source).toString());
            intent.putStringArrayListExtra("currentCourseNames",currentCourseNames()).putStringArrayListExtra("knownCourseNames",knownCourseNames());
            if(!sync){intent.putExtra("syncAfterLogin",true);data.settings.edit().putBoolean("cx-onboarding-offered",true).remove("cx-onboarding-pending").apply();}
            ArrayList<String> yes=new ArrayList<>(),no=new ArrayList<>();
            pending().keys().forEachRemaining(id->{if(data.settings.contains(choice(id)))
                (data.settings.getBoolean(choice(id),false)?yes:no).add(id);});
            intent.putStringArrayListExtra("accepted",yes).putStringArrayListExtra("ignored",no);
        }
        startActivityForResult(intent, (clear ? 20 : 10) + source.ordinal());
    }

    @Override protected void onActivityResult(int request, int result, Intent intent) {
        super.onActivityResult(request, result, intent);
        if(UpdateInstaller.onActivityResult(this,request))return;
        if(request==95){
            if(result==RESULT_OK&&intent!=null&&data!=null&&data.settings.getBoolean("campus-connected",false)){int rank=intent.getIntExtra("rank",0),total=intent.getIntExtra("total",0);long stamp=intent.getLongExtra("time",0);if(rank>0&&total>=rank&&stamp>0){String basis=intent.getStringExtra("rankBasis"),term=intent.getStringExtra("rankTerm"),stat=intent.getStringExtra("rankStatTime");AcademicTerm known=AcademicTerm.identify(term==null?"":term);var edit=data.settings.edit().putInt("official-major-rank",rank).putInt("official-major-total",total).putLong("official-major-rank-time",stamp);if("加权成绩".equals(basis)||"加权绩点".equals(basis)){edit.putString("official-major-rank-basis",basis);if(known!=null)edit.putString("official-major-rank-term",known.label());else edit.remove("official-major-rank-term");if(stat!=null&&stat.matches("[0-9]{4}[-/][0-9]{1,2}[-/][0-9]{1,2}(?:[ T][0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?)?"))edit.putString("official-major-rank-stat-time",stat);else edit.remove("official-major-rank-stat-time");}else edit.remove("official-major-rank-basis").remove("official-major-rank-term").remove("official-major-rank-stat-time");edit.apply();show();}}return;
        }
        if(request==94){
            if(result==RESULT_OK&&intent!=null)try{
                Source source=Source.valueOf(intent.getStringExtra("taskSource"));String id=intent.getStringExtra("taskIdentity"),raw=intent.getStringExtra("taskStatus");
                Submission state=SyncState.classify(raw);if(source==Source.CHAOXING&&state==Submission.SUBMITTED&&id!=null)CxNativeDrafts.clearWork(this,AssignmentActivity.key(source.name(),id));
                if(state!=Submission.UNKNOWN)Repository.read(this,next->next.updateOne(source,id,raw,state),()->{show();updateAlarms();});
            }catch(Exception ignored){}
            return;
        }
        if(request==93){if(result==RESULT_OK&&intent!=null&&data!=null){String amount=intent.getStringExtra("amount");String prefix="electric".equals(intent.getStringExtra("service"))?"campus-power-":"campus-card-";if(amount!=null&&amount.matches("[0-9]{1,7}(?:[.][0-9]{1,3})?")){data.settings.edit().putString(prefix+"balance",amount).putLong(prefix+"time",intent.getLongExtra("time",System.currentTimeMillis())).apply();show();}}return;}
        if(request>=90&&request<=92){
            if(result!=RESULT_OK||intent==null)return;
            Runnable apply=()->{
                int n=intent.getIntExtra("index",0);
                if(request==90){termFilter=n==0?"":intent.getStringExtra("option");show();}
                if(request==91)setLead(n);
                if(request==92){
                    String[] ids=intent.getStringArrayExtra("ids");boolean[] picks=intent.getBooleanArrayExtra("active");
                    android.content.SharedPreferences.Editor edit=data.settings.edit();
                    for(int i=0;i<ids.length;i++)edit.putBoolean(choice(ids[i]),picks[i]);
                    edit.apply();launch(Source.CHAOXING,true,false,null);
                }
            };
            if(data!=null)apply.run();else Repository.read(this,d->{},apply);
            return;
        }
        if(request!=30&&request!=31&&request!=10&&request!=11&&request!=20&&request!=21)return;
        final boolean planDetails=request==30&&intent!=null&&intent.getBooleanExtra("planDetails",false);
        final boolean scheduleOnly=request==30&&(timetableSyncPending||intent!=null&&intent.getStringExtra("scheduleTerm")!=null);
        if(scheduleOnly){
            timetableSyncPending=false;
            failedScheduleTerm=intent!=null&&intent.getBooleanExtra("scheduleReadAccepted",intent.getBooleanExtra("scheduleComplete",false))?"":courseTerm().key();
        }
        suspendQuickRefresh();
        Repository.read(this,next->{
            if(request==31){
                if(result==RESULT_OK){stopService(new Intent(this,CardRefreshService.class));stopService(new Intent(this,CardSpendingService.class));stopService(new Intent(this,DormRefreshService.class));spendingUpdating=false;spendingRequested=0;dormUpdating=false;dormRequested=0;cardUpdating=false;cardRefreshRequested=0;next.clear(Source.USST);next.settings.edit().putBoolean("campus-connected",false).remove("display-name").remove("campus-student-name").remove("campus-verified-name").remove("campus-card-balance").remove("campus-card-time").remove("campus-spending").remove("campus-dorm-reading").remove("official-major-rank").remove("official-major-total").remove("official-major-rank-time").remove("official-major-rank-basis").remove("official-major-rank-term").remove("official-major-rank-stat-time").remove("campus-power-balance").remove("campus-power-time").apply();getSharedPreferences("campus-services",0).edit().clear().apply();}
            }else if(request==30){
                if((result==RESULT_OK||result==RegistrarActivity.AUTHENTICATED)&&intent!=null&&!intent.getBooleanExtra("ownerUnknown",false)&&!intent.getBooleanExtra("ownerChanged",false)&&intent.getStringExtra("verifiedOwner")!=null&&intent.getStringExtra("verifiedOwner").matches("[0-9a-f]{64}")){
                    boolean first=!next.settings.getBoolean("campus-connected",false)&&!next.settings.getBoolean("linked-CHAOXING",false)&&!next.settings.getBoolean("cx-onboarding-offered",false);
                    var editor=next.settings.edit().putString("campus-owner",intent.getStringExtra("verifiedOwner")).putBoolean("campus-connected",true);
                    if(!RegistrarActivity.sameOwner(next.settings.getString("campus-owner",""),intent.getStringExtra("verifiedOwner")))editor.remove("campus-spending").remove("campus-dorm-reading").remove("official-major-rank").remove("official-major-total").remove("official-major-rank-time").remove("official-major-rank-basis").remove("official-major-rank-term").remove("official-major-rank-stat-time");spendingRequested=0;dormRequested=0;
                    if(first)editor.putBoolean("cx-onboarding-pending",true);
                    editor.apply();
                }
            }else{
                Source source=Source.values()[request%10];
                if(request>=20&&result==RESULT_OK){
                    next.clear(source);
                    if(source==Source.USST)next.settings.edit().putBoolean("campus-connected",false).apply();
                }else if(request<20&&result==RESULT_OK){
                    next.accept(source);
                    Outcome o=next.sync.get(source).outcome();
                    if(o==Outcome.COMPLETE||o==Outcome.PARTIAL)next.settings.edit().putBoolean("linked-"+source,true).apply();
                }else if(request<20&&result==PlatformActivity.LOGIN_SEEN)next.settings.edit().putBoolean("linked-"+source,true).apply();
                else if(request<20&&result==RESULT_FIRST_USER)next.error(source);
            }
        },()->{
            quickSuspended=false;
            if(CampusOwnerGate.blocked(this)){showOwnerGate();return;}
            if(request==30&&(result==RESULT_OK||result==RegistrarActivity.AUTHENTICATED)){if(scheduleOnly){selected=1;sub=0;}else if(planDetails){selected=3;sub=3;}else{selected=0;showPastDue=false;}}
            if(result==RESULT_CANCELED)refreshQueue.clear();
            if(request>=20&&request!=30&&result==RESULT_OK)Toast.makeText(this,"本地数据已清除",Toast.LENGTH_SHORT).show();
            int y=activeScroll==null||request==30?0:activeScroll.getScrollY();
            if(selected==0&&request<20&&activeScroll!=null){
                body.removeAllViews();home();addPress(body);
            }else{show();}
            ScrollView target=activeScroll;target.post(()->target.scrollTo(0,y));
            if(request==30&&!planDetails&&!scheduleOnly&&result==RESULT_OK&&data.settings.getBoolean("campus-connected",false))launch(Source.USST,true,false,null);
            else if((request==11||request==30&&!scheduleOnly)&&data.settings.getBoolean("cx-onboarding-pending",false))maybeOfferLearning();
            else if(request<30)refreshNext();
        });
    }
    private void maybeOfferLearning(){
        if(data==null||!data.settings.getBoolean("cx-onboarding-pending",false)||isFinishing()||isDestroyed())return;
        data.settings.edit().remove("cx-onboarding-pending").putBoolean("cx-onboarding-offered",true).apply();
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
        android.widget.Button view = ButtonChrome.create(this,name,primary?ButtonChrome.Role.PRIMARY:ButtonChrome.Role.SURFACE);
        view.setTextSize(16);view.setMinHeight(dp(52));view.setMinimumHeight(dp(52));
        view.setPadding(dp(16),dp(12),dp(16),dp(12));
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
