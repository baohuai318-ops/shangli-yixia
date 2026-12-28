package org.unione.app;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ArrayList;

public final class RegistrarActivity extends Activity {
    private static final String ENTRY = "https://jwgl.usst.edu.cn/sso/jziotlogin";
    static final String CACHE = "registrar-data.json";
    private CampusSignIn campusSignIn;
    private WebView web;
    private TextView status;
    private Button read;
    private Button back;
    private LinearLayout root;
    private Button retry;
    private boolean readReady;
    static final int AUTHENTICATED = RESULT_FIRST_USER + 2;
    private boolean authenticated; private boolean ownerChanged,ownerUnknown,ownerMigrated; private volatile String verifiedOwner="",ownerSession="",registrarUserAgent="";
    private String menuUrl;
    private ProgressBar progress;
    private FoxPanel fox;
    private boolean navigationFailed;
    private boolean entryPending,loginPagePresented,retryScheduled;
    private int entryGeneration,entryAttempts;
    private static final long ENTRY_TIMEOUT_MS=12000L;
    private volatile boolean syncing;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final List<String> KINDS = List.of("schedule", "exams", "grades", "plan");
    private static final List<String> NAMES = List.of("课表", "考试", "成绩", "培养计划");
    private final List<String> missing = new ArrayList<>();
    private int savedSections;
    private int retriedSection = -1;
    private final java.util.concurrent.ExecutorService directIO=java.util.concurrent.Executors.newFixedThreadPool(4);
    private final java.util.Set<String> nativeSaved=new java.util.HashSet<>();
    private final java.util.List<java.util.concurrent.Future<?>> nativeCalls=new java.util.ArrayList<>();
    private AcademicTerm selectedScheduleTerm(){
        String key=getIntent().getStringExtra("scheduleTerm");AcademicTerm term=AcademicTerm.identify(key==null?"":key);
        return term!=null&&term.key().equals(key)?term:null;
    }
    private volatile int nativeGeneration;private boolean ownerRecoveryAttempted; private boolean directPlan,planTried,directPlanFailed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        CampusSignIn.prepareProfile();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.setPadding(ButtonChrome.dp(this,12),ButtonChrome.dp(this,8),ButtonChrome.dp(this,12),ButtonChrome.dp(this,8));
        boolean startup=getIntent().getBooleanExtra("startup",false);
        back = ButtonChrome.create(this,startup?"‹ 稍后登录":"‹ 返回",ButtonChrome.Role.BACK);
        back.setOnClickListener(v -> finish());
        read = ButtonChrome.create(this,"同步教务",ButtonChrome.Role.PRIMARY);
        read.setEnabled(false);
        read.setVisibility(android.view.View.GONE);
        read.setOnClickListener(v -> syncRegistrar());
        retry = ButtonChrome.create(this,"重新认证",ButtonChrome.Role.TINT);
        retry.setVisibility(android.view.View.GONE);
        retry.setOnClickListener(v -> {
            markOwnerPending();open();
        });
        // Keep all actions legible and tappable on narrow screens and large text.
        boolean stack=getResources().getConfiguration().screenWidthDp<340||getResources().getConfiguration().fontScale>=1.35f;
        if(stack){
            LinearLayout top=new LinearLayout(this);top.setGravity(android.view.Gravity.CENTER_VERTICAL);
            top.addView(back,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams reauth=new LinearLayout.LayoutParams(0,-2,1);reauth.setMarginStart(ButtonChrome.dp(this,8));top.addView(retry,reauth);
            bar.setOrientation(LinearLayout.VERTICAL);bar.addView(top,new LinearLayout.LayoutParams(-1,-2));
            LinearLayout.LayoutParams action=new LinearLayout.LayoutParams(-1,-2);action.topMargin=ButtonChrome.dp(this,8);bar.addView(read,action);
        }else{
            bar.addView(back,new LinearLayout.LayoutParams(-2,-2));
            LinearLayout.LayoutParams action=new LinearLayout.LayoutParams(0,-2,1);action.setMarginStart(ButtonChrome.dp(this,8));bar.addView(read,action);
            LinearLayout.LayoutParams reauth=new LinearLayout.LayoutParams(-2,-2);reauth.setMarginStart(ButtonChrome.dp(this,8));bar.addView(retry,reauth);
        }
        root.addView(bar,new LinearLayout.LayoutParams(-1,-2));
        status = new TextView(this);
        int inset = (int)(16 * getResources().getDisplayMetrics().density);
        status.setPadding(inset + inset / 2, 0, inset, inset / 2);
        status.setText("请在学校官方页面登录。");
        root.addView(status);
        progress = new SoftProgress(this);
        progress.setIndeterminate(true);
        if(fox!=null)fox.active(false); progress.setVisibility(android.view.View.GONE);
        root.addView(progress);
        campusSignIn = new CampusSignIn(this, root, () -> {markOwnerPending();campusSignIn.submit(web, status);});
        Chrome.install(this,root);
        fox=new FoxPanel(this,"正在同步本科教务",status,progress);
        attachWebView();
        if (getIntent().getBooleanExtra("clear", false)) {
            CookieManager.getInstance().removeAllCookies(ignored -> {
                WebStorage.getInstance().deleteAllData();
                if (web != null) web.clearCache(true);
                CookieManager.getInstance().flush();
                Repository.IO.execute(()->{
                    store().delete();
                    runOnUiThread(()->{setResult(RESULT_OK);finish();});
                });
            });
        } else open();
    }

    private void attachWebView() {
        web = new WebView(this);
        Chrome.progress(root,web);
        web.setVisibility(android.view.View.INVISIBLE);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        WebSettings settings = web.getSettings();registrarUserAgent=settings.getUserAgentString();
        settings.setJavaScriptEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri target = request.getUrl();
                String path = routePath(target);
                if ("http".equals(target.getScheme()) && target.getUserInfo() == null
                        && "GET".equals(request.getMethod()) && path != null
                        && (("ehall.usst.edu.cn".equals(target.getHost()) && path.startsWith("/amp-auth-adapter/"))
                            || "jwgl.usst.edu.cn".equals(target.getHost()))) {
                    view.loadUrl(target.buildUpon().scheme("https").build().toString());
                    return true;
                }
                if (allowed(target)) return false;
                setUnavailable("学校统一认证跳转未完成，请重试。");
                return true;
            }

            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                loginPagePresented=false;
                if (!CampusSignIn.officialForm(url)) view.setAlpha(0f);
                view.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
            }

            @Override public void onPageCommitVisible(WebView view,String url) {
                if(!navigationFailed&&CampusSignIn.officialForm(url))presentLogin(view,url);
            }
            @Override public void onPageFinished(WebView view,String url) {
                if(navigationFailed)return;
                if(CampusSignIn.officialForm(url)){presentLogin(view,url);return;}
                if(isRegistrar(Uri.parse(url)))campusSignIn.hide(view);
                view.setAlpha(0f); view.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS); view.setOnTouchListener((v,event)->true);
                Uri page = Uri.parse(url);
                String path = routePath(page);
                boolean registrar = isRegistrar(page) && path != null && path.startsWith("/jwglxt")
                        && !path.contains("login");
                view.getSettings().setJavaScriptCanOpenWindowsAutomatically(registrar);
                if (syncing) return;
                readReady = registrar;
                read.setEnabled(registrar);
                read.setVisibility(android.view.View.GONE);
                if (registrar) {
                    
                    if (!authenticated && path.contains("/xtgl/index_initMenu")) {
                        authenticated = true;entryPending=false;entryGeneration++;
                        menuUrl = url;
                        markOwnerPending();
                        back.setText("返回");
                    }
                    CookieManager.getInstance().flush();
                    if (authenticated) {
                        status.setText("正在准备教务数据…");
                        fox.active(true); progress.setVisibility(android.view.View.VISIBLE);
                        handler.postDelayed(RegistrarActivity.this::syncRegistrar, 300);
                    }
                } else {
                    status.setText("正在确认校园登录…"); handler.postDelayed(()->{if(!entryPending && !authenticated && url.equals(view.getUrl())) setUnavailable("未进入本科教务，请重新认证。");},9000);
                }
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (!navigationFailed&&request.isForMainFrame()) {if(directPlan){directPlanFailed=true;return;}if(entryPending){retryEntry();return;}setUnavailable("官方教务页面暂时不可达，请重试。");}
            }

            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                       WebResourceResponse error) {
                if (!navigationFailed&&request.isForMainFrame()) {if(directPlan){directPlanFailed=true;return;}if(entryPending&&error.getStatusCode()>=500){retryEntry();return;}setUnavailable("教务页面返回错误，请重试。");}
            }

            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view != web) return true;
                root.removeView(view);
                web = null;
                view.destroy();
                setUnavailable("教务页面显示中断，请重试。");
                return true;
            }
        });
    }

    private void open() {
        if (web == null) attachWebView();
        campusSignIn.prepare(web);
        navigationFailed = false;
        syncing=false;authenticated=false;menuUrl=null;verifiedOwner="";ownerSession="";nativeGeneration++;
        for(var f:nativeCalls)f.cancel(true);nativeCalls.clear();
        readReady = false;
        read.setEnabled(false);
        read.setVisibility(android.view.View.GONE);
        retry.setVisibility(android.view.View.GONE);
        status.setText("正在打开学校统一认证…");
        entryPending=true;loginPagePresented=false;retryScheduled=false;entryAttempts=0;
        loadEntry();
    }
    private void presentLogin(WebView view,String url){
        if(loginPagePresented||view!=web||!url.equals(view.getUrl()))return;
        loginPagePresented=true;entryPending=false;retryScheduled=false;entryGeneration++;
        syncing=false;if(fox!=null)fox.active(false);progress.setVisibility(android.view.View.GONE);
        view.setAlpha(1f);view.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);view.setOnTouchListener(null);
        campusSignIn.arrive(view,status);
    }
    private void loadEntry(){
        if(!entryPending||navigationFailed||isFinishing()||isDestroyed())return;
        int token=++entryGeneration;entryAttempts++;retryScheduled=false;
        web.loadUrl(ENTRY);
        handler.postDelayed(()->{if(entryPending&&token==entryGeneration&&!navigationFailed)retryEntry();},ENTRY_TIMEOUT_MS);
    }
    private void retryEntry(){
        if(!entryPending||retryScheduled||navigationFailed||isFinishing()||isDestroyed())return;
        if(entryAttempts>=2){setUnavailable("学校认证连接超时或不可达，请重试或切换网络。");return;}
        retryScheduled=true;int token=++entryGeneration;web.stopLoading();status.setText("学校认证连接暂未完成，正在重试…");
        handler.postDelayed(()->{if(entryPending&&token==entryGeneration&&!navigationFailed)loadEntry();},650L);
    }
    private void setUnavailable(String message) {
        entryPending=false;retryScheduled=false;entryGeneration++;navigationFailed=true;
        if(web!=null)web.stopLoading();
        if(!verifiedOwner.isEmpty()&&!ownedSession())markOwnerPending();
        campusSignIn.hide(web);
        syncing = false;
        if(fox!=null)fox.active(false); progress.setVisibility(android.view.View.GONE);
        if(web!=null)web.setVisibility(android.view.View.GONE);
        retry.setVisibility(android.view.View.VISIBLE);
        readReady = false;
        read.setEnabled(false);
        read.setVisibility(android.view.View.GONE);
        status.setText(message);
    }

    private static boolean allowed(Uri uri) {
        String host = uri.getHost();
        return "https".equals(uri.getScheme()) && uri.getUserInfo() == null
                && ("jwgl.usst.edu.cn".equals(host) || "ehall.usst.edu.cn".equals(host)
                || "ids6.usst.edu.cn".equals(host));
    }

    private static String routePath(Uri uri) {
        String path = uri.getPath();
        return path == null ? "" : path.replaceAll(";[^/]*", "");
    }

    private static boolean isRegistrar(Uri uri) {
        return allowed(uri) && "jwgl.usst.edu.cn".equals(uri.getHost());
    }

    private AtomicFile store() {
        return new AtomicFile(new File(getFilesDir(), CACHE));
    }

    private void syncRegistrar() {
        if (web == null || !readReady || syncing) return;
        syncing = true;
        fox.active(true); progress.setVisibility(android.view.View.VISIBLE);
        read.setVisibility(android.view.View.GONE);
        retry.setVisibility(android.view.View.GONE);
        missing.clear();
        savedSections = 0;
        retriedSection = -1;
        status.setTextSize(20); status.setTextColor(getColor(R.color.ink)); status.setGravity(android.view.Gravity.CENTER);
        int pad=(int)(24*getResources().getDisplayMetrics().density); status.setPadding(pad,pad*2,pad,pad);
        progress.setIndeterminate(false); progress.setMax(KINDS.size());
        read.setEnabled(false);
        nativeSaved.clear();ownerRecoveryAttempted=false;directPlan=false;planTried=false;directPlanFailed=false;
        verifyOwnerBeforeSync();
    }

    static AtomicFile ownerTransition(android.content.Context c){return new AtomicFile(new File(c.getNoBackupFilesDir(),"registrar-owner-transition.json"));}
    static JSONObject readOwnerTransition(android.content.Context c){
        try{return new JSONObject(new String(ownerTransition(c).readFully(),StandardCharsets.UTF_8));}catch(Exception ignored){return new JSONObject();}
    }
    private boolean writeOwnerTransition(String state,String proof){
        AtomicFile f=ownerTransition(this);FileOutputStream os=null;
        try{JSONObject data=new JSONObject().put("state",state);if(proof!=null&&!proof.isBlank())data.put("verifiedOwner",proof);
            os=f.startWrite();os.write(data.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(os);return true;
        }catch(Exception e){if(os!=null)f.failWrite(os);return false;}
    }
    private void markOwnerPending(){
        ownerUnknown=true; if(!java.util.Set.of("changed","migrated").contains(readOwnerTransition(this).optString("state")))writeOwnerTransition("pending","");
        setResult(RESULT_CANCELED,ownerResult());
    }
    private android.content.Intent ownerResult(){
        return new android.content.Intent().putExtra("scheduleTerm",getIntent().getStringExtra("scheduleTerm")).putExtra("scheduleComplete",selectedScheduleTerm()!=null&&nativeSaved.contains("schedule")).putExtra("planDetails",getIntent().getBooleanExtra("planDetails",false)).putExtra("ownerChanged",ownerChanged).putExtra("ownerUnknown",ownerUnknown).putExtra("ownerMigrated",ownerMigrated).putExtra("verifiedOwner",verifiedOwner);
    }
    static boolean sameOwner(String persisted,String proved){
        return persisted!=null&&proved!=null&&persisted.matches("[a-f0-9]{64}")&&persisted.equals(proved);
    }
    static String ownerFingerprint(String id,String salt)throws Exception{
        if(id==null||!id.matches("[0-9]{5,20}")||salt==null||salt.isBlank())throw new IOException("owner");
        byte[] value=java.security.MessageDigest.getInstance("SHA-256").digest((salt+"#"+id).getBytes(StandardCharsets.UTF_8));
        StringBuilder b=new StringBuilder();for(byte n:value)b.append(String.format(java.util.Locale.ROOT,"%02x",n&255));return b.toString();
    }
    private static String profileOwner(CookieManager jar,String baseline,String ua)throws Exception{
        String url=RegistrarPlanDirect.PROFILE;if(!RegistrarDirect.sessionSame(jar::getCookie,baseline))throw new IOException("session");
        String cookie=jar.getCookie(url);if(cookie==null||cookie.isBlank()||cookie.contains("\r")||cookie.contains("\n"))throw new IOException("session");
        javax.net.ssl.HttpsURLConnection conn=(javax.net.ssl.HttpsURLConnection)new java.net.URL(url).openConnection();
        try{
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);conn.setConnectTimeout(3500);conn.setReadTimeout(4500);
            conn.setRequestProperty("Cookie",cookie);conn.setRequestProperty("User-Agent",ua);conn.setRequestProperty("Accept","text/html");
            if(conn.getResponseCode()!=200)throw new IOException("profile");
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;long limit=System.nanoTime()+5_000_000_000L;
                while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted()||System.nanoTime()>limit||out.size()+n>4*1024*1024)throw new IOException("profile");out.write(buf,0,n);}
                if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)||!RegistrarDirect.sameCookies(cookie,jar.getCookie(url)))throw new IOException("session");
                return RegistrarPlanDirect.ownId(out.toString(StandardCharsets.UTF_8.name()));
            }
        }finally{conn.disconnect();}
    }
    static boolean verifyExistingOwner(android.content.Context c,String proof,String baseline,String userAgent){
        try{
            AtomicFile saltFile=new AtomicFile(new File(c.getNoBackupFilesDir(),"registrar-owner-salt"));
            String salt=new String(saltFile.readFully(),StandardCharsets.UTF_8);
            return sameOwner(proof,ownerFingerprint(profileOwner(CookieManager.getInstance(),baseline,userAgent),salt));
        }catch(Exception e){return false;}
    }
    private boolean ownedSession(){
        return !verifiedOwner.isEmpty()&&RegistrarDirect.sessionSame(CookieManager.getInstance()::getCookie,ownerSession);
    }
    private boolean currentRead(int token,CookieManager jar,String baseline){
        return RegistrarDirect.currentRead(()->syncing&&nativeGeneration==token&&!isFinishing()&&!isDestroyed(),jar::getCookie,baseline);
    }
    private void verifyOwnerBeforeSync(){
        final int t=++nativeGeneration;final CookieManager jar=CookieManager.getInstance();final String baseline=jar.getCookie(RegistrarDirect.MENU),ua=web.getSettings().getUserAgentString();
        markOwnerPending();
        nativeCalls.add(directIO.submit(()->{
            String owner="";try{
                String id=profileOwner(jar,baseline,ua);
                // Locally generated salt; no account identifier is logged or retained.
                AtomicFile saltFile=new AtomicFile(new File(getNoBackupFilesDir(),"registrar-owner-salt"));
                String salt;
                if(saltFile.getBaseFile().exists())salt=new String(saltFile.readFully(),StandardCharsets.UTF_8);
                else{salt=java.util.UUID.randomUUID().toString();FileOutputStream os=saltFile.startWrite();try{os.write(salt.getBytes(StandardCharsets.UTF_8));saltFile.finishWrite(os);}catch(Exception e){saltFile.failWrite(os);throw e;}}
                owner=ownerFingerprint(id,salt);
            }catch(Exception ignored){}
            final String proof=owner;
            handler.post(()->{
                if(t!=nativeGeneration||!syncing||isFinishing()||isDestroyed())return;
                if(proof.isEmpty()||!RegistrarDirect.sessionSame(jar::getCookie,baseline)){setUnavailable("无法确认当前教务账号，请重试认证。");return;}
                Repository.IO.execute(()->{
                    if(t!=nativeGeneration||!syncing||isFinishing()||isDestroyed())return;
                    boolean changed=false,migrated=false,ok=false;
                    try{
                        AtomicFile f=store();JSONObject data=f.getBaseFile().exists()?new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8)):new JSONObject();
                        boolean hadData=data.length()>0;String prior=data.optString("verifiedOwner"),transition=readOwnerTransition(this).optString("state");
                        changed="changed".equals(transition)||(prior.matches("[a-f0-9]{64}")&&!sameOwner(prior,proof));
                        migrated=!changed&&((hadData&&!prior.matches("[a-f0-9]{64}"))||"migrated".equals(transition));
                        if(!currentRead(t,jar,baseline))throw new IOException("session");
                        if(changed){if(!writeOwnerTransition("changed",proof))throw new IOException("transition");}
                        else{if(migrated){if(!writeOwnerTransition("migrated",proof))throw new IOException("transition");if(!prior.matches("[a-f0-9]{64}"))data=new JSONObject();}
                        data.put("verifiedOwner",proof);
                        if(!currentRead(t,jar,baseline))throw new IOException("session");
                        FileOutputStream os=f.startWrite();try{os.write(data.toString().getBytes(StandardCharsets.UTF_8));if(!currentRead(t,jar,baseline))throw new IOException("session");f.finishWrite(os);ok=true;}catch(Exception e){f.failWrite(os);}}
                    }catch(Exception ignored){}
                    final boolean reset=changed,legacy=migrated,accepted=ok;
                    handler.post(()->{
                        if(t!=nativeGeneration||!syncing||isFinishing()||isDestroyed())return;
                        if(reset){ownerChanged=true;ownerUnknown=false;setResult(RESULT_CANCELED,ownerResult());setUnavailable("检测到不同的校园账号。请返回应用设置，退出并清除数据后重新登录。");return;}if(!accepted||!RegistrarDirect.sessionSame(jar::getCookie,baseline)){setUnavailable("无法确认当前教务账号，请重试认证。");return;}
                        ownerMigrated|=legacy;ownerUnknown=false;verifiedOwner=proof;ownerSession=baseline;if(!ownerMigrated&&"pending".equals(readOwnerTransition(this).optString("state")))ownerTransition(this).delete();
                        setResult(AUTHENTICATED,ownerResult());syncNative();
                    });
                });
            });
        }));
    }

    /** Direct read-only queries share the verified official login; no post-login webpage scraping. */
    private void syncNative(){
        final int token=++nativeGeneration;final CookieManager jar=CookieManager.getInstance();
        final String baseline=jar.getCookie(RegistrarDirect.MENU),ua=web.getSettings().getUserAgentString();
        if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){setUnavailable("学校登录已失效，请重试认证。");return;}
        if(!ownedSession()){
            if(!ownerRecoveryAttempted){ownerRecoveryAttempted=true;verifyOwnerBeforeSync();}
            else setUnavailable("学校登录状态已改变，请重新认证。");
            return;
        }
        final boolean details=getIntent().getBooleanExtra("planDetails",false);
        final AcademicTerm scheduleTerm=selectedScheduleTerm();
        final AcademicTerm currentScheduleTerm=TeachingCalendar.termFor(java.time.LocalDate.now(AcademicTerm.SHANGHAI));
        final AcademicTerm requestedScheduleTerm=scheduleTerm!=null?scheduleTerm:currentScheduleTerm;
        final AcademicTerm otherQueryTerm=AcademicTerm.now();
        // An explicit full sync loads each selectable term. A dedicated
        // single-term refresh and a plan-only refresh retain their own scope.
        JSONObject ownedCache=null;
        if(scheduleTerm==null&&!details){
            try{JSONObject local=new JSONObject(new String(store().readFully(),StandardCharsets.UTF_8));
                if(sameOwner(local.optString("verifiedOwner"),verifiedOwner))ownedCache=local;
            }catch(IOException|JSONException ignored){}
        }
        final java.util.Map<String,AcademicTerm> scheduleJobs=ScheduleTermCache.syncTargets(currentScheduleTerm,scheduleTerm,details,ownedCache);
        final java.util.List<String> requested=new ArrayList<>(scheduleTerm!=null?List.of("schedule"):details?List.of("plan"):KINDS);
        for(String job:scheduleJobs.keySet())if(!requested.contains(job))requested.add(job);
        progress.setMax(requested.size());progress.setProgress(0);
        final java.util.Set<String> resolved=new java.util.HashSet<>(),saved=new java.util.HashSet<>();
        final java.util.Map<String,java.util.concurrent.Future<?>> jobs=new java.util.HashMap<>();
        final java.util.Map<String,String> failures=new java.util.concurrent.ConcurrentHashMap<>();
        final int[] remaining={requested.size()};long start=android.os.SystemClock.elapsedRealtime();
        status.setText(scheduleTerm!=null?"正在读取 "+scheduleTerm.label()+" 课表…":details?"正在读取培养计划课程…":"正在并行读取各学期课表、考试、成绩和培养计划…");
        final Runnable advance=()->{
            if(!syncing||isFinishing()||isDestroyed()||nativeGeneration!=token)return;
            progress.setProgress(requested.size()-remaining[0]+1);
            if(--remaining[0]>0){status.setText("正在同步教务 · 已读取 "+saved.size()+" / "+requested.size());return;}
            if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){
                if(!ownerRecoveryAttempted){ownerRecoveryAttempted=true;verifyOwnerBeforeSync();return;}
                setUnavailable("学校登录状态已改变，请重新认证。");return;
            }
            android.util.Log.i("UniOnePerf","registrar-native elapsed="+(android.os.SystemClock.elapsedRealtime()-start)+"ms complete-sections="+nativeSaved.size()+" partial-sections="+(saved.size()-nativeSaved.size()));
            finishDirect(requested,details,failures);
        };
        final java.util.function.BiConsumer<String,JSONObject> collect=(kind,value)->{
            if(!syncing||isFinishing()||isDestroyed()||nativeGeneration!=token||!resolved.add(kind))return;
            if(value==null){advance.run();return;}
            Repository.IO.execute(()->{
                String section=scheduleJobs.containsKey(kind)?"schedule":kind;
                AcademicTerm term=scheduleJobs.getOrDefault(kind,requestedScheduleTerm);
                boolean accepted=accept(section,value.toString(),term,currentScheduleTerm,()->currentRead(token,jar,baseline));
                handler.post(()->{
                    if(!syncing||isFinishing()||isDestroyed()||nativeGeneration!=token)return;
                    if(accepted){if(saved.add(kind))savedSections++;if(RegistrarPlanDirect.sectionComplete(section,value,details||section.equals("plan")))nativeSaved.add(kind);else failures.put(kind,"partial");}else failures.put(kind,"cache");
                    advance.run();
                });
            });
        };
        for(String kind:requested){
            java.util.concurrent.Future<?> job=directIO.submit(()->{
                // Start the deadline when the executor actually begins this
                // request, not while additional semester jobs wait in the queue.
                if(!syncing||nativeGeneration!=token||Thread.currentThread().isInterrupted())return;
                handler.postDelayed(()->{if(!syncing||isFinishing()||nativeGeneration!=token||resolved.contains(kind))return;java.util.concurrent.Future<?> pending=jobs.get(kind);failures.putIfAbsent(kind,"timeout");if(pending!=null)pending.cancel(true);collect.accept(kind,null);},kind.equals("plan")?40000L:scheduleJobs.containsKey(kind)?35000L:22000L);
                JSONObject result=null;
                String section=scheduleJobs.containsKey(kind)?"schedule":kind;
                try{RegistrarDirect.ReadQuery query=()->section.equals("plan")?RegistrarPlanDirect.read(jar::getCookie,baseline,ua):RegistrarDirect.read(section,scheduleJobs.getOrDefault(kind,otherQueryTerm),jar::getCookie,baseline,ua);result=details||section.equals("plan")?query.read():RegistrarDirect.retryRead(query);}
                catch(Exception e){String code=RegistrarDirect.safeDiagnostic(RegistrarDirect.diagnosticCode(e));failures.putIfAbsent(kind,code);android.util.Log.i("UniOnePerf","registrar-"+kind+" native-failure="+code);}
                JSONObject value=result;handler.post(()->collect.accept(kind,value));
            });
            jobs.put(kind,job);nativeCalls.add(job);
        }
    }

    private void finishDirect(List<String> requested,boolean details,java.util.Map<String,String> failures){
        syncing=false;if(fox!=null)fox.active(false);progress.setVisibility(android.view.View.GONE);
        for(String kind:requested)if(!nativeSaved.contains(kind)){
            String title;
            if(kind.startsWith("schedule@")){
                AcademicTerm term=AcademicTerm.identify(kind.substring("schedule@".length()));
                title=(term==null?"":term.label()+" ")+"课表";
            }else title=NAMES.get(KINDS.indexOf(kind));
            missing.add(title+"（"+RegistrarDirect.failureLabel(failures.getOrDefault(kind,"io_other"))+"；诊断码 "+RegistrarDirect.safeDiagnostic(failures.getOrDefault(kind,"io_other"))+"）");
        }
        if(savedSections>0)setResult(RESULT_OK,ownerResult());
        else setResult(AUTHENTICATED,ownerResult());
        if(missing.isEmpty()){finish();return;}
        read.setVisibility(android.view.View.VISIBLE);read.setEnabled(readReady);retry.setVisibility(android.view.View.VISIBLE);
        status.setText((savedSections>0?"部分内容未更新：":"教务同步失败：")+String.join("、",missing)+"。已有数据已保留。");
    }

    /** A legitimate cookie refresh requires a fresh first-party owner check before accepting records. */
    private boolean reverifyOwnerForRead(String baseline){
        CookieManager jar=CookieManager.getInstance();
        if(verifiedOwner.isEmpty()||!RegistrarDirect.sessionSame(jar::getCookie,baseline))return false;
        if(ownedSession())return true;
        String proof=verifiedOwner;
        if(!verifyExistingOwner(this,proof,baseline,registrarUserAgent))return false;
        if(!proof.equals(verifiedOwner)||!RegistrarDirect.sessionSame(jar::getCookie,baseline))return false;
        ownerSession=baseline;return true;
    }
    private boolean accept(String kind,String value,AcademicTerm requestedScheduleTerm,AcademicTerm currentScheduleTerm,java.util.function.BooleanSupplier validSession){
        if(value==null||"null".equals(value))return false;
        String readSession=CookieManager.getInstance().getCookie(RegistrarDirect.MENU);
        if(!validSession.getAsBoolean()||!reverifyOwnerForRead(readSession)||!validSession.getAsBoolean()){
            android.util.Log.i("UniOnePerf","registrar-"+kind+" save-failure=owner_session");return false;
        }

        try {
                JSONObject capture = new JSONObject(value);
                JSONArray rows = capture.getJSONArray("rows");
                if (!kind.equals(capture.getString("kind"))) return false;
                boolean knownEmpty=rows.length()==0&&capture.optBoolean("empty")&&capture.optBoolean("complete")&&AcademicTerm.identify(capture.optString("term"))!=null;
                boolean planSummary=kind.equals("plan")&&capture.optBoolean("nativePlanSummary")&&capture.optJSONArray("modules")!=null&&capture.optJSONArray("modules").length()>0;
                if(rows.length()==0&&!knownEmpty&&!planSummary)return false;
                AtomicFile file = store();
                JSONObject data = file.getBaseFile().exists()
                        ? new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8)) : new JSONObject();
                if(!sameOwner(data.optString("verifiedOwner"),verifiedOwner)){android.util.Log.i("UniOnePerf","registrar-"+kind+" save-failure=owner_cache");return false;}String studentName=capture.optString("studentName");if(studentName.matches("[一-龥·]{2,8}"))data.put("studentName",studentName);
                if(kind.equals("plan")){
                    if(!planSummary)return false;
                    RegistrarPlanDirect.cachePlan(data,capture);
                }else if(kind.equals("schedule")){
                    if(!ScheduleTermCache.apply(data,capture,requestedScheduleTerm,currentScheduleTerm,System.currentTimeMillis()))return false;
                }else data.put(kind,merge(kind,data.optJSONArray(kind),rows,capture.optBoolean("complete"),capture.optString("term")));
                if((capture.optBoolean("complete")||knownEmpty)&&(!kind.equals("schedule")||currentScheduleTerm.key().equals(capture.optString("term"))))data.put("updated-"+kind,System.currentTimeMillis());
                if(planSummary&&!capture.optBoolean("treePartial"))data.put("updated-plan-summary",System.currentTimeMillis());
                if(!ownedSession()||!validSession.getAsBoolean())return false;
                FileOutputStream output = file.startWrite();
                try {
                    output.write(data.toString().getBytes(StandardCharsets.UTF_8));
                    if(!ownedSession()||!validSession.getAsBoolean()){file.failWrite(output);return false;}
                    file.finishWrite(output);
                } catch (IOException error) {
                    file.failWrite(output);
                    throw error;
                }
                return true;
            } catch (IOException | JSONException e) {
                return false;
            }
    }

    static JSONArray merge(String kind, JSONArray previous, JSONArray incoming) throws JSONException {return merge(kind,previous,incoming,false,"");}
    private static AcademicTerm rowTerm(String kind,JSONObject row){
        AcademicTerm t=Forecast.term(row);if(t==null&&kind.equals("exams")){java.time.Instant time=ExamTime.read(row.optString("time"));if(time!=null)t=AcademicTerm.at(time.atZone(AcademicTerm.SHANGHAI).toLocalDate());}return t;
    }
    static JSONArray merge(String kind,JSONArray previous,JSONArray incoming,boolean complete,String emptyTerm)throws JSONException{
        if(kind.equals("grades"))return GradeAttempts.mergeOfficial(previous,incoming,complete);
        LinkedHashMap<String, JSONObject> records = new LinkedHashMap<>();
        java.util.Set<AcademicTerm> replace=new java.util.HashSet<>();
        if(complete&&(kind.equals("schedule")||kind.equals("exams"))){
            boolean known=true;for(int i=0;i<incoming.length();i++){AcademicTerm t=rowTerm(kind,incoming.getJSONObject(i));if(t==null){known=false;break;}replace.add(t);}
            if(!known)replace.clear();
            if(incoming.length()==0){AcademicTerm t=AcademicTerm.identify(emptyTerm);if(t!=null)replace.add(t);}
        }
        for (JSONArray group : new JSONArray[]{previous, incoming}) {
            if (group == null) continue;
            for (int index = 0; index < group.length(); index++) {
                JSONObject row = group.getJSONObject(index);
                if(group==previous&&replace.contains(rowTerm(kind,row)))continue;
                String key = row.optString("code").isBlank() ? row.getString("name") : row.optString("code");
                if (!kind.equals("plan")) {AcademicTerm parsed=rowTerm(kind,row);key += "/" + (parsed==null?row.optString("term"):parsed.key());}
                if (kind.equals("exams")) key += "/" + row.optString("time");
                if (kind.equals("schedule")) key += "/" + row.optString("meeting") + "/" + row.optString("room");
                if (kind.equals("plan")) key += "/" + row.optString("requirement")+"/"+row.optString("module");
                records.put(key, row);
            }
        }
        return new JSONArray(records.values());
    }

    @Override public void onBackPressed() {
        finish();
    }

    @Override protected void onDestroy() {
        syncing = false;
        nativeGeneration++;for(var f:nativeCalls)f.cancel(true);nativeCalls.clear();directIO.shutdownNow();
        handler.removeCallbacksAndMessages(null);
        if (web != null) {
            web.stopLoading();
            web.destroy();
        }
        super.onDestroy();
    }
}







