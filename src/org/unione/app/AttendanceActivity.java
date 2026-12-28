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
    private CookieManager cookies;
    private String userAgent;
    private AttendanceApi.Snapshot snapshot;
    private AttendanceApi.Event lastOpened;
    private long lastUser;
    private String session;
    private boolean busy;
    private volatile int generation;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private AttendanceWatch watch;
    private boolean watchWaitingForLogin;
    private Switch watchToggle;
    private TextView watchLabel;
    private volatile boolean visible;
    private Button accountButton;
    private String pendingCookie;
    private boolean exchanging;
    private volatile AttendanceOAuth.Classroom mobile;
    private volatile String mobileOwner;

    private String writeScope;
    private AttendanceApi.Event locating,scanning;
    private long scanningUser;
    private String scanningSession;
    private AttendanceApi.Snapshot locatingSnapshot;
    private String locatingSession;
    private android.location.LocationListener listener;
    private final Runnable gpsTimeout=()->{stopGps();status.setText("暂时无法定位，请移到信号较好的位置重试。");};
    private void stopGps(){
        handler.removeCallbacks(gpsTimeout);
        if(listener!=null)getSystemService(android.location.LocationManager.class).removeUpdates(listener);
        listener=null;locating=null;locatingSnapshot=null;locatingSession=null;
    }
    private void locate(AttendanceApi.Event event,AttendanceApi.Snapshot expected,String captured){
        if(busy||listener!=null||snapshot!=expected||expected==null||!unchanged(captured))return;
        locating=event;locatingSnapshot=expected;locatingSession=captured;
        if(checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)!=0){
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.ACCESS_FINE_LOCATION},804);return;
        }
        var manager=getSystemService(android.location.LocationManager.class);
        if(manager==null||!manager.isProviderEnabled("gps")){
            locating=null;status.setText("请开启手机定位后重试。");return;
        }
        status.setText("正在获取本次签到的位置…");
        listener=new android.location.LocationListener(){
            public void onLocationChanged(android.location.Location point){
                if(listener!=this||point.isFromMockProvider()||!point.hasAccuracy()||point.getAccuracy()>100)return;
                stopGps();if(snapshot==expected&&unchanged(captured))submit(event,null,point);else refreshNow();
            }
            public void onProviderDisabled(String provider){if(listener==this)gpsTimeout.run();}
            public void onProviderEnabled(String provider){}
            public void onStatusChanged(String provider,int value,Bundle extras){}
        };
        try{
            manager.requestLocationUpdates("gps",1000,0,listener,Looper.getMainLooper());
            handler.postDelayed(gpsTimeout,20000);
        }catch(RuntimeException e){gpsTimeout.run();}
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(code,permissions,grants);
        if(code!=804)return;
        var event=locating;var expected=locatingSnapshot;String captured=locatingSession;locating=null;locatingSnapshot=null;locatingSession=null;
        if(event!=null&&checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==0)
            handler.post(()->{if(visible)locate(event,expected,captured);});
        else status.setText("雷达签到需要本次精确位置。");
    }
    private void submit(AttendanceApi.Event event,String input,android.location.Location point){
        var login=mobile;String captured=session;
        if(login==null){var current=snapshot;if(current!=null)submitCas(event,current,input,point);return;}
        if(busy||!visible||login==null||!login.allows(writeScope)||!unchanged(captured)){
            status.setText("请刷新签到活动后再试。");return;
        }
        stopWatch();stopGps();int token=++generation;
        startBusy("正在核对并提交本次签到…");
        var reader=authenticated(captured);
        io.execute(()->{
            AttendanceSubmissionResult.Transport receipt;
            try{
                receipt=ClassroomAnswer.send(login,event,reader,writeScope,input,point,
                    ()->visible&&generation==token&&mobile==login&&unchanged(captured));
            }catch(Exception unavailable){ receipt=AttendanceSubmissionResult.Transport.NOT_SENT; }
            final var submission=receipt;
            runOnUiThread(()->{
                if(!alive(token))return;
                stopBusy();
                if(!visible||mobile!=login||!unchanged(captured)){refreshNow();return;}
                verify(event,login.uid,true,submission);
            });
        });
    }
    private void submitCas(AttendanceApi.Event event,AttendanceApi.Snapshot result,String input,android.location.Location point){
        String captured=session;
        if(busy||!visible||mobile!=null||snapshot!=result||!unchanged(captured)||captured==null||captured.isBlank()||result.userId()<=0)return;
        String installation=event.type()==AttendanceApi.Type.SELF?null:CasInstallationIdentity.get(getApplicationContext());
        if(event.type()!=AttendanceApi.Type.SELF&&installation==null){status.setText("本机安装标识不可用，请核对设备信息。");return;}
        stopWatch();stopGps();int token=++generation;startBusy("正在核对并提交本人签到…");
        var reader=authenticated(captured);var profile=browserIdentity(captured);long uid=result.userId();
        io.execute(()->{
            AttendanceSubmissionResult.Transport receipt;
            try{receipt=ClassroomAnswer.sendCas(captured,uid,event,reader,profile,installation,input,point,
                ()->visible&&generation==token&&mobile==null&&unchanged(captured));
            }catch(Exception refused){receipt=AttendanceSubmissionResult.Transport.NOT_SENT;}
            final var submission=receipt;
            runOnUiThread(()->{
                if(!alive(token))return;
                stopBusy();if(!visible||mobile!=null||!unchanged(captured)){refreshNow();return;}
                verify(event,uid,true,submission);
            });
        });
    }
    private void addAction(LinearLayout row,AttendanceApi.Event event,AttendanceApi.Snapshot result){
        if(mobile!=null&&mobile.hasScope(writeScope)&&!mobile.allows(writeScope)){
            row.addView(text("本机设备绑定未通过核对，请在平台客户端检查设备。",14,R.color.muted,false));
            gap(row,8);return;
        }
        boolean casReady=mobile==null&&session!=null&&!session.isBlank()&&result.userId()>0&&unchanged(session)
                &&(event.type()==AttendanceApi.Type.SELF||CasInstallationIdentity.available(getApplicationContext()));
        boolean mobileReady=mobile!=null&&mobile.uid==result.userId()&&mobile.allows(writeScope);
        boolean nativeReady=(casReady||mobileReady)&&event.state()==AttendanceApi.State.NOT_CONFIRMED&&!event.expired();
        if(event.type()==AttendanceApi.Type.QR&&event.courseId()>0&&nativeReady){
            addButton(row,button("扫码签到",true,()->{
                var login=mobile;
                if(busy||snapshot!=result||!unchanged(session)||result.userId()<=0||(login!=null&&(!login.allows(writeScope)||login.uid!=result.userId()))||(login==null&&CasInstallationIdentity.get(getApplicationContext())==null)){refreshNow();return;}
                scanning=event;scanningUser=result.userId();scanningSession=session;
                ClassroomScanActivity.issueCapture(event.id(),event.courseId(),scanningUser);
                Intent intent=new Intent(this,ClassroomScanActivity.class)
                        .putExtra("event",event.id()).putExtra("course",event.courseId()).putExtra("uid",scanningUser);
                startActivityForResult(intent,803);
            }));
        }else if(!nativeReady){
            row.addView(text("本次活动需要平台客户端确认，签到状态未核实。",14,R.color.muted,false));
        }else switch(event.type()){
            case NUMBER -> {
                EditText field=new EditText(this);field.setHint("输入老师出示的四位口令");
                field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
                field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
                field.setSaveEnabled(false);field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
                field.setLongClickable(false);row.addView(field);
                addButton(row,button("口令签到",true,()->{
                    String code=field.getText().toString();
                    if(!code.matches("[0-9]{4}")){field.setError("请输入四位数字");return;}
                    field.setText("");if(snapshot==result&&unchanged(session))submit(event,code,null);else refreshNow();
                }));
            }
            case RADAR -> addButton(row,button("使用当前位置签到",true,()->locate(event,result,session)));
            case SELF -> addButton(row,button("确认本人签到",true,()->{if(snapshot==result&&unchanged(session))submit(event,null,null);else refreshNow();}));
            default -> row.addView(text("请在平台客户端核对签到方式。",14,R.color.muted,false));
        }
        gap(row,8);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=803)return;
        var event=scanning;scanning=null;
        String link=event==null?null:ClassroomScanActivity.takeScan(event.id(),event.courseId(),scanningUser);
        long capturedUser=scanningUser;String capturedSession=scanningSession;scanningUser=0;scanningSession=null; ClassroomScanActivity.clearScan();
        if(event!=null&&result==RESULT_OK&&link!=null){
            resumedScanEvent=event; resumedScanLink=link; resumedScanAt=SystemClock.elapsedRealtime();resumedScanUser=capturedUser;resumedScanSession=capturedSession; returningScan=true;
            handler.post(this::deliverScan);
        }
    }
    private AttendanceApi.Event resumedScanEvent;
    private String resumedScanLink;
    private long resumedScanAt;
    private long resumedScanUser;
    private String resumedScanSession;
    private boolean returningScan;
    private void deliverScan(){
        if(!visible||!returningScan)return;
        returningScan=false;
        var event=resumedScanEvent;String link=resumedScanLink;
        resumedScanEvent=null;resumedScanLink=null;
        long elapsed=SystemClock.elapsedRealtime()-resumedScanAt;resumedScanAt=0;
        long uid=resumedScanUser;String captured=resumedScanSession;resumedScanUser=0;resumedScanSession=null;
        if(event!=null&&link!=null&&elapsed>=0&&elapsed<=15000&&snapshot!=null&&snapshot.userId()==uid&&unchanged(captured))submit(event,link,null);
        else refreshNow();
    }
    private void configureAccount(LinearLayout body) {
        writeScope=getString(R.string.attendance_write_scope);
        if (!getResources().getBoolean(R.bool.attendance_oauth_enabled)) return;
        AttendanceOAuth.Config config = new AttendanceOAuth.Config(
            getString(R.string.attendance_client), getString(R.string.attendance_authorize),
            getString(R.string.attendance_token), getString(R.string.attendance_account),
            getString(R.string.attendance_scope), getString(R.string.attendance_uid_field));
        if (!config.enabled() || (config.uidField().isEmpty() && getResources().getInteger(R.integer.attendance_organization)<=0)) return;
        accountButton = button(getResources().getInteger(R.integer.attendance_organization)>0?"登录课堂签到":"核对签到账号", false, () -> {
            if (exchanging) return;
            pendingCookie = currentCookie();
            if (pendingCookie == null || (pendingCookie.isBlank() && getResources().getInteger(R.integer.attendance_organization)<=0)) {
                accountFailed();
                return;
            }
            try {
                AttendanceOAuth.Attempt attempt = new AttendanceOAuth.Attempt(config, SystemClock.elapsedRealtime());
                AttendanceCallback.begin(this, attempt);
                Intent browser = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(attempt.authorizationUrl()));
                browser.addCategory(Intent.CATEGORY_BROWSABLE);
                startActivity(browser);
            } catch (Exception unavailable) {
                AttendanceCallback.cancel(this);
                accountFailed();
            }
        });
        addButton(body, accountButton);
        gap(body, 12);
    }

    void accountFailed() {
        pendingCookie = null;
        exchanging = false;
        accountButton.setEnabled(true);
        accountButton.setText("重新登录课堂签到");
        status.setText("未能核实课堂账号，请重新登录。");
    }

    void exchangeAccount(AttendanceOAuth.Attempt attempt, String form) {
        String captured = pendingCookie;
        if (!unchanged(captured)) {
            accountFailed();
            return;
        }
        exchanging = true;
        accountButton.setEnabled(false);
        accountButton.setText("正在核对签到账号…");
        int organization=getResources().getInteger(R.integer.attendance_organization);
        generation++;stopWatch();stopBusy();cards.removeAllViews();snapshot=null;session=null;
        mobile=null;mobileOwner=null;
        AttendanceApi.Reader reader = authenticated(captured);
        io.execute(() -> {
            try {
                var session=attempt.verifySession(form,AttendanceOAuth::https,organization,(bearer,org)->AttendanceOAuth.exchange(bearer,org,getString(R.string.attendance_bound_device_field)));
                long uid=session.uid;
                if(session.cookie!=null){
                    long actual=AttendanceApi.ownId(AttendanceApi.get(AttendanceApi.ME,session.cookie,userAgent));
                    if(!AttendanceOAuth.sameAccount(actual,uid))throw new SecurityException();
                }
                if(!captured.isBlank())try{
                    long webUid=AttendanceApi.ownId(reader.get(AttendanceApi.ME));
                    if(!AttendanceOAuth.sameAccount(webUid,uid))throw new SecurityException();
                }catch(AttendanceApi.ReadFailure e){
                    if(e.stage!=AttendanceApi.Stage.IDENTITY||e.status!=404||session.cookie==null)throw e;
                }
                if(!unchanged(captured)||isDestroyed()||isFinishing())throw new SecurityException();
                session.checkDevice(writeScope,id->AttendanceDevice.matches(getApplicationContext(),id));
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!unchanged(captured)) {
                        accountFailed();
                        return;
                    }
                    pendingCookie = null;
                    exchanging = false;
                    accountButton.setEnabled(true);
                    if(session.cookie!=null){
                        mobileOwner=captured;mobile=session;
                        accountButton.setText("已登录课堂 · 切换账号");
                        stopWatch();generation++;stopBusy();refreshNow();
                    }else accountButton.setText("核对签到账号");
                    if(session.hasScope(writeScope)&&!session.allows(writeScope))
                        Toast.makeText(this,"无法核对本机绑定，仅可查看签到记录。",Toast.LENGTH_LONG).show();
                    else Toast.makeText(this,"签到账号已核实",Toast.LENGTH_SHORT).show();
                });
            } catch (Exception unavailable) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing()) accountFailed();
                });
            }
        });
    }
    private final Runnable tick=()->{
        if(watch==null||!visible)return;
        if(!watch.canCheck(SystemClock.elapsedRealtime())){stopWatch();return;}
        if(watchWaitingForLogin)scheduleNext();else refreshNow(true);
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
        Button b=ButtonChrome.create(this,title,primary?ButtonChrome.Role.PRIMARY:ButtonChrome.Role.TINT);
        b.setOnClickListener(v->action.run());return b;
    }
    private void gap(LinearLayout target,int height){View v=new View(this);target.addView(v,new LinearLayout.LayoutParams(-1,dp(height)));}
    private void addButton(LinearLayout target,Button b){target.addView(b,new LinearLayout.LayoutParams(-1,-2));}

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
        bar.addView(back,new LinearLayout.LayoutParams(-2,-2));
        TextView title=text("课堂签到",24,R.color.ink,true);
        title.setGravity(Gravity.CENTER);title.setAccessibilityHeading(true);
        bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        View spacer=new View(this);spacer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);bar.addView(spacer,new LinearLayout.LayoutParams(dp(48),1));
        back.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(spacer.getLayoutParams().width!=r-l){spacer.getLayoutParams().width=r-l;spacer.requestLayout();}});
        root.addView(bar,new LinearLayout.LayoutParams(-1,-2));
        PullRefreshScroll scroll=new PullRefreshScroll(this,()->visible&&!busy&&!exchanging,this::refreshNow,"\u5237\u65b0\u7b7e\u5230\u6d3b\u52a8");scroll.setFillViewport(true);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(12),dp(20),dp(24));
        gap(body,12);
        configureAccount(body);
        status=text("正在读取本人课堂签到活动…",15,R.color.muted,false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);body.addView(status);
        gap(body,12);
        LinearLayout watchBox=new LinearLayout(this);watchBox.setOrientation(LinearLayout.VERTICAL);
        watchBox.setPadding(dp(16),dp(12),dp(16),dp(12));watchBox.setBackground(rounded(R.color.surface,24));
        watchToggle=new JellySwitch(this,"attendance:watch");watchToggle.setText("课堂提醒");Chrome.type(watchToggle,16);
        watchToggle.setTextColor(getColor(R.color.ink));watchToggle.setSaveEnabled(false);
        watchBox.addView(watchToggle);
        watchLabel=text("开启后，本页每30秒检查一次，5分钟后或离开本页时停止。",12,R.color.muted,false);
        watchBox.addView(watchLabel);body.addView(watchBox);
        watchToggle.setOnCheckedChangeListener((v,on)->{
            if(on){
                watchWaitingForLogin=false;
                watch=new AttendanceWatch(SystemClock.elapsedRealtime(),AcademicTerm.now().key(),snapshot);
                watchLabel.setText(Reminders.systemAllowed(this)?"课堂提醒已开启。":"系统通知未开启，仅在本页显示新活动。");
                if(!busy)refreshNow(true);else scheduleNext();
            }else stopWatch();
        });
        gap(body,12);
        cards=new LinearLayout(this);cards.setOrientation(LinearLayout.VERTICAL);body.addView(cards);
        gap(body,12);

        gap(body,8);
        body.addView(text("仅对本人已验证会话及进行中的活动提交签到。扫码、口令、定位和自主签到须由本人按课堂要求完成，结果以学校记录为准。",12,R.color.muted,false));
        scroll.addView(body);FrameLayout refreshPage=new FrameLayout(this);
        refreshPage.addView(scroll.indicator(),new FrameLayout.LayoutParams(-1,scroll.indicatorHeight(),Gravity.TOP));
        refreshPage.addView(scroll,new FrameLayout.LayoutParams(-1,-1));root.addView(refreshPage,new LinearLayout.LayoutParams(-1,0,1));
        Chrome.install(this,root);
    }

    @Override protected void onResume(){
        super.onResume();
        visible=true;
        if(returningScan){deliverScan();return;}
        if(locating!=null)return;
        if(!busy){
            if(lastOpened!=null&&lastUser>0)verify(lastOpened,lastUser,true);
            else {lastOpened=null;refreshNow();}
        }
    }
    @Override protected void onPause(){if(listener!=null)stopGps();visible=false;stopWatch();super.onPause();}
    @Override protected void onDestroy(){mobile=null;mobileOwner=null;resumedScanLink=null;resumedScanEvent=null;ClassroomScanActivity.clearScan();AttendanceCallback.cancel(this);generation++;stopWatch();io.shutdownNow();super.onDestroy();}
    private void stopWatch(){
        watch=null;watchWaitingForLogin=false;handler.removeCallbacks(tick);
        if(watchToggle!=null&&watchToggle.isChecked())watchToggle.setChecked(false);
        if(watchLabel!=null)watchLabel.setText("开启后，本页每30秒检查一次，5分钟后或离开本页时停止。");
    }
    private void scheduleNext(){
        handler.removeCallbacks(tick);
        if(watch==null||!visible)return;
        long remaining=watch.until-SystemClock.elapsedRealtime();
        if(remaining<=0||!watch.canCheck(SystemClock.elapsedRealtime())){stopWatch();return;}
        handler.postDelayed(tick,watchWaitingForLogin?remaining:Math.min(AttendanceWatch.PERIOD_MS,remaining));
    }
    private void watchReadFailed(Exception error){
        if(watch==null||!visible)return;
        switch(AttendanceWatch.onFailure(error)){
            case STOP -> stopWatch();
            case WAIT_FOR_LOGIN -> {
                watchWaitingForLogin=true;
                watchLabel.setText("课堂提醒等待登录，当前未检查活动。");
                scheduleNext();
            }
            case RETRY -> {
                watchWaitingForLogin=false;
                watchLabel.setText("课堂提醒已开启，本次读取失败，稍后重试。");
                scheduleNext();
            }
        }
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
    private String currentCookie(){try{return Objects.toString(cookies.getCookie(AttendanceApi.ME),"");}catch(RuntimeException unavailable){return null;}}
    private boolean unchanged(String captured){return captured!=null&&captured.equals(currentCookie());}
    private AttendanceApi.Reader authenticated(String captured){
        AttendanceOAuth.Classroom active=mobile;
        if(active!=null&&!Objects.equals(captured,mobileOwner)){
            mobile=null;mobileOwner=null;
            if(accountButton!=null)accountButton.post(()->accountButton.setText("登录课堂签到"));
            return url->{throw new AttendanceApi.LoginRequired();};
        }
        return url->{
            if(!AttendanceApi.allowed(url))throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.SESSION,AttendanceApi.Category.DENIED,0);
            if(!unchanged(captured))throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.SESSION,AttendanceApi.Category.CHANGED,0);
            String endpointCookie=active==null?cookies.getCookie(url):active.cookie;
            String result=AttendanceApi.get(url,endpointCookie,userAgent);
            if(active!=mobile)throw new AttendanceApi.LoginRequired();
            if(active!=null&&AttendanceApi.ME.equals(url)){
                try{if(AttendanceApi.ownId(result)!=active.uid)throw new AttendanceApi.LoginRequired();}
                catch(org.json.JSONException e){throw new AttendanceApi.LoginRequired();}
            }
            if(!unchanged(captured))throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.SESSION,AttendanceApi.Category.CHANGED,0);
            return result;
        };
    }
    private void startBusy(String message){busy=true;status.setText(message);}
    private void stopBusy(){busy=false;}
    private void failed(int token,Exception error){
        runOnUiThread(()->{
            if(!alive(token))return;
            stopBusy();watchReadFailed(error);snapshot=null;session=null;lastOpened=null;lastUser=0;cards.removeAllViews();
            if(mobile!=null&&error instanceof AttendanceApi.ReadFailure failure
                    &&(failure.category==AttendanceApi.Category.LOGIN||failure.category==AttendanceApi.Category.CHANGED
                        ||failure.category==AttendanceApi.Category.DENIED)){
                mobile=null;mobileOwner=null;
                accountButton.setText("重新登录课堂签到");
                status.setText("课堂会话已失效或访问受限，请重新登录。");
                return;
            }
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
    private AttendanceApi.WebIdentity browserIdentity(String captured){
        if(mobile!=null)return null;
        return ()->{
            if(mobile!=null||!unchanged(captured))throw new java.io.IOException("session changed");
            long id=AttendanceWebIdentity.read(cookies.getCookie(AttendanceWebIdentity.PROFILE),userAgent);
            if(mobile!=null||!unchanged(captured))throw new java.io.IOException("session changed");
            return id;
        };
    }
    private void refreshNow(){refreshNow(false);}
    private void refreshNow(boolean quiet){
        if(exchanging)return;
        if(busy){scheduleNext();return;}
        String captured=currentCookie();
        int token=++generation;
        if(!quiet){cards.removeAllViews();snapshot=null;session=null;}
        if(captured!=null&&captured.isBlank()&&mobile==null&&accountButton!=null
                &&getResources().getInteger(R.integer.attendance_organization)>0){
            stopBusy();watchReadFailed(new AttendanceApi.LoginRequired());status.setText("请登录课堂签到，查看本人活动。");return;
        }
        startBusy(quiet?"正在更新活动 · 暂显示上次结果":"正在读取本人课堂签到活动…");
        if(captured==null||(captured.isBlank()&&mobile==null)){failed(token,new AttendanceApi.LoginRequired());return;}
        io.execute(()->{
            try{
                AttendanceApi.Snapshot result=AttendanceApi.refreshWeb(authenticated(captured),browserIdentity(captured));
                runOnUiThread(()->{
                    if(!alive(token))return;
                    if(!unchanged(captured)){failed(token,new AttendanceApi.LoginRequired());return;}
                    snapshot=result;session=captured;stopBusy();
                    status.setText("更新时间 "+TIME.format(Instant.now()));render(result);
                    if(watch!=null&&visible){
                        watchLabel.setText(Reminders.systemAllowed(this)?"课堂提醒已开启。":"系统通知未开启，仅在本页显示新活动。");
                        watchWaitingForLogin=false;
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
                addAction(row,event,result);
            }
            if(event.courseId()>0&&result.userId()>0)addButton(row,button("核对本人记录",false,()->verify(event,result.userId(),false)));
        }
    }
    private void verify(AttendanceApi.Event event,long user,boolean returning){
        verify(event,user,returning,null);
    }
    private void verify(AttendanceApi.Event event,long user,boolean returning,AttendanceSubmissionResult.Transport submission){
        if(busy)return;
        lastOpened=null;lastUser=0;String captured=currentCookie();
        int token=++generation;
        if(captured==null||(captured.isBlank()&&mobile==null)){failed(token,new AttendanceApi.LoginRequired());return;}
        startBusy("正在核对学校本人签到记录…");
        io.execute(()->{
            try{
                AttendanceApi.State result=AttendanceApi.verifyWeb(authenticated(captured),browserIdentity(captured),user,event);
                runOnUiThread(()->{
                    if(!alive(token))return;
                    if(!unchanged(captured)){failed(token,new AttendanceApi.LoginRequired());return;}
                    stopBusy();
                    String note=submission!=null?AttendanceSubmissionResult.message(submission,result):result==AttendanceApi.State.UNKNOWN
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
