package org.unione.app;

import android.app.Activity;
import android.os.Bundle;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class PlatformActivity extends Activity {
    private static final String USST = "https://1906.usst.edu.cn";
    private static final String CX = "https://i.chaoxing.com/";
    private static boolean profileSet;
    private static final int POLLS = 16;
    static final int LOGIN_SEEN = RESULT_FIRST_USER + 1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Page> pages = new ArrayDeque<>();
    private final JSONArray items = new JSONArray();
    private final LinkedHashSet<String> missing = new LinkedHashSet<>();
    private WebView web;
    private CampusSignIn campusSignIn;
    private TextView status;
    private Button action;
    private boolean officialError;
    private ProgressBar progress;
    private FoxPanel fox;
    private boolean syncing;
    private boolean schoolEntryVisited;
    private boolean awaitingSchoolAuth;
    private int schoolCourseRequests,pageTimeout;
    private int finishedPages;
    private final JSONObject pendingCourses=new JSONObject();
    private final LinkedHashMap<String,CxCandidate> cxCandidates=new LinkedHashMap<>();
    private boolean cxListStarted,cxClassified;
    private boolean cxListComplete=true;
    private record CxCandidate(String id,String title,String url,AcademicTerm term){}
    private final Set<String> pagination=new HashSet<>();
    private final Set<String> retries=new HashSet<>();
    private boolean usst;
    private boolean sessionExpired;
    private AcademicTerm term;
    private boolean authenticatedPage,autoSyncStarted;
    private Page reading;
    private int generation;
    private final Set<String> directTried=new HashSet<>();
    private final List<java.util.concurrent.Future<?>> nativeCalls=new ArrayList<>();
    private record Page(String kind, String url, String id, String course, String origin) {}

    public static class School extends PlatformActivity {}
    public static class Chaoxing extends PlatformActivity {}

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        usst = this instanceof School;
        if (!profileSet) {
            WebProfiles.prepare(usst);
            profileSet = true;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(dp(16), dp(9), dp(16), dp(5));
        Button back = toolbarButton("返回", false);
        back.setOnClickListener(v -> closePage());
        bar.addView(back);
        action = toolbarButton("刷新任务", true);
        action.setOnClickListener(v -> {
            if (officialError) openLogin();
            else sync();
        });
        LinearLayout.LayoutParams actionSpace = new LinearLayout.LayoutParams(0, -2, 1);
        actionSpace.setMarginStart(dp(10));
        bar.addView(action, actionSpace);
        root.addView(bar);
        status = new TextView(this);
        status.setPadding(dp(17), dp(5), dp(17), dp(10));
        status.setTextColor(getColor(R.color.muted));
        status.setTextSize(14);
        status.setText(usst ? "请在学校官方页面登录。"
                : "请在学习通官方页面登录。");
        root.addView(status);
        progress = new SoftProgress(this);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(-1, -2));
        if (usst) campusSignIn = new CampusSignIn(this, root, () -> campusSignIn.submit(web, status));
        web = new WebView(this);
        Chrome.progress(root,web);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setSupportMultipleWindows(false);
        web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, !usst);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){
                if(view==web){
                    web=null;syncing=false;awaitingSchoolAuth=false;++generation;++pageTimeout;
                    handler.removeCallbacksAndMessages(null);
                    for(var future:nativeCalls)future.cancel(true);nativeCalls.clear();
                    WebRendererRecovery.dispose(view);
                    setResult(RESULT_CANCELED);
                    Toast.makeText(PlatformActivity.this,"同步暂时中断，请稍后重试",Toast.LENGTH_LONG).show();
                    finish();
                }else WebRendererRecovery.dispose(view);
                return true;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri destination = request.getUrl();
                String path = destination.getPath();
                if (usst && "http".equals(destination.getScheme())
                        && "ehall.usst.edu.cn".equals(destination.getHost())
                        && destination.getUserInfo() == null && "GET".equals(request.getMethod())
                        && path != null && path.startsWith("/amp-auth-adapter/")) {
                    view.loadUrl(destination.buildUpon().scheme("https").build().toString());
                    return true;
                }
                if (allowed(destination)) return false;
                if (!syncing) showOfficialError();
                return true;
            }

            @Override public void onPageFinished(WebView view, String url) {
                if(syncing&&usst&&reading!=null&&campusSignIn!=null){
                    if(CampusSignIn.officialForm(url)){
                        // A clean install can reach a legitimate second authorization for this service.
                        // Try the existing SSO first; show the genuine authentication step only if it remains.
                        awaitingSchoolAuth=true;++generation;++pageTimeout;
                        handler.postDelayed(()->{
                            if(!syncing||!awaitingSchoolAuth||!CampusSignIn.officialForm(web.getUrl()))return;
                            fox.active(false);progress.setVisibility(View.GONE);
                            campusSignIn.arrive(view,status);
                        },1800);return;
                    }
                    if(awaitingSchoolAuth){
                        Uri u=Uri.parse(url);
                        if("1906.usst.edu.cn".equals(u.getHost())){
                            awaitingSchoolAuth=false;
                            campusSignIn.hide(view);view.setVisibility(View.INVISIBLE);
                            fox.active(true);progress.setVisibility(View.VISIBLE);armTimeout(reading);
                        }else return; // authorized redirect still travelling
                    }
                }
                if (!syncing && campusSignIn != null) {
                    if (CampusSignIn.officialForm(url)) {
                        campusSignIn.arrive(view, status);
                        return;
                    }
                    campusSignIn.hide(view);
                }
                if (!syncing && !officialError) {
                    Uri current = Uri.parse(url);
                    String host = current.getHost();
                    String path = current.getPath();
                    authenticatedPage |= usst
                            ? "1906.usst.edu.cn".equals(host) && "/user/index".equals(path)
                            : "i.chaoxing.com".equals(host) && "/base".equals(path);
                    if (authenticatedPage) status.setText("已登录，可以刷新任务。");
                    if(!usst&&!autoSyncStarted&&getIntent().getBooleanExtra("syncAfterLogin",false)&&allowed(current)&&"i.chaoxing.com".equals(host)){
                        if("/base".equals(path)){autoSyncStarted=true;sync();return;}
                        // Existing mobile sessions can land on the account home instead of /base.
                        // Require the observed account and course-navigation labels, and no password input.
                        view.evaluateJavascript("""
                            (()=>{const t=document.body?.innerText||"";return !document.querySelector('input[type=password]')&&t.includes('Account')&&t.includes('课程')&&t.includes('首页');})()
                            """,value->{if(!syncing&&!autoSyncStarted&&"true".equals(value)&&!isFinishing()){authenticatedPage=true;autoSyncStarted=true;sync();}});
                    }
                }
                if (syncing && reading != null && !url.equals("about:blank")) {
                    int visit = ++generation;
                    poll(reading, visit, 0);
                }
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    if (syncing&&!awaitingSchoolAuth) failPage();
                    else showOfficialError();
                }
            }

            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse error) {
                if (request.isForMainFrame()) {
                    if (syncing&&!awaitingSchoolAuth) failPage();
                    else showOfficialError();
                }
            }
        });
        Chrome.install(this,root);
        fox=new FoxPanel(this,usst?"正在同步一网畅学":"正在同步学习通",status,progress);
        if (getIntent().getBooleanExtra("clear", false)) {
            CookieManager.getInstance().removeAllCookies(ignored -> {
                WebStorage.getInstance().deleteAllData();
                if(web!=null)web.clearCache(true);
                CookieManager.getInstance().flush();
                setResult(RESULT_OK);
                finish();
            });
        } else if (getIntent().getBooleanExtra("sync", false)) sync();
        else if (getIntent().hasExtra("url") && allowed(Uri.parse(getIntent().getStringExtra("url"))))
            web.loadUrl(getIntent().getStringExtra("url"));
        else openLogin();

    }

    private int dp(int points) {
        return Math.round(points * getResources().getDisplayMetrics().density);
    }

    private Button toolbarButton(String text, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(15);
        button.setSingleLine();
        button.setAllCaps(false);
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setTextColor(primary ? getColor(R.color.on_primary) : getColor(R.color.accent));
        button.setStateListAnimator(null);
        button.setElevation(0);
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(getResources().getDimension(R.dimen.button_radius));
        fill.setColor(primary ? getColor(R.color.accent) : getColor(R.color.surface));
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33000000), fill, null));
        return button;
    }

    private void openLogin() {
        if (campusSignIn != null) campusSignIn.hide(web);
        officialError = false;
        action.setText("刷新任务");
        status.setText("正在打开官方页面…");
        web.loadUrl(usst ? USST + "/user/index" : CX);
    }

    private void showOfficialError() {
        officialError = true;
        action.setText("重试");
        status.setText("无法打开官方页面。请检查网络后重试。");
    }

    private boolean allowed(Uri uri) {
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null || uri.getUserInfo() != null) return false;
        String domain = usst ? "usst.edu.cn" : "chaoxing.com";
        return host.equals(domain) || host.endsWith("." + domain);
    }

    private void sync() {
        if (syncing) return;
        syncing = true;
        term = AcademicTerm.now();
        action.setVisibility(View.GONE);
        fox.active(true);
        progress.setVisibility(View.VISIBLE);
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            progress.setAlpha(0f);
            progress.animate().alpha(1f).setDuration(180).start();
        }
        web.setVisibility(View.INVISIBLE);
        web.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
        if (!usst) {
            java.util.regex.Matcher chrome = java.util.regex.Pattern.compile("Chrome/[0-9.]+")
                    .matcher(web.getSettings().getUserAgentString());
            if (chrome.find()) {
                web.getSettings().setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) "
                        + "AppleWebKit/537.36 (KHTML, like Gecko) " + chrome.group() + " Safari/537.36");
                web.getSettings().setUseWideViewPort(true);
            }
        }
        CookieManager.getInstance().flush();
        pages.add(usst ? new Page("schoolCourses", USST + "/user/courses", "", "", "")
                : new Page("cxHome", CX, "", "", ""));
        if(!startDirectSchoolRoster()&&!startDirectCxRoster())next();
    }

    /** Provider's own roster JSON is the preferred Chaoxing initial read. Older
     * page enumeration remains fallback on non-success/incomplete response. */
    private boolean startDirectSchoolRoster(){
        if(!usst||pages.peek()==null||!"schoolCourses".equals(pages.peek().kind()))return false;
        final CookieManager jar=CookieManager.getInstance();final String route=USST+"/api/my-courses",baseline;try{baseline=jar.getCookie(route);}catch(RuntimeException unavailable){return false;}
        if(baseline==null||baseline.isBlank())return false;final Page fallback=pages.peek();int token=++generation;reading=null;boolean[] ended={false};JSONObject[] result={null};
        status.setText("正在直连读取一网畅学课程…");
        Runnable finish=()->{if(ended[0]||!syncing||isFinishing()||generation!=token)return;ended[0]=true;for(var f:nativeCalls)f.cancel(true);nativeCalls.clear();
            boolean same;try{same=baseline.equals(jar.getCookie(route));}catch(RuntimeException unavailable){same=false;}if(!same){abortChangedSession("校园登录会话已改变");return;}
            if(result[0]!=null&&!result[0].optBoolean("partial",true)&&result[0].optJSONArray("rows")!=null&&result[0].optJSONArray("rows").length()>0)try{pages.removeFirst();consume(fallback,result[0]);finishedPages++;android.util.Log.i("UniOnePerf","school-roster native complete");next();return;}catch(JSONException|RuntimeException invalid){pages.clear();while(workRoster.length()>0)workRoster.remove(workRoster.length()-1);pages.add(fallback);}
            android.util.Log.i("UniOnePerf","school-roster web fallback");next();};
        nativeCalls.add(SchoolDirectHomework.run(()->{JSONObject value=null;try{value=SchoolDirectRoster.read(term);}catch(Exception ignored){}JSONObject capture=value;handler.post(()->{if(ended[0]||generation!=token)return;result[0]=capture;finish.run();});}));handler.postDelayed(finish,4000);return true;
    }
    private boolean startDirectCxRoster(){
        if(usst||pages.peek()==null||!"cxHome".equals(pages.peek().kind()))return false;
        CookieManager jar=CookieManager.getInstance();String session,scope;try{session=jar.getCookie(CxDirectRoster.URL);scope=CxNativeDrafts.scope(this);}catch(RuntimeException unavailable){return false;}
        if(session==null||session.isBlank()||scope.isBlank())return false;
        final JSONArray prior;try{String saved=getIntent().getStringExtra("priorCxRoster");prior=new JSONArray(saved==null?"[]":saved);}catch(JSONException malformed){return false;}
        final Page fallback=pages.peek();int token=++generation;long deadline=System.nanoTime()+6_000_000_000L;boolean[] ended={false};CxDirectRoster.Result[] result={null};reading=null;
        status.setText("正在直连读取学习通课程…");
        Runnable finish=()->{if(ended[0]||!syncing||isFinishing()||generation!=token)return;ended[0]=true;for(var f:nativeCalls)f.cancel(true);nativeCalls.clear();
            if(!cxUnchanged(scope,jar,CxDirectRoster.URL,session)){abortChangedSession("学习通会话已改变");return;}
            if(result[0]!=null&&!result[0].partial())try{pages.removeFirst();cxListStarted=true;consume(new Page("cxCourses",CxDirectRoster.URL,"","",""),new JSONObject().put("rows",result[0].rows()).put("partial",false));finishedPages++;android.util.Log.i("UniOnePerf","cx-roster native complete");next();return;}catch(JSONException|RuntimeException invalid){cxListStarted=false;cxCandidates.clear();pages.clear();pages.add(fallback);}
            android.util.Log.i("UniOnePerf","cx-roster web fallback");next();};
        nativeCalls.add(SchoolDirectHomework.run(()->{CxDirectRoster.Result value=null;CxDirectRoster.Trace trace=new CxDirectRoster.Trace();try{value=CxDirectRoster.fetch(deadline,url->cxCookie(scope,jar,CxDirectRoster.URL,session,url),prior,trace);value=CxDirectRoster.fetchAliases(value,deadline,url->cxCookie(scope,jar,CxDirectRoster.URL,session,url),getIntent().getStringArrayListExtra("currentCourseNames"),term,trace);}catch(Exception ignored){}android.util.Log.i("UniOnePerf","cx-roster shape="+trace.summary());CxDirectRoster.Result capture=value;handler.post(()->{if(ended[0]||generation!=token)return;result[0]=capture;finish.run();});}));
        handler.postDelayed(finish,6100);return true;
    }

    private void next() {
        if(!usst&&cxListStarted&&!cxClassified&&(pages.peek()==null||!pages.peek().kind().equals("cxCourses"))){
            cxClassified=true;
            if(!sessionExpired)classifyCxCourses();
        }
        if(startNativeBatch()||startDirectSchoolNotices()||startDirectCxNotices()||startCxNativeFrame())return;
        reading = pages.poll();
        if (reading == null) {
            saveResult();
            return;
        }
        int total=finishedPages+pages.size()+1;
        if (usst && total>1) {
            progress.setIndeterminate(false);
            progress.setMax(total);
            progress.setProgress(finishedPages,true);
        }
        status.setText(reading.course().isEmpty() ? "正在读取课程…" : (usst? (finishedPages+1)+" / "+total+"    ":"正在读取 · ") + reading.course().replaceFirst("[(]20[0-9]{2}-20[0-9]{2}-[12][)]-.*$",""));
        finishedPages++;
        int visit = ++generation;
        Page page = reading;
        if (!allowed(Uri.parse(page.url()))) {
            failPage();
            return;
        }
        if(usst&&page.kind().equals("schoolCourses")&&!schoolEntryVisited){
            schoolEntryVisited=true;web.loadUrl(USST+"/user/index");
        }else web.loadUrl(page.url());
        armTimeout(page);
    }
    /** First sync also avoids rendering every school homework page one by one.
     * Work lists are bounded to three concurrent reads, and all unsupported pages
     * keep their existing WebView fallback. Authentication and notices still use
     * the existing official workflow. No incomplete list is treated as empty. */
    private boolean startDirectCxNotices(){
        Page p=pages.peek();if(usst||p==null||!"cxGlobalNotices".equals(p.kind()))return false;
        pages.poll();reading=null;int token=++generation;++pageTimeout;boolean[] ended={false};CxDirectNotices.Result[] result={null};
        final JSONArray roster;try{roster=new JSONArray(workRoster.toString());}catch(JSONException malformed){missing.add("学习通通知未更新");next();return true;}
        JSONObject first=roster.optJSONObject(0);if(first==null){missing.add("学习通通知未更新");next();return true;}
        final String origin=first.optString("url"),scope=CxNativeDrafts.scope(this),session;final CookieManager jar=CookieManager.getInstance();try{session=jar.getCookie(origin);}catch(RuntimeException e){missing.add("学习通通知未更新");next();return true;}
        if(scope.isBlank()||session==null||session.isBlank()){missing.add("学习通通知未更新");next();return true;}
        status.setText("正在直连读取学习通通知…");long start=android.os.SystemClock.elapsedRealtime();
        Runnable finish=()->{if(ended[0]||!syncing||isFinishing()||generation!=token)return;ended[0]=true;for(var f:nativeCalls)f.cancel(true);nativeCalls.clear();
            if(!cxUnchanged(scope,jar,origin,session)){abortChangedSession("学习通会话已改变");return;}
            boolean complete=result[0]!=null&&!result[0].partial();try{if(complete)for(int i=0;i<roster.length();i++){JSONObject course=roster.getJSONObject(i);JSONArray rows=new JSONArray();for(int j=0;j<result[0].rows().length();j++){JSONObject row=result[0].rows().getJSONObject(j);if(course.optString("id").equals(row.optString("courseId")))rows.put(row);}
                consume(new Page("cxNotices",CxDirectNotices.URL,course.optString("id"),course.optString("course"),course.optString("url")),new JSONObject().put("rows",rows).put("partial",result[0].partial()));}}catch(Exception bad){complete=false;}
            if(!complete){for(int i=roster.length()-1;i>=0;i--){JSONObject course=roster.optJSONObject(i);if(course!=null)pages.addFirst(new Page("cxNoticeCourse",course.optString("url"),course.optString("id"),course.optString("course"),course.optString("url")));}}finishedPages++;android.util.Log.i("UniOnePerf","cx-notices native elapsed="+(android.os.SystemClock.elapsedRealtime()-start)+"ms complete="+complete);next();};
        nativeCalls.add(SchoolDirectHomework.run(()->{CxDirectNotices.Result value=null;try{value=CxDirectNotices.read(roster,url->cxCookie(scope,jar,origin,session,url));}catch(Exception ignored){}CxDirectNotices.Result observed=value;handler.post(()->{if(!ended[0]&&generation==token){result[0]=observed;finish.run();}});}));handler.postDelayed(finish,5500);return true;
    }
    private boolean startDirectSchoolNotices(){
        Page p=pages.peek();if(!usst||p==null||!"schoolNotices".equals(p.kind())||!"course-announcements".equals(p.id())||directTried.contains(p.url()))return false;
        directTried.add(p.url());String auth;try{auth=SchoolDirectRoster.cookie();}catch(RuntimeException e){return false;}
        if(auth==null||auth.isBlank()||workRoster.length()==0)return false;
        final String session=auth;final JSONArray roster;try{roster=new JSONArray(workRoster.toString());}catch(JSONException invalid){return false;}
        pages.poll();reading=null;int token=++generation;++pageTimeout;boolean[] ended={false};SchoolDirectNotices.Result[] value={null};long start=android.os.SystemClock.elapsedRealtime();
        status.setText("正在直连读取课程公告…");
        Runnable finish=()->{if(ended[0]||!syncing||isFinishing()||generation!=token)return;ended[0]=true;for(var f:nativeCalls)f.cancel(true);nativeCalls.clear();
            boolean same;try{same=session.equals(SchoolDirectRoster.cookie());}catch(RuntimeException unavailable){same=false;}if(!same){abortChangedSession("校园登录会话已改变");return;}
            boolean complete=false;try{if(value[0]!=null){consume(p,new JSONObject().put("rows",value[0].rows()).put("partial",value[0].partial()));complete=!value[0].partial();}}catch(Exception invalid){}
            if(!complete)missing.add("部分课程公告未更新");finishedPages++;android.util.Log.i("UniOnePerf","school-course-notices native elapsed="+(android.os.SystemClock.elapsedRealtime()-start)+"ms complete="+complete);next();};
        nativeCalls.add(SchoolDirectHomework.run(()->{SchoolDirectNotices.Result result=null;try{result=SchoolDirectNotices.readAll(roster,session);}catch(Exception ignored){}SchoolDirectNotices.Result observed=result;handler.post(()->{if(!ended[0]&&generation==token){value[0]=observed;finish.run();}});}));handler.postDelayed(finish,6400);return true;
    }
    private boolean startNativeBatch(){
        Page first=pages.peek();if(first==null||!usst||!"schoolWork".equals(first.kind())||directTried.contains(first.url()))return false;
        final String auth;try{auth=SchoolDirectHomework.cookie(first.url());}catch(RuntimeException e){directTried.add(first.url());return false;}
        if(auth==null||auth.isBlank()){directTried.add(first.url());return false;}
        List<Page> batch=new ArrayList<>();while(batch.size()<3&&!pages.isEmpty()){
            Page p=pages.peek();if(!"schoolWork".equals(p.kind())||directTried.contains(p.url())||!SchoolDirectHomework.sameSession(p.url(),auth))break;
            pages.poll();directTried.add(p.url());batch.add(p);
        }
        if(batch.isEmpty())return false;
        reading=null;int token=++generation;++pageTimeout;
        int total=finishedPages+batch.size()+pages.size();progress.setIndeterminate(false);progress.setMax(total);progress.setProgress(finishedPages,true);
        status.setText("并行读取作业…  "+(finishedPages+1)+" / "+total);
        Map<Page,SchoolDirectHomework.Result> responses=new LinkedHashMap<>();int[] pending={batch.size()};boolean[] stopped={false};long start=android.os.SystemClock.elapsedRealtime();
        Runnable finalize=()->{
            if(stopped[0]||!syncing||isFinishing()||generation!=token)return;stopped[0]=true;
            for(var future:nativeCalls)future.cancel(true);nativeCalls.clear();
            if(batch.stream().anyMatch(p->!SchoolDirectHomework.sameSession(p.url(),auth))){abortChangedSession("校园登录会话已改变");return;}
            List<Page> fallback=new ArrayList<>();int received=0;
            for(Page p:batch){SchoolDirectHomework.Result r=responses.get(p);if(r==null||r.partial()){fallback.add(p);continue;}
                try{consume(p,new JSONObject().put("rows",r.rows()).put("partial",false));finishedPages++;received++;}catch(JSONException|IllegalArgumentException e){fallback.add(p);}}
            for(int i=fallback.size()-1;i>=0;i--)pages.addFirst(fallback.get(i));
            android.util.Log.i("UniOnePerf","school-initial native-batch elapsed="+(android.os.SystemClock.elapsedRealtime()-start)+"ms fallback="+(!fallback.isEmpty()));next();
        };
        for(Page p:batch){nativeCalls.add(SchoolDirectHomework.run(()->{
            SchoolDirectHomework.Result result=null;try{result=SchoolDirectHomework.readAll(p.url(),auth);}catch(Exception ignored){}
            SchoolDirectHomework.Result done=result;handler.post(()->{if(stopped[0]||!syncing||generation!=token)return;if(done!=null)responses.put(p,done);if(--pending[0]==0)finalize.run();});
        }));}
        handler.postDelayed(finalize,6000);return true;
    }

    /** First-time Chaoxing task reads follow the same exact, bounded GET path
     * after the official roster/term match, and fall back to the established UI. */
    private boolean startCxNativeFrame(){
        Page p=pages.peek();if(p==null||usst||!"cxWorkFrame".equals(p.kind())||directTried.contains(p.url())||!CxWorkRefreshService.validAuthorizedOrigin(Uri.parse(p.url()))||CxDirectWorkList.courseIdentity(p.url())==null)return false;
        directTried.add(p.url());final String scope;try{scope=CxNativeDrafts.scope(this);}catch(RuntimeException unavailable){return false;}if(scope.isBlank())return false;
        CookieManager jar=CookieManager.getInstance();final String baseline;try{baseline=jar.getCookie(p.url());}catch(RuntimeException unavailable){return false;}if(baseline==null||baseline.isBlank())return false;
        final String ua=web.getSettings().getUserAgentString();pages.poll();reading=null;int token=++generation;++pageTimeout;
        status.setText("正在读取 · "+p.course());long start=android.os.SystemClock.elapsedRealtime();long deadline=System.nanoTime()+6_000_000_000L;
        boolean[] ended={false};CxDirectWorkList.ListResult[] result={null};
        Runnable finish=()->{
            if(ended[0]||!syncing||isFinishing()||generation!=token)return;ended[0]=true;
            for(var future:nativeCalls)future.cancel(true);nativeCalls.clear();
            if(!cxUnchanged(scope,jar,p.url(),baseline)){abortChangedSession("学习通会话已改变");return;}
            boolean accepted=false;
            if(result[0]!=null&&(!result[0].partial()||result[0].rows().size()>0))try{
                JSONArray rows=new JSONArray();for(CxDirectWorkList.Row row:result[0].rows())rows.put(new JSONObject().put("id",row.id()).put("title",row.title()).put("status",row.status()).put("date",row.date()).put("deadlineEstimated",row.deadlineEstimated()).put("readOnly",result[0].partial()));
                consume(new Page("cxWork",p.url(),p.id(),p.course(),p.url()),new JSONObject().put("rows",rows).put("partial",result[0].partial()));
                recordCxCourse(p.id(),p.course(),p.url());finishedPages++;accepted=true;
            }catch(JSONException|IllegalArgumentException ignored){}
            if(!accepted)pages.addFirst(p);
            android.util.Log.i("UniOnePerf","cx-initial native elapsed="+(android.os.SystemClock.elapsedRealtime()-start)+"ms fallback="+(!accepted));next();
        };
        nativeCalls.add(SchoolDirectHomework.run(()->{
            CxDirectWorkList.ListResult observed=null;CxDirectWorkFetch.Trace trace=new CxDirectWorkFetch.Trace();try{observed=CxDirectWorkFetch.fetch(p.url(),deadline,url->cxCookie(scope,jar,p.url(),baseline,url),ua,trace);}catch(Exception ignored){}android.util.Log.i("UniOnePerf","cx-initial shape="+trace.summary());
            CxDirectWorkList.ListResult capture=observed;handler.post(()->{if(ended[0]||generation!=token)return;result[0]=capture;finish.run();});
        }));handler.postDelayed(finish,6100);return true;
    }

    private String cxCookie(String scope,CookieManager jar,String origin,String baseline,String dest){try{if(!cxUnchanged(scope,jar,origin,baseline))return null;String cookie=jar.getCookie(dest);return CxSessionGuard.destinationAllowed(CxSessionGuard.capture(baseline),cookie)?cookie:null;}catch(RuntimeException unavailable){return null;}}
    private boolean cxUnchanged(String scope,CookieManager jar,String origin,String cookie){try{return CxNativeDrafts.current(this,scope)&&CxSessionGuard.sameAccount(cookie,jar.getCookie(origin));}catch(RuntimeException unavailable){return false;}}
    private void abortChangedSession(String reason){
        sessionExpired=true;pages.clear();while(items.length()>0)items.remove(items.length()-1);while(workRoster.length()>0)workRoster.remove(workRoster.length()-1);missing.add(reason);saveResult();
    }
    private void armTimeout(Page page){
        int token=++pageTimeout;
        handler.postDelayed(()->{if(syncing&&reading==page&&!awaitingSchoolAuth&&token==pageTimeout)failPage();},35000);
    }

    private void poll(Page page, int visit, int attempt) {
        handler.postDelayed(() -> {
            if (!syncing || awaitingSchoolAuth || page != reading || visit != generation) return;
            String current = web.getUrl();
            if (current == null || !allowed(Uri.parse(current))) {
                failPage();
                return;
            }
            String host = Uri.parse(current).getHost();
            if (usst && page.kind().equals("schoolCourses")) {
                if (current.startsWith(USST + "/user/index")) {
                    if(attempt<2){poll(page,visit,attempt+1);return;}
                    if(schoolCourseRequests++>=2){sessionExpired=true;pages.clear();failPage();return;}
                    web.loadUrl(page.url());armTimeout(page);return;
                }
                if (host.equals("ids6.usst.edu.cn") || Uri.parse(current).getPath().contains("/login")) {
                    if (attempt < 5) {
                        poll(page, visit, attempt + 1);
                        return;
                    }
                    if (!schoolEntryVisited) {
                        schoolEntryVisited = true;
                        web.loadUrl(USST + "/user/index");
                        return;
                    }
                }
            }
            if (host.startsWith("passport") || host.equals("ids6.usst.edu.cn") || (usst && Uri.parse(current).getPath().contains("/login"))) {
                sessionExpired = true;
                pages.clear();
                failPage();
                return;
            }
            if (!matchingPage(page, Uri.parse(current))) {
                if (attempt >= POLLS) failPage();
                else poll(page, visit, attempt + 1);
                return;
            }
            web.evaluateJavascript(Operations.apply(PageScripts.forPage("cxNoticeCourse".equals(page.kind())?"cxCourse":page.kind()),getIntent().getStringExtra("rules")==null?"{}":getIntent().getStringExtra("rules")), value -> {
                if (!syncing || awaitingSchoolAuth || page != reading || visit != generation) return;
                if (value == null || "null".equals(value)) {
                    if (attempt >= POLLS) failPage();
                    else poll(page, visit, attempt + 1);
                    return;
                }
                try {
                    consume(page, new JSONObject(value));
                    next();
                } catch (JSONException | IllegalArgumentException e) {
                    failPage();
                }
            });
        }, 450);
    }

    private boolean matchingPage(Page page, Uri current) {
        String path = current.getPath();
        if (path == null) return false;
        return switch (page.kind()) {
            case "schoolCourses" -> path.equals("/user/courses");
            case "schoolWork", "schoolNotices", "cxCourses", "cxWork", "cxNotices" ->
                    path.equals(Uri.parse(page.url()).getPath());
            case "cxHome" -> "i.chaoxing.com".equals(current.getHost()) && path.equals("/base");
            case "cxCourse", "cxNoticeCourse", "cxWorkFrame" -> {Uri expected=Uri.parse(page.url());String currentUrl=current.toString();var identity=CxDirectWorkList.courseIdentity(page.url());yield CxWorkRefreshService.validCourse(current)&&(CxWorkRefreshService.validLegacyOrigin(page.url())&&CxDirectWorkList.courseReadRedirect(page.url(),currentUrl)||Objects.equals(expected.getHost(),current.getHost())&&(page.url().equals(currentUrl)||CxWorkRefreshService.legacyRedirectMatches(page.url(),currentUrl)||identity!=null&&identity.equals(CxDirectWorkList.courseIdentity(currentUrl))));}
            default -> false;
        };
    }

    private void consume(Page page, JSONObject result) throws JSONException {
        if(!usst && result.has("nextPage")){
            String url=result.optString("nextPage");
            Uri from=Uri.parse(page.url()),to=Uri.parse(url);
            if(allowed(to)&&Objects.equals(from.getAuthority(),to.getAuthority())&&Objects.equals(from.getPath(),to.getPath())
                    &&pagination.size()<40&&pagination.add(url)){
                pages.addFirst(new Page(page.kind(),url,page.id(),page.course(),page.origin()));
                if(!page.kind().equals("cxWork")||!result.optBoolean("incomplete"))result.put("partial",false);
            }
        }
        switch (page.kind()) {
            case "cxHome" -> {cxListStarted=true;pages.addFirst(new Page("cxCourses", result.getString("url"), "", "", ""));}
            case "cxNoticeCourse" -> {
                String noticeUrl=result.optString("url");if(noticeUrl.isEmpty())missing.add(page.course()+"（通知）");else pages.addFirst(new Page("cxNotices",noticeUrl,page.id(),page.course(),web.getUrl()));
            }
            case "cxCourse" -> {
                pages.addFirst(new Page("cxWorkFrame", web.getUrl(), page.id(), page.course(), web.getUrl()));
                String noticeUrl = result.optString("url");
                if (noticeUrl.isEmpty()) missing.add(page.course() + "（通知）");
                else pages.addFirst(new Page("cxNotices", noticeUrl, page.id(), page.course(), web.getUrl()));
            }
            case "cxWorkFrame" -> {String canonical=web.getUrl();if(!Objects.equals(CxDirectWorkList.courseIdentity(page.url()),CxDirectWorkList.courseIdentity(canonical)))canonical=page.url();recordCxCourse(page.id(),page.course(),canonical);pages.addFirst(new Page("cxWork", result.getString("url"),page.id(),page.course(),canonical));}
            case "schoolCourses", "cxCourses" -> {
                JSONArray courses = result.getJSONArray("rows");

                if(!usst&&result.optBoolean("partial"))cxListComplete=false;
                if (result.optBoolean("partial")) missing.add("部分课程列表");
                for (int index = 0; index < courses.length(); index++) {
                    JSONObject row = courses.getJSONObject(index);
                    String id = row.getString("id");
                    String title = row.getString("title");
                    String url = row.getString("url");
                    if (usst) {
                        pages.add(new Page("schoolWork", USST + "/course/" + id + "/homework", id, title, url));
                        workRoster.put(new JSONObject().put("id",id).put("course",title).put("url",USST+"/course/"+id+"/homework"));

                    } else {
                        AcademicTerm courseTerm=AcademicTerm.identify(row.optString("termEvidence",title));
                        CxCandidate candidate=new CxCandidate(id,title,url,courseTerm);
                        CxCandidate previous=cxCandidates.get(id);
                        if(previous==null||previous.term()==null&&courseTerm!=null)cxCandidates.put(id,candidate);
                    }
                }
                if (usst&&!workOnly()) {
                    pages.add(new Page("schoolNotices", USST + "/bulletin-list/?type=course",
                            "course-announcements", "课程公告", ""));
                    pages.add(new Page("schoolNotices", USST + "/bulletin-list/?type=org",
                            "platform-announcements", "平台公告", ""));
                }
            }
            default -> {
                JSONArray rows = result.getJSONArray("rows");
                if (result.optBoolean("partial")) missing.add(page.course());
                for (int index = 0; index < rows.length(); index++) {
                    JSONObject row = rows.getJSONObject(index);
                    boolean notice = page.kind().endsWith("Notices");
                    String title = row.getString("title");
                    String id = row.optString("id", title);
                    row.put("id", page.id() + (notice ? "/notice/" : "/work/") + id);
                    row.put("course", row.optString("course", page.course()));
                    row.put("notice", notice);
                    if (!usst) row.put("term", term.key());
                    row.put("url", usst ? page.url() : page.origin());
                    items.put(row);
                }
            }
        }
    }

    private void classifyCxCourses(){
        List<CourseTermMatcher.Course> courses=new ArrayList<>();
        for(CxCandidate c:cxCandidates.values())courses.add(new CourseTermMatcher.Course(c.id(),c.title(),c.term()));
        Map<String,CourseTermMatcher.Decision> decisions=CourseTermMatcher.classify(courses,term,
                getIntent().getStringArrayListExtra("currentCourseNames"),getIntent().getStringArrayListExtra("knownCourseNames"),
                getIntent().getStringArrayListExtra("accepted"),getIntent().getStringArrayListExtra("ignored"),cxListComplete);
        for(CxCandidate c:cxCandidates.values()){
            CourseTermMatcher.Decision decision=decisions.get(c.id());
            if(CourseTermMatcher.sync(decision)){try{recordCxCourse(c.id(),c.title(),c.url());pages.add(new Page("cxWorkFrame",c.url(),c.id(),c.title(),c.url()));}catch(Exception invalid){missing.add("部分学习通课程来源未验证");}}
            else if(decision==CourseTermMatcher.Decision.AMBIGUOUS)missing.add(c.title()+"（同名课程，无法确认学期）");
            else if(decision==CourseTermMatcher.Decision.INCOMPLETE_ROSTER)missing.add(c.title()+"（课程列表不完整，暂不推定学期）");
            else if(decision==CourseTermMatcher.Decision.NEED_REGISTRAR)missing.add("请先同步本学期教务课表，再自动匹配学习通课程");
        }
        if(!workOnly()&&!pages.isEmpty())pages.add(new Page("cxGlobalNotices",CxDirectNotices.URL,"cx-global-notices","课程公告",""));
    }
    private void failPage() {
        if (!syncing || reading == null || awaitingSchoolAuth) return;
        if(!usst&&reading.kind().equals("cxCourses"))cxListComplete=false;
        if(!usst&&!sessionExpired&&reading.kind().equals("cxNotices")&&retries.add(reading.id())){
            pages.addLast(new Page(reading.kind(),reading.url(),reading.id(),reading.course(),reading.origin())); reading=null; ++generation;
            handler.postDelayed(this::next,700);return;
        }
        String name = reading.course();
        if (name.isEmpty()) name = "课程列表";
        else if (reading.kind().endsWith("Notices") || reading.kind().equals("cxCourse")) name += "（通知）";
        else if (reading.kind().endsWith("Work") || reading.kind().equals("cxWorkFrame")) name += "（作业）";
        if (reading.kind().equals("cxCourse") && web.getUrl() != null
                && matchingPage(reading, Uri.parse(web.getUrl()))) {
            pages.addFirst(new Page("cxWorkFrame", web.getUrl(), reading.id(), reading.course(), web.getUrl()));
        }
        missing.add(name);
        web.stopLoading();
        next();
    }

    private void recordCxCourse(String id,String name,String url)throws JSONException{
        var identity=CxDirectWorkList.courseIdentity(url);if(identity==null||!CxWorkRefreshService.validAuthorizedOrigin(Uri.parse(url))||id==null||id.isBlank())throw new IllegalArgumentException("course identity");
        JSONObject row=new JSONObject().put("id",id).put("course",name).put("url",url);
        for(int i=0;i<workRoster.length();i++){JSONObject previous=workRoster.optJSONObject(i);if(previous!=null&&id.equals(previous.optString("id"))){if(!identity.equals(CxDirectWorkList.courseIdentity(previous.optString("url"))))throw new IllegalArgumentException("course identity changed");workRoster.put(i,row);return;}}
        workRoster.put(row);
    }
    private final JSONArray workRoster=new JSONArray();
    private boolean writing;
    private boolean workOnly(){return getIntent().getBooleanExtra("workOnly",false);}
    private void saveResult() {
        writing=true;
        syncing = false;
        Repository.IO.execute(()->{
        String outcome = sessionExpired ? (items.length() > 0 ? "PARTIAL" : "SIGN_IN_REQUIRED")
                : missing.isEmpty() ? "COMPLETE" : items.length() > 0 ? "PARTIAL" : "FAILED";
        try {
            JSONObject data = new JSONObject();
            data.put("workOnly",workOnly());
            if(workRoster.length()>0&&!sessionExpired)data.put("workRoster",workRoster);
            if (!usst && cxClassified && !sessionExpired) data.put("pending",pendingCourses);
            data.put("outcome", outcome);
            data.put("items", items);
            data.put("empty", missing.isEmpty() && items.length() == 0);
            data.put("detail", (sessionExpired ? "请重新登录。" : "")
                    + (missing.isEmpty() ? "" : "未更新：" + String.join("、", missing)));
            android.util.AtomicFile file = new android.util.AtomicFile(new File(getFilesDir(), resultFile(usst)));
            FileOutputStream output = file.startWrite();
            try {
                output.write(data.toString().getBytes(StandardCharsets.UTF_8));
                file.finishWrite(output);
            } catch (IOException e) {
                file.failWrite(output);
                throw e;
            }
            runOnUiThread(()->finishWrite(RESULT_OK));
        } catch (IOException | JSONException e) {
            runOnUiThread(()->finishWrite(RESULT_FIRST_USER));
        }
        });
    }
    private void finishWrite(int code){
        writing=false;
        if(!isDestroyed()&&!isFinishing()){setResult(code);finish();}
    }

    static String resultFile(boolean usst) {
        return usst ? "school-result.json" : "chaoxing-result.json";
    }

    private void closePage() {
        if(writing)return;
        if (!syncing && authenticatedPage) {
            CookieManager.getInstance().flush();
            setResult(LOGIN_SEEN);
        }
        finish();
    }

    @Override public void onBackPressed() {
        if (web!=null && !syncing && !authenticatedPage && web.canGoBack()) web.goBack();
        else closePage();
    }

    @Override protected void onDestroy() {
        syncing = false;
        for(var future:nativeCalls)future.cancel(true);nativeCalls.clear();
        handler.removeCallbacksAndMessages(null);
        if(web!=null){web.stopLoading();web.destroy();web=null;}
        super.onDestroy();
    }
}
















