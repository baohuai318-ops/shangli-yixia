package org.unione.app;

import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ResultReceiver;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.net.URI;
import java.net.URLDecoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Quiet, read-only refresh of up to three already-authorized Chaoxing courses. */
public final class CxWorkRefreshService extends Service {
    private static final int MAX_COURSES=3;
    private static final long TIMEOUT_MS=21000,POLL_MS=200,DIRECT_BUDGET_MS=5500,DIRECT_GRACE_MS=400;
    private static final String COURSE_PATH="/mooc2-ans/mycourse/stu";
    private static final String LEGACY_HOST="mooc1-1.chaoxing.com", LEGACY_PATH="/mooc-ans/visit/stucoursemiddle";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final List<Job> jobs=new ArrayList<>();
    private final ExecutorService nativeIo=Executors.newFixedThreadPool(MAX_COURSES,r->{Thread t=new Thread(r,"cx-direct-work");t.setDaemon(true);return t;});
    private ResultReceiver receiver;
    private String batchId="";
    private boolean active,startingBatch,finishingBatch;
    private int latestStartId;

    private static final class Job {
        final String id,name,url;
        final Uri origin;
        String frameHost="",framePath="",canonicalUrl="";
        WebView web;
        Future<?> nativeCall;
        volatile CxSessionGuard.Snapshot sourceAccount;
        volatile CxDirectWorkList.ListResult verifiedBase;
        int generation,repeated;
        boolean done,openRequested,nativeResult,directAttempted,routeCached;
        final CxDirectWorkFetch.Trace nativeTrace=new CxDirectWorkFetch.Trace();
        long startedMs,directMs;
        String nativeScope="",fallbackShape="none";
        JSONObject lastObserved;
        String signature="";
        Job(String id,String name,String url){this.id=id;this.name=name;this.url=url;this.origin=Uri.parse(url);}
    }

    @Override public IBinder onBind(Intent intent){return null;}

    static boolean official(Uri u){
        String host=u.getHost();return "https".equals(u.getScheme())&&u.getUserInfo()==null&&
                (u.getPort()==-1||u.getPort()==443)&&host!=null&&(host.equals("chaoxing.com")||host.endsWith(".chaoxing.com"));
    }
    static boolean validCourse(Uri u){return official(u)&&COURSE_PATH.equals(u.getEncodedPath());}
    static boolean validAuthorizedOrigin(Uri u){return validCourse(u)||validLegacyOrigin(u.toString());}

    // Pure URI checks so the narrowly observed legacy route can be fixture-tested
    // without a WebView. Only course/class identifiers are compared, never logged.
    private static boolean safeUri(URI u,String host,String exactPath){
        return "https".equals(u.getScheme())&&host.equalsIgnoreCase(u.getHost())&&u.getRawUserInfo()==null&&
                (u.getPort()==-1||u.getPort()==443)&&exactPath.equals(u.getRawPath());
    }
    private static String numericParam(URI u,String... names){
        String found="";String raw=u.getRawQuery();if(raw==null)return found;
        for(String field:raw.split("&")){
            int at=field.indexOf('=');String key=decode(at<0?field:field.substring(0,at));
            boolean wanted=false;for(String name:names)if(name.equalsIgnoreCase(key)){wanted=true;break;}
            if(!wanted)continue;
            String val=decode(at<0?"":field.substring(at+1));
            if(!val.matches("[0-9]+")||(!found.isEmpty()&&!found.equals(val)))return null;
            found=val;
        }
        return found;
    }
    private static String decode(String value){try{return URLDecoder.decode(value,"UTF-8");}catch(java.io.UnsupportedEncodingException impossible){throw new IllegalStateException(impossible);}}
    static boolean validLegacyOrigin(String origin){
        try{
            URI u=URI.create(origin);if(!safeUri(u,LEGACY_HOST,LEGACY_PATH))return false;
            String id=numericParam(u,"courseid"),clazz=numericParam(u,"clazzid","classid");
            return id!=null&&!id.isEmpty()&&clazz!=null;
        }catch(RuntimeException invalid){return false;}
    }
    static boolean legacyRedirectMatches(String origin,String target){
        if(!validLegacyOrigin(origin))return false;
        try{
            URI from=URI.create(origin),to=URI.create(target);
            if(!safeUri(to,from.getHost(),COURSE_PATH))return false;
            String fromId=numericParam(from,"courseid"),toId=numericParam(to,"courseid");
            String fromClass=numericParam(from,"clazzid","classid"),toClass=numericParam(to,"clazzid","classid");
            return fromId!=null&&fromId.equals(toId)&&fromClass!=null&&toClass!=null&&
                    (fromClass.isEmpty()||toClass.isEmpty()||fromClass.equals(toClass));
        }catch(RuntimeException invalid){return false;}
    }
    private static String identityParam(Uri u,String... names){try{for(String name:names){String id=u.getQueryParameter(name);if(id!=null&&!id.isEmpty())return id;}return "";}catch(Exception e){return "";}}
    private static boolean legacyPage(Job job,Uri u){return validLegacyOrigin(job.url)&&job.origin.equals(u);}
    private static boolean coursePage(Job job,Uri u){
        if(!validCourse(u))return false;
        if(validLegacyOrigin(job.url)&&CxDirectWorkList.courseReadRedirect(job.url,u.toString()))return true;
        if(!job.origin.getHost().equals(u.getHost()))return false;
        if(validLegacyOrigin(job.url))return legacyRedirectMatches(job.url,u.toString());
        if(job.origin.equals(u))return true;
        String id=identityParam(job.origin,"courseid","courseId"),clazz=identityParam(job.origin,"clazzid","clazzId","classId");
        return id.matches("[0-9]+")&&id.equals(identityParam(u,"courseid","courseId"))&&
                (clazz.isEmpty()||clazz.equals(identityParam(u,"clazzid","clazzId","classId")));
    }
    private static boolean framePage(Job job,Uri u){
        return official(u)&&!job.frameHost.isBlank()&&job.frameHost.equals(u.getHost())&&job.framePath.equals(u.getEncodedPath());
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        latestStartId=startId;
        if(intent==null){if(!active)stopSelfResult(startId);return START_NOT_STICKY;}
        if("CANCEL".equals(intent.getAction())){
            String requested=intent.getStringExtra("batchId");
            if(active&&(requested==null||requested.equals(batchId)))endPending("刷新已取消，保留原有作业。");
            else if(!active)stopSelfResult(startId);return START_NOT_STICKY;
        }
        ResultReceiver requested=intent.getParcelableExtra("receiver");
        String requestedBatch=intent.getStringExtra("batchId");if(requestedBatch==null)requestedBatch="";
        if(requested==null){if(!active)stopSelfResult(startId);return START_NOT_STICKY;}
        if(active){sendDone(requested,requestedBatch,"已有学习通作业正在刷新。");return START_NOT_STICKY;}
        JSONArray courses;
        try{courses=new JSONArray(intent.getStringExtra("courses"));}
        catch(Exception invalid){sendDone(requested,requestedBatch,"无效的课程列表。");stopSelfResult(startId);return START_NOT_STICKY;}
        if(courses.length()<1||courses.length()>MAX_COURSES){sendDone(requested,requestedBatch,"每次只能刷新一至三门已同步课程。");stopSelfResult(startId);return START_NOT_STICKY;}
        receiver=requested;batchId=requestedBatch;active=true;startingBatch=true;finishingBatch=false;jobs.clear();
        Set<String> seen=new HashSet<>();
        for(int i=0;i<courses.length();i++){
            JSONObject course=courses.optJSONObject(i);if(course==null)continue;
            Job job=new Job(course.optString("id"),course.optString("course",course.optString("name")),course.optString("url"));
            if(!job.id.matches("[A-Za-z0-9_-]{1,128}")||job.name.isBlank()||!validAuthorizedOrigin(job.origin)||!seen.add(job.id)){
                sendCourse(job,"FAILED",null,false,"课程来源无效或重复，未读取任何作业。");continue;
            }
            jobs.add(job);
        }
        handler.postDelayed(()->endPending("学习通作业刷新超时，保留原有缓存。"),TIMEOUT_MS);
        try{WebProfiles.prepare(false);for(Job job:jobs)startDirect(job);}
        catch(RuntimeException ignored){endPending("暂时无法读取学习通作业。");}
        startingBatch=false;maybeEnd();return START_NOT_STICKY;
    }

    /** Try the bounded authorized native HTML route before a heavy WebView render. */
    private void startDirect(Job job){
        if(!active||job.done)return;
        job.startedMs=android.os.SystemClock.elapsedRealtime();
        if(CxDirectWorkList.courseIdentity(job.url)==null){startJob(job);return;}
        final String accountScope=CxNativeDrafts.scope(this);
        if(accountScope.isBlank()){startJob(job);return;}
        job.nativeScope=accountScope;job.directAttempted=true;
        final int generation=++job.generation;
        final long deadline=System.nanoTime()+DIRECT_BUDGET_MS*1_000_000L;
        final CookieManager jar=CookieManager.getInstance();
        String defaultAgent=WebSettings.getDefaultUserAgent(this);
        java.util.regex.Matcher chrome=java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(defaultAgent);
        final String userAgent=chrome.find()?"Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "+chrome.group()+" Safari/537.36":defaultAgent;
        job.nativeCall=nativeIo.submit(()->{
            CxDirectWorkList.ListResult result=null;
            try{
                if(CxNativeDrafts.current(this,accountScope)){
                    // Reference UID/_uid is stable across volatile session-cookie
                    // changes. The local scope and exact course/class/cpi remain
                    // mandatory. Credentials only from each exact official URL.
                    CxSessionGuard.Snapshot snapshot=CxSessionGuard.capture(jar.getCookie(job.url));
                    job.sourceAccount=snapshot;
                    if(snapshot!=null){
                        result=CxDirectWorkFetch.fetch(job.url,deadline,ua->{
                            String sourceCookie=jar.getCookie(job.url);
                            if(!CxNativeDrafts.current(this,accountScope)||!CxSessionGuard.sameAccount(snapshot,sourceCookie))return null;
                            String destination=ua.equals(job.url)?sourceCookie:jar.getCookie(ua);
                            return CxSessionGuard.destinationAllowed(snapshot,destination)?destination:null;
                        },userAgent,job.nativeTrace,base->job.verifiedBase=base);
                        if(!sessionCurrent(job,jar)){result=null;job.verifiedBase=null;job.nativeTrace.note("session","changed");}
                    }else job.nativeTrace.note("session","no-source-cookie");
                }else job.nativeTrace.note("session","changed");
            }catch(Exception ignored){job.nativeTrace.note("service","read-failed");}
            CxDirectWorkList.ListResult completed=result;
            handler.post(()->{
                if(!active||job.done||generation!=job.generation)return;
                if(!CxNativeDrafts.current(this,accountScope)){fail(job,"学习通账号已切换。");return;}
                CxDirectWorkList.ListResult available=completed!=null?completed:job.verifiedBase;
                if(available==null){fallBackDirect(job,generation);return;}
                if(!acceptNative(job,available))fallBackDirect(job,generation);
            });
        });
        handler.postDelayed(()->fallBackDirect(job,generation),DIRECT_BUDGET_MS+DIRECT_GRACE_MS);
    }

    private boolean sessionCurrent(Job job,CookieManager jar){
        try{return !job.nativeScope.isBlank()&&CxNativeDrafts.current(this,job.nativeScope)&&CxSessionGuard.sameAccount(job.sourceAccount,jar.getCookie(job.url));}
        catch(RuntimeException unavailable){return false;}
    }
    private boolean acceptNative(Job job,CxDirectWorkList.ListResult result){
        if(result==null||job.sourceAccount==null)return false;
        try{
            JSONArray rows=new JSONArray();
            for(CxDirectWorkList.Row row:result.rows())rows.put(new JSONObject().put("id",row.id())
                    .put("title",row.title()).put("status",row.status()).put("date",row.date()).put("deadlineEstimated",row.deadlineEstimated()).put("readOnly",result.partial()));
            job.nativeResult=true;job.directMs=android.os.SystemClock.elapsedRealtime()-job.startedMs;
            finishJob(job,result.partial()?"PARTIAL":"COMPLETE",rows,!result.partial()&&result.explicitEmpty(),result.partial()?"仅确认了部分当前课程作业，保留其他缓存。":"");
            return true;
        }catch(Exception invalid){return false;}
    }

    private void fallBackDirect(Job job,int token){
        if(!active||job.done||job.generation!=token)return;
        if(!CxNativeDrafts.current(this,job.nativeScope)){job.verifiedBase=null;fail(job,"学习通账号已切换。");return;}
        // The direct list can have been verified before an optional global GET
        // stalls. Commit that exact list now, not a slower redundant WebView.
        CxDirectWorkList.ListResult checkpoint=job.verifiedBase;
        if(checkpoint!=null){
            job.nativeTrace.note("checkpoint","accepted");
            if(acceptNative(job,checkpoint))return;
        }
        if(job.sourceAccount!=null&&!sessionCurrent(job,CookieManager.getInstance())){job.verifiedBase=null;fail(job,"学习通登录会话已改变。");return;}
        job.generation++;
        job.directMs=android.os.SystemClock.elapsedRealtime()-job.startedMs;
        cancelDirect(job);
        startJob(job);
    }
    private void cancelDirect(Job job){Future<?> future=job.nativeCall;job.nativeCall=null;if(future!=null&&!future.isDone())future.cancel(true);}
    private void startJob(Job job){
        if(!active||job.done)return;
        try{
            WebView w=new WebView(this);job.web=w;w.setAlpha(0f);
            w.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));w.layout(0,0,1080,1920);
            WebSettings s=w.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            java.util.regex.Matcher chrome=java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(s.getUserAgentString());
            if(chrome.find())s.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "+chrome.group()+" Safari/537.36");
            s.setUseWideViewPort(true);CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(w,true);
            w.setWebViewClient(new WebViewClient(){
                @Override public boolean onRenderProcessGone(WebView v,android.webkit.RenderProcessGoneDetail detail){
                    if(v==job.web){job.web=null;WebRendererRecovery.dispose(v);fail(job,"同步暂时中断，请稍后重试。");}else WebRendererRecovery.dispose(v);
                    return true;
                }
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){
                    if(!request.isForMainFrame())return false;
                    Uri target=request.getUrl();
                    if("GET".equals(request.getMethod())&&(legacyPage(job,target)||coursePage(job,target)||framePage(job,target)))return false;
                    fail(job,"学习通会话可能失效或课程页面已改变。");return true;
                }
                @Override public void onPageCommitVisible(WebView v,String url){begin(job,url);}
                @Override public void onPageFinished(WebView v,String url){begin(job,url);}
                @Override public void onReceivedError(WebView v,WebResourceRequest request,WebResourceError e){if(request.isForMainFrame())fail(job,"学习通作业页面无法载入。");}
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest request,WebResourceResponse e){if(request.isForMainFrame())fail(job,"学习通作业页面暂不可用。");}
            });w.loadUrl(job.url);
            handler.postDelayed(()->{if(active&&!job.done&&job.web==w)fail(job,"学习通作业刷新超时，已保留原有缓存。");},15000);
        }catch(RuntimeException ignored){fail(job,"暂时无法读取该课程作业。");}
    }

    private void begin(Job job,String url){
        if(!active||job.done||job.web==null)return;
        Uri u=Uri.parse(url==null?"":url);
        if(!legacyPage(job,u)&&!coursePage(job,u)&&!framePage(job,u)){fail(job,"学习通未返回指定课程或已验证作业列表。");return;}
        if(validLegacyOrigin(job.url)&&coursePage(job,u))job.canonicalUrl=u.toString();
        poll(job,++job.generation,0);
    }

    /** Same visible 作业/iframe controls as PageScripts.cxWorkFrame; exports only host and path. */
    static String courseStepScript(){return """
            (()=>{
              const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).display!=='none'&&getComputedStyle(e).visibility!=='hidden';
              const official=u=>u.protocol==='https:'&&!u.username&&!u.password&&(!u.port||u.port==='443')&&(u.hostname==='chaoxing.com'||u.hostname.endsWith('.chaoxing.com'));
              const frames=[...document.querySelectorAll('#frame_content-zy')].filter(visible);
              if(frames.length>1)return {state:'blocked'};
              if(frames.length===1){
                const raw=frames[0].getAttribute('src');
                if(raw)try{const u=new URL(raw,location.href);if(official(u)&&u.pathname!=='/mooc2-ans/mycourse/stu')return {state:'frame',host:u.hostname,path:u.pathname};}catch(e){}
              }
              const tabs=[...document.querySelectorAll('a[title="作业"]')].filter(visible);
              if(tabs.length>1)return {state:'blocked'};
              if(tabs.length===1&&!window.uniOneCxRefreshTab){window.uniOneCxRefreshTab=true;tabs[0].click();return {state:'tab'};}
              return {state:'wait'};
            })()
            """;}

    /** Re-check the exact observed frame route and follow its own current src without returning it. */
    static String openFrameScript(String host,String path){return """
            (()=>{
              const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).display!=='none'&&getComputedStyle(e).visibility!=='hidden';
              const frames=[...document.querySelectorAll('#frame_content-zy')].filter(visible);if(frames.length!==1)return false;
              try{
                 const raw=frames[0].getAttribute('src');if(!raw)return false;const u=new URL(raw,location.href);
                 if(u.protocol!=='https:'||u.username||u.password||(u.port&&u.port!=='443')||u.hostname!==HOST||u.pathname!==PATH)return false;
                 if(!(u.hostname==='chaoxing.com'||u.hostname.endsWith('.chaoxing.com')))return false;
                 location.assign(u.href);return true;
              }catch(e){return false;}
            })()
            """.replace("HOST",JSONObject.quote(host)).replace("PATH",JSONObject.quote(path));}

    /** Reuse the existing list parser and require an explicit visible empty-list message. */
    static String workListScript(){return """
            (()=>{
              const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).display!=='none'&&getComputedStyle(e).visibility!=='hidden';
              const text=e=>(e?.innerText||'').trim();
              const entries=[...document.querySelectorAll('li')].filter(e=>visible(e)&&e.querySelector('.work-icon'));
              const existing=EXISTING;if(!existing||!Array.isArray(existing.rows))return null;
              if(!entries.length){
                const empty=/^(?:(?:暂无|没有)(?:任何|相关|新的)?作业|还未发布作业|No assignments?|No homework)[。！.!]?$/i;
                const marker=[document.body,...document.querySelectorAll('div,p,span')].some(e=>visible(e)&&empty.test(text(e)));
                if(!marker||existing.rows.length||existing.partial)return null;
                return {rows:[],partial:false,explicitEmpty:true};
              }
              let incomplete=!!existing.partial||!!existing.incomplete;
              const map=new Map();
              for(const entry of entries){
                const titleNode=entry.querySelector('.overHidden2'),title=text(titleNode);
                if(!visible(titleNode)||!title){incomplete=true;continue;}
                let id=title;try{const raw=entry.getAttribute('data');const candidate=raw&&new URL(raw,location.href).searchParams.get('workId');if(candidate&&/^[0-9]+$/.test(candidate))id=candidate;}catch(e){}
                const key=id+'\\u0000'+title;const group=map.get(key)||[];group.push(entry);map.set(key,group);
              }
              const rows=[];
              for(const row of existing.rows){
                const candidates=map.get(row.id+'\\u0000'+row.title)||[];
                if(candidates.length!==1){incomplete=true;continue;}
                const entry=candidates[0],status=entry.querySelector('.status'),time=entry.querySelector('.time');
                const t=visible(time)?text(time):'';const dates=t.match(/[0-9]{4}[-./][0-9]{2}[-./][0-9]{2} [0-9]{2}:[0-9]{2}/g);
                const date=dates&&(dates.length===2||/截止|结束|deadline|due|end time/i.test(t))?dates[dates.length-1].replace(/[./]/g,'-'):'';
                const out={id:row.id,title:row.title,status:visible(status)?text(status):'',date};if(!out.status)incomplete=true;
                if(row.detailUrl&&[...entry.querySelectorAll('a[href]')].some(a=>visible(a)&&a.href===row.detailUrl))out.detailUrl=row.detailUrl;
                rows.push(out);
              }
              if(!rows.length)return null;if(rows.length!==entries.length||rows.length!==existing.rows.length)incomplete=true;
              return {rows,partial:incomplete,explicitEmpty:false};
            })()
            """.replace("EXISTING",PageScripts.forPage("cxWork"));}

    private void poll(Job job,int token,long delay){handler.postDelayed(()->{
        if(!active||job.done||job.web==null||token!=job.generation)return;
        Uri u=Uri.parse(job.web.getUrl()==null?"":job.web.getUrl());
        if(framePage(job,u)){readList(job,token);return;}
        if(legacyPage(job,u)){poll(job,token,POLL_MS);return;}
        if(!coursePage(job,u)){fail(job,"学习通会话已改变。");return;}
        if(validLegacyOrigin(job.url))job.canonicalUrl=u.toString();
        if(job.openRequested){poll(job,token,POLL_MS);return;}
        job.web.evaluateJavascript(courseStepScript(),value->{
            if(!active||job.done||job.web==null||token!=job.generation)return;
            try{
                JSONObject step=new JSONObject(value);String state=step.optString("state");
                if("blocked".equals(state)){fail(job,"学习通作业入口不唯一，未读取。");return;}
                if("frame".equals(state)){
                    String host=step.optString("host"),path=step.optString("path");Uri frame=Uri.parse("https://"+host+path);
                    if(path.isBlank()||!path.startsWith("/")||!official(frame)||!host.equals(frame.getHost())||!path.equals(frame.getEncodedPath())||COURSE_PATH.equals(path)){
                        fail(job,"学习通作业框架来源未通过验证。");return;
                    }
                    job.frameHost=host;job.framePath=path;job.openRequested=true;
                    job.web.evaluateJavascript(openFrameScript(host,path),opened->{
                        if(!active||job.done||job.web==null||token!=job.generation)return;
                        if(!"true".equals(opened)){job.openRequested=false;job.frameHost="";job.framePath="";}
                        poll(job,token,POLL_MS);
                    });return;
                }
            }catch(Exception ignored){}poll(job,token,POLL_MS);
        });
    },delay);}

    private void readList(Job job,int token){job.web.evaluateJavascript(workListScript(),value->{
        if(!active||job.done||job.web==null||token!=job.generation)return;
        try{
            JSONObject observation=new JSONObject(value);JSONArray rows=observation.optJSONArray("rows");boolean empty=observation.optBoolean("explicitEmpty");
            if(rows!=null&&(rows.length()>0||empty)){
                String signature=rows.toString()+"/"+observation.optBoolean("partial")+"/"+empty;
                job.repeated=signature.equals(job.signature)?job.repeated+1:1;job.signature=signature;job.lastObserved=observation;
                if(job.repeated>=2){
                    boolean partial=observation.optBoolean("partial");
                    // Cache only a validated official route from a completed read;
                    // future native calls still fetch current real homework data.
                    if(!partial&&job.web!=null&&!job.nativeScope.isBlank()&&CxNativeDrafts.current(this,job.nativeScope))try{
                        CookieManager jar=CookieManager.getInstance();
                        String route=job.web.getUrl();
                        job.fallbackShape=CxDirectWorkList.routeShape(job.url,route);
                        job.routeCached=CxDirectWorkFetch.rememberValidated(job.url,route,u->CxNativeDrafts.current(this,job.nativeScope)?jar.getCookie(u):null);
                    }catch(RuntimeException ignored){}
                    finishJob(job,partial?"PARTIAL":"COMPLETE",rows,empty,"");return;}
            }else{job.repeated=0;job.signature="";}
        }catch(Exception ignored){job.repeated=0;job.signature="";}
        poll(job,token,POLL_MS);
    });}

    private void fail(Job job,String reason){if(job.done)return;JSONArray rows=job.lastObserved==null?null:job.lastObserved.optJSONArray("rows");
        if(rows!=null&&rows.length()>0)finishJob(job,"PARTIAL",rows,false,reason);else finishJob(job,"FAILED",null,false,reason);}
    private void finishJob(Job job,String outcome,JSONArray rows,boolean explicitEmpty,String failure){
        if(job.done)return;
        if(!job.nativeScope.isBlank()&&!(job.sourceAccount==null?CxNativeDrafts.current(this,job.nativeScope):sessionCurrent(job,CookieManager.getInstance()))){
            outcome="FAILED";rows=null;explicitEmpty=false;failure="学习通账号已切换。";job.nativeResult=false;
        }
        job.done=true;job.generation++;
        // Local adb diagnostic only: route, monotonic duration, outcome enum.
        // No account/course IDs, URL, title, cookies, response body or row count.
        if(job.startedMs>0)android.util.Log.d("UniOneCxTiming","route="+(job.nativeResult?"native":job.directAttempted?"fallback":"webview")+
                " elapsedMs="+(android.os.SystemClock.elapsedRealtime()-job.startedMs)+" directMs="+job.directMs+" outcome="+outcome+" routeCached="+job.routeCached+" "+job.nativeTrace.summary()+" fallbackShape="+job.fallbackShape);
        sendCourse(job,outcome,rows,explicitEmpty,failure);close(job);
        if(!startingBatch&&!finishingBatch)maybeEnd();
    }
    private void sendCourse(Job job,String outcome,JSONArray rows,boolean explicitEmpty,String failure){
        if(receiver==null)return;Bundle data=new Bundle();data.putString("event","course");data.putString("batchId",batchId);
        data.putString("id",job.id);data.putString("course",job.name);data.putString("url",job.url);data.putString("outcome",outcome);
        // Local, non-exported ResultReceiver only: old URL keeps merge identity;
        // the observed canonical URL lets our own authorized roster migrate.
        if(!job.canonicalUrl.isBlank())data.putString("canonicalUrl",job.canonicalUrl);
        data.putBoolean("explicitEmpty",explicitEmpty);data.putString("failure",failure);
        data.putString("transport",job.nativeResult?"native":"webview");
        if(rows!=null){data.putString("rows",rows.toString());data.putLong("time",System.currentTimeMillis());}
        receiver.send("COMPLETE".equals(outcome)?1:"PARTIAL".equals(outcome)?2:0,data);
    }
    private static void sendDone(ResultReceiver callback,String batch,String failure){Bundle data=new Bundle();data.putString("event","batchComplete");data.putString("batchId",batch);data.putString("failure",failure);callback.send(3,data);}
    private void close(Job job){cancelDirect(job);job.verifiedBase=null;job.sourceAccount=null;WebView w=job.web;job.web=null;if(w!=null){w.stopLoading();w.destroy();}}
    private void maybeEnd(){if(!active||startingBatch||finishingBatch)return;for(Job j:jobs)if(!j.done)return;endBatch("");}
    private void endPending(String reason){if(!active)return;finishingBatch=true;for(Job j:jobs)if(!j.done)fail(j,reason);endBatch(reason);}
    private void endBatch(String reason){if(!active)return;active=false;handler.removeCallbacksAndMessages(null);ResultReceiver callback=receiver;receiver=null;
        if(callback!=null)sendDone(callback,batchId,reason);jobs.clear();startingBatch=false;finishingBatch=false;stopSelfResult(latestStartId);}
    @Override public void onDestroy(){if(active)endPending("刷新中断，保留原有缓存。");handler.removeCallbacksAndMessages(null);for(Job j:jobs)close(j);nativeIo.shutdownNow();super.onDestroy();}
}
