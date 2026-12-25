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
    private boolean authenticated; private boolean ownerChanged,ownerUnknown,ownerMigrated; private volatile String verifiedOwner="",ownerSession="";
    private String menuUrl;
    private ProgressBar progress;
    private FoxPanel fox;
    private boolean navigationFailed;
    private boolean syncing;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final List<String> KINDS = List.of("schedule", "exams", "grades", "plan");
    private static final List<String> NAMES = List.of("课表", "考试", "成绩", "培养计划");
    private final List<String> missing = new ArrayList<>();
    private int savedSections;
    private int retriedSection = -1;
    private final java.util.concurrent.ExecutorService directIO=java.util.concurrent.Executors.newFixedThreadPool(3);
    private final java.util.Set<String> nativeSaved=new java.util.HashSet<>();
    private final java.util.List<java.util.concurrent.Future<?>> nativeCalls=new java.util.ArrayList<>();
    private int nativeGeneration; private boolean directPlan,planTried,directPlanFailed,nativePlanTried;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        CampusSignIn.prepareProfile();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        back = new Button(this);
        back.setBackgroundResource(android.R.drawable.list_selector_background);
        back.setTextColor(getColor(R.color.accent));
        back.setStateListAnimator(null);
        back.setText(getIntent().getBooleanExtra("startup", false) ? "稍后登录" : "返回");
        back.setOnClickListener(v -> finish());
        read = new Button(this);
        read.setText("同步教务");
        read.setEnabled(false);
        read.setVisibility(android.view.View.GONE);
        read.setOnClickListener(v -> syncRegistrar());
        retry = new Button(this);
        retry.setText("重新认证");
        retry.setVisibility(android.view.View.GONE);
        retry.setOnClickListener(v -> {
            markOwnerPending();retry.setEnabled(false);
            status.setText("正在重新打开学校认证…");
            CookieManager.getInstance().removeAllCookies(ignored -> {
                CookieManager.getInstance().flush();
                retry.setEnabled(true);
                open();
            });
        });
        bar.addView(back);
        bar.addView(read, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(retry);
        root.addView(bar);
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
        WebSettings settings = web.getSettings();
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
                if (!CampusSignIn.officialForm(url)) view.setAlpha(0f);
                view.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (navigationFailed) return;
                if (CampusSignIn.officialForm(url)) {
                    syncing = false;
                    if(fox!=null)fox.active(false); progress.setVisibility(android.view.View.GONE);
                    view.setAlpha(1f); view.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_AUTO); view.setOnTouchListener(null); campusSignIn.arrive(view, status);
                    return;
                }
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
                        authenticated = true;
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
                    status.setText("正在确认校园登录…"); handler.postDelayed(()->{if(!authenticated && url.equals(view.getUrl())) setUnavailable("未进入本科教务，请重新认证。");},9000);
                }
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {if(directPlan){directPlanFailed=true;return;}setUnavailable("官方教务页面暂时不可达，请重试。");}
            }

            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                       WebResourceResponse error) {
                if (request.isForMainFrame()) {if(directPlan){directPlanFailed=true;return;}setUnavailable("教务页面返回错误，请重试。");}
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
        authenticated=false;menuUrl=null;verifiedOwner="";ownerSession="";nativeGeneration++;
        readReady = false;
        read.setEnabled(false);
        read.setVisibility(android.view.View.GONE);
        retry.setVisibility(android.view.View.GONE);
        status.setText("正在打开学校统一认证…");
        web.loadUrl(ENTRY);
    }

    private void setUnavailable(String message) {
        if(!verifiedOwner.isEmpty()&&!ownedSession())markOwnerPending();
        campusSignIn.hide(web);
        syncing = false;
        if(fox!=null)fox.active(false); progress.setVisibility(android.view.View.GONE);
        navigationFailed = true;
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
        missing.clear();
        savedSections = 0;
        retriedSection = -1;
        status.setTextSize(20); status.setTextColor(getColor(R.color.ink)); status.setGravity(android.view.Gravity.CENTER);
        int pad=(int)(24*getResources().getDisplayMetrics().density); status.setPadding(pad,pad*2,pad,pad);
        progress.setIndeterminate(false); progress.setMax(KINDS.size());
        read.setEnabled(false);
        nativeSaved.clear();directPlan=false;planTried=false;directPlanFailed=false;nativePlanTried=false;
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
        return new android.content.Intent().putExtra("ownerChanged",ownerChanged).putExtra("ownerUnknown",ownerUnknown).putExtra("ownerMigrated",ownerMigrated).putExtra("verifiedOwner",verifiedOwner);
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
                if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)||!java.util.Objects.equals(cookie,jar.getCookie(url)))throw new IOException("session");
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
                    boolean changed=false,migrated=false,ok=false;
                    try{
                        AtomicFile f=store();JSONObject data=f.getBaseFile().exists()?new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8)):new JSONObject();
                        boolean hadData=data.length()>0;String prior=data.optString("verifiedOwner"),transition=readOwnerTransition(this).optString("state");
                        changed="changed".equals(transition)||(prior.matches("[a-f0-9]{64}")&&!sameOwner(prior,proof));
                        migrated=!changed&&((hadData&&!prior.matches("[a-f0-9]{64}"))||"migrated".equals(transition));
                        if(changed){if(!writeOwnerTransition("changed",proof))throw new IOException("transition");}
                        else{if(migrated){if(!writeOwnerTransition("migrated",proof))throw new IOException("transition");if(!prior.matches("[a-f0-9]{64}"))data=new JSONObject();}
                        data.put("verifiedOwner",proof);
                        if(!RegistrarDirect.sessionSame(jar::getCookie,baseline))throw new IOException("session");
                        FileOutputStream os=f.startWrite();try{os.write(data.toString().getBytes(StandardCharsets.UTF_8));if(!RegistrarDirect.sessionSame(jar::getCookie,baseline))throw new IOException("session");f.finishWrite(os);ok=true;}catch(Exception e){f.failWrite(os);}}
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

    /** The three read-only JSON queries share only the current official authenticated
     * WebView session, and run concurrently. Failed or incomplete queries fall
     * back to the established school DOM workflow without clearing any cache. */
    private void syncNative(){
        final int token=++nativeGeneration;final CookieManager jar=CookieManager.getInstance();
        final String baseline=jar.getCookie(RegistrarDirect.MENU),ua=web.getSettings().getUserAgentString();
        if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){syncSection(0,0,false,false);return;}
        final java.util.Map<String,JSONObject> results=new java.util.LinkedHashMap<>();final boolean[] ended={false};final int[] remaining={3};long start=android.os.SystemClock.elapsedRealtime();
        status.setText("正在并行读取课表、考试、成绩…");
        final Runnable finish=()->{
            if(ended[0]||!syncing||isFinishing()||nativeGeneration!=token)return;ended[0]=true;
            for(var f:nativeCalls)f.cancel(true);nativeCalls.clear();
            if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){status.setText("登录状态已改变，请重新认证。");setUnavailable("登录状态已改变，请重新认证。");return;}
            Repository.IO.execute(()->{
                final java.util.Set<String> saved=new java.util.HashSet<>();
                for(var e:results.entrySet()){
                    if(!RegistrarDirect.sessionSame(jar::getCookie,baseline))break;
                    if(accept(e.getKey(),e.getValue().toString(),()->RegistrarDirect.sessionSame(jar::getCookie,baseline)))saved.add(e.getKey());
                }
                runOnUiThread(()->{
                    if(!syncing||isFinishing()||isDestroyed()||nativeGeneration!=token)return;
                    if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){setUnavailable("登录状态已改变，请重新认证。");return;}
                    for(String key:saved)if(results.get(key).optBoolean("complete"))nativeSaved.add(key);savedSections+=saved.size();
                    android.util.Log.i("UniOnePerf","registrar-native elapsed="+(android.os.SystemClock.elapsedRealtime()-start)+"ms complete-sections="+nativeSaved.size()+" partial-sections="+(saved.size()-nativeSaved.size()));
                    syncSection(0,0,false,false);
                });
            });
        };
        for(String kind:List.of("schedule","exams","grades")){
            nativeCalls.add(directIO.submit(()->{
                JSONObject read=null;try{read=RegistrarDirect.read(kind,AcademicTerm.now(),jar::getCookie,baseline,ua);}catch(Exception problem){android.util.Log.i("UniOnePerf","registrar-"+kind+" native-failure="+RegistrarDirect.failureCode(problem));}
                JSONObject value=read;handler.post(()->{if(ended[0]||!syncing||nativeGeneration!=token)return;if(value!=null)results.put(kind,value);if(--remaining[0]==0)finish.run();});
            }));
        }
        handler.postDelayed(finish,6500);
    }

    private void syncPlanNative(int index){
        CookieManager jar=CookieManager.getInstance();String baseline=jar.getCookie(RegistrarDirect.MENU),ua=web.getSettings().getUserAgentString();
        if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){syncSection(index,0,false,false);return;}
        final int token=++nativeGeneration;boolean[] ended={false};long start=android.os.SystemClock.elapsedRealtime();status.setText("正在读取培养计划和模块课程…");
        java.util.concurrent.Future<?> job=directIO.submit(()->{
            JSONObject read=null;try{read=RegistrarPlanDirect.read(jar::getCookie,baseline,ua);}catch(Exception e){String message=e.getMessage();String reason=message!=null&&List.of("tree_shape","owner_shape","course_shape","session","http_status","timeout","response_shape").contains(message)?message:RegistrarDirect.failureCode(e);android.util.Log.i("UniOnePerf","registrar-plan native-failure="+reason);}
            JSONObject capture=read;handler.post(()->{
                if(ended[0]||!syncing||nativeGeneration!=token||isFinishing())return;ended[0]=true;
                if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){setUnavailable("登录状态已改变，请重新认证。");return;}
                if(capture==null){syncSection(index,0,false,false);return;}
                Repository.IO.execute(()->{boolean saved=accept("plan",capture.toString(),()->RegistrarDirect.sessionSame(jar::getCookie,baseline));runOnUiThread(()->{
                    if(!syncing||isFinishing()||nativeGeneration!=token)return;
                    if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){setUnavailable("登录状态已改变，请重新认证。");return;}
                    android.util.Log.i("UniOnePerf","registrar-plan native elapsed="+(android.os.SystemClock.elapsedRealtime()-start)+"ms outcome="+(saved?(capture.optBoolean("complete")?"complete":"partial"):"failed"));
                    if(saved){savedSections++;if(capture.optBoolean("complete")){syncSection(index+1,0,false,false);return;}}
                    syncSection(index,0,false,false);
                });});
            });
        });nativeCalls.add(job);
        handler.postDelayed(()->{if(ended[0]||!syncing||nativeGeneration!=token)return;ended[0]=true;job.cancel(true);android.util.Log.i("UniOnePerf","registrar-plan native-failure=watchdog");syncSection(index,0,false,false);},28000);
    }

    private void syncSection(int index, int attempt, boolean opened, boolean queried) {
        if (!syncing || web == null) return;
        if (index == KINDS.size()) {
            syncing = false;
            if(fox!=null)fox.active(false); progress.setVisibility(android.view.View.GONE);
            read.setVisibility(android.view.View.VISIBLE);
            read.setEnabled(readReady);
            if (savedSections > 0) setResult(RESULT_OK,ownerResult());
            if (missing.isEmpty()) {
                finish();
                return;
            }
            status.setText(missing.isEmpty() ? "教务同步完成"
                    : (savedSections > 0 ? "部分内容未更新：" : "教务同步失败：")
                    + String.join("、", missing) + "。已有数据已保留。");
            return;
        }
        String kind = KINDS.get(index); progress.setProgress(index,true);
        if(nativeSaved.contains(kind)){syncSection(index+1,0,false,false);return;}
        if(kind.equals("plan")&&attempt==0&&!nativePlanTried&&authenticated){nativePlanTried=true;syncPlanNative(index);return;}
        // Direct official plan page, bypassing menu construction/click. If the
        // known school table is not present, use the previous navigation route.
        if(kind.equals("plan")&&attempt==0&&!planTried&&authenticated){
            planTried=true;directPlan=true;status.setText("正在同步培养计划…");web.loadUrl(RegistrarDirect.PLAN);
            handler.postDelayed(()->syncSection(index,1,true,false),350);return;
        }
        if(kind.equals("plan")&&planTried&&directPlan&&(attempt>=12||directPlanFailed)){
            directPlan=false;syncSection(index,0,false,false);return;
        }
        if (attempt == 0 && menuUrl != null && !menuUrl.equals(web.getUrl())) {
            web.loadUrl(menuUrl);
            handler.postDelayed(() -> syncSection(index, 1, false, false), 900);
            return;
        }
        status.setText("正在同步" + NAMES.get(index) + "…  " + (index + 1) + " / " + KINDS.size());
        if (attempt >= 28) {
            if (retriedSection != index && menuUrl != null) {
                retriedSection = index;
                web.loadUrl(menuUrl);
                handler.postDelayed(() -> syncSection(index, 1, false, false), 1400);
                return;
            }
            missing.add(NAMES.get(index));
            syncSection(index + 1, 0, false, false);
            return;
        }
        String url = web.getUrl();
        if (url == null || !isRegistrar(Uri.parse(url))) {
            handler.postDelayed(() -> syncSection(index, attempt + 1, opened, queried), 550);
            return;
        }
        web.evaluateJavascript(Operations.apply(RegistrarTables.scriptFor(kind),getIntent().getStringExtra("rules")==null?"{}":getIntent().getStringExtra("rules")), value -> {
            if (!syncing || web == null) return;
            Repository.IO.execute(()->{
                boolean accepted=accept(kind,value);
                runOnUiThread(()->{
                    if(!syncing||web==null||isDestroyed()||isFinishing())return;
            if (accepted) {
                directPlan=false;savedSections++;
                syncSection(index + 1, 0, false, false);
                return;
            }
            if (!opened) {
                web.evaluateJavascript(RegistrarTables.navigation(kind), action -> {
                        handler.postDelayed(() -> syncSection(index, attempt + 1,
                                "\"opened\"".equals(action), false), 550); });
            } else if (!queried && attempt >= 3) {
                web.evaluateJavascript(RegistrarTables.QUERY, action ->
                        handler.postDelayed(() -> syncSection(index, attempt + 1, true, true), 550));
            } else {
                handler.postDelayed(() -> syncSection(index, attempt + 1, true, queried), 550);
            }
                });
            });
        });
    }

    private boolean accept(String kind,String value){return accept(kind,value,this::ownedSession);}
    private boolean accept(String kind,String value,java.util.function.BooleanSupplier validSession){
        if(!ownedSession()||!validSession.getAsBoolean())return false;
        if (value == null || "null".equals(value)) return false;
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
                if(!sameOwner(data.optString("verifiedOwner"),verifiedOwner))return false;String studentName=capture.optString("studentName");if(studentName.matches("[一-龥·]{2,8}"))data.put("studentName",studentName);
                if (capture.has("modules") && capture.getJSONArray("modules").length()>0)
                    data.put("modules",capture.getJSONArray("modules"));
                data.put(kind, merge(kind,data.optJSONArray(kind),rows,capture.optBoolean("complete"),capture.optString("term")));
                if(capture.optBoolean("complete")||knownEmpty)data.put("updated-"+kind,System.currentTimeMillis());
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







