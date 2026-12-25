package org.unione.app;

import android.app.job.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.util.AtomicFile;
import android.view.View;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import static org.unione.app.SyncState.*;

/**
 * Best-effort periodic read-only refresh. A JobService runs directly inside each
 * platform's existing WebView process; it never tries to start a background Service.
 * Private plan/result files bridge the process boundary. Only the default-process
 * receiver merges app cache and raises assignment notifications.
 */
public abstract class TaskBackgroundJob extends JobService {
    static final String ENABLED="background-auto-update";
    private static final long PERIOD=60*60*1000L;
    private static final int SCHOOL_CAP=24,CX_CAP=3,CONCURRENCY=3,MAX_PLAN=100,MAX_BYTES=512*1024;
    private static final long SCHOOL_LIMIT=60000,CX_LIMIT=22000,PER_COURSE_LIMIT=15000,POLL=300;
    private static final String COURSE_PATH="/mooc2-ans/mycourse/stu";
    private static final String PREFIX="background-work-";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final List<Work> jobs=new ArrayList<>();
    private final JSONArray observations=new JSONArray();
    private JobParameters active;private JSONObject plan;private Source source;private int cursorNext,rosterTotal,plannedCourses,startedCourses,offset;private long startedAt;
    private boolean launching;private long planCheckedAt;private boolean planStillCurrent;private String witnessUrl,witnessCookie,jobScope;
    public static final class School extends TaskBackgroundJob {}
    public static final class Chaoxing extends TaskBackgroundJob {}

    private static AtomicFile file(Context c,Source s,String kind){return new AtomicFile(new File(c.getFilesDir(),PREFIX+kind+"-"+s.name()+".json"));}
    private static JSONObject read(AtomicFile file){
        try{byte[] b=file.readFully();if(b.length>MAX_BYTES)return null;return new JSONObject(new String(b,StandardCharsets.UTF_8));}catch(Exception e){return null;}
    }
    private static boolean write(AtomicFile file,JSONObject body){
        FileOutputStream out=null;
        try{byte[] b=body.toString().getBytes(StandardCharsets.UTF_8);if(b.length>MAX_BYTES)return false;
            out=file.startWrite();out.write(b);file.finishWrite(out);return true;
        }catch(Exception e){if(out!=null)file.failWrite(out);return false;}
    }
    private static int jobId(Source s){return s==Source.USST?62801:62802;}
    private static Class<?> component(Source s){return s==Source.USST?School.class:Chaoxing.class;}
    private static boolean validRow(Source s,JSONObject row){
        if(row==null)return false;
        String id=row.optString("id"),title=row.optString("course"),url=row.optString("url");
        if(title.isBlank()||title.length()>300||url.length()>4096)return false;
        Uri u=Uri.parse(url);
        if(s==Source.USST){
            String path=u.getEncodedPath();if(path==null)return false;
            return id.matches("[0-9]+")&&TaskStatusActivity.validHomeworkUrl(u)&&
                    path.replaceFirst("/$","").equals("/course/"+id+"/homework")&&id.equals(SchoolHomeworkApi.courseId(url));
        }
        return id.matches("[A-Za-z0-9_-]{1,128}")&&CxWorkRefreshService.validCourse(u);
    }
    /** Schedule from the main process after explicit notification opt-in and initial platform sync.
     * Call whenever roster/connection changes; unchanged plans don't reset the system schedule. */
    static boolean schedule(Context c,Source s,JSONArray roster,boolean enabled){
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        if(scheduler==null)return false;
        if(!enabled||!c.getSharedPreferences("platforms",Context.MODE_PRIVATE).getBoolean(ENABLED,false)||s==Source.CHAOXING&&(roster==null||roster.length()==0)){cancel(c,s);return false;}
        JSONArray clean=new JSONArray();Set<String> seen=new HashSet<>();
        try{
            for(int i=0;roster!=null&&i<roster.length()&&clean.length()<MAX_PLAN;i++){
                JSONObject row=roster.optJSONObject(i);if(!validRow(s,row)||!seen.add(row.getString("id")))continue;
                clean.put(new JSONObject().put("id",row.getString("id")).put("course",row.getString("course")).put("url",row.getString("url")));
            }
            if(clean.length()==0&&s==Source.CHAOXING){cancel(c,s);return false;}
            AtomicFile target=file(c,s,"plan");JSONObject old=read(target);
            String term=AcademicTerm.now().key(),generation=UUID.randomUUID().toString(),scope=s==Source.CHAOXING?CxNativeDrafts.scope(c):"";if(s==Source.CHAOXING&&scope.isBlank()){cancel(c,s);return false;}
            if(old!=null&&term.equals(old.optString("term"))&&scope.equals(old.optString("scope"))&&clean.toString().equals(old.optString("roster"))&&!old.optString("generation").isBlank())
                generation=old.optString("generation");
            else if(!write(target,new JSONObject().put("term",term).put("generation",generation).put("scope",scope).put("roster",clean)))return false;
            JobInfo scheduled=scheduler.getPendingJob(jobId(s));if(scheduled!=null&&scheduled.getIntervalMillis()==PERIOD)return true;
            if(scheduled!=null)scheduler.cancel(jobId(s));
            JobInfo info=new JobInfo.Builder(jobId(s),new ComponentName(c,component(s)))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true)
                    .setRequiresStorageNotLow(true).setPeriodic(PERIOD).setPersisted(true).build();
            return scheduler.schedule(info)==JobScheduler.RESULT_SUCCESS;
        }catch(RuntimeException|JSONException e){return false;}
    }
    /** Call on disconnect, logout, opt-out or revoked notification permission. */
    static void cancel(Context c,Source s){
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);if(scheduler!=null)scheduler.cancel(jobId(s));
        file(c,s,"plan").delete();file(c,s,"result").delete();file(c,s,"cursor").delete();
    }
    private static class Work {
        final String id,title,url;
        final Uri origin;
        WebView web;int generation,repeated;java.util.concurrent.Future<?> nativeCall;
        boolean done,openRequested,started,notice;
        String frameHost="",framePath="",signature="";
        JSONObject last;
        int apiPage=1;
        final SchoolPages<JSONObject> schoolPages=new SchoolPages<>();
        Work(JSONObject row){id=row.optString("id");title=row.optString("course");url=row.optString("url");origin=Uri.parse(url);notice=row.optBoolean("notice");}
    }

    @Override public boolean onStartJob(JobParameters parameters){
        if(active!=null||CampusOwnerGate.blocked(this))return false;
        source=this instanceof School?Source.USST:Source.CHAOXING;
        JSONObject p=read(file(this,source,"plan"));
        if(p==null||!AcademicTerm.now().key().equals(p.optString("term")))return false;
        jobScope=p.optString("scope");if(source==Source.CHAOXING&&(jobScope.isBlank()||!CxNativeDrafts.current(this,jobScope)))return false;witnessUrl=null;witnessCookie=null;
        JSONArray roster=p.optJSONArray("roster");if(roster==null||source==Source.CHAOXING&&roster.length()==0)return false;
        // Avoid a second background fetch when the user's main UI is currently visible.
        android.app.ActivityManager am=getSystemService(android.app.ActivityManager.class);
        try{
            if(am!=null)for(android.app.ActivityManager.RunningAppProcessInfo proc:am.getRunningAppProcesses())
                if(getPackageName().equals(proc.processName)&&proc.importance<=android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE)return false;
        }catch(Exception ignored){}
        plan=p;active=parameters;launching=true;planCheckedAt=0;planStillCurrent=true;jobs.clear();while(observations.length()>0)observations.remove(0);
        startedAt=System.currentTimeMillis();rosterTotal=roster.length();startedCourses=0;offset=0;
        JSONObject cur=read(file(this,source,"cursor"));
        if(rosterTotal>0&&cur!=null&&p.optString("generation").equals(cur.optString("generation")))offset=Math.floorMod(cur.optInt("index"),rosterTotal);
        int count=Math.min(source==Source.USST?SCHOOL_CAP:CX_CAP,rosterTotal);plannedCourses=count;cursorNext=offset;
        if(source==Source.USST){
            jobs.add(noticeJob("course-announcements","课程公告","course"));
            jobs.add(noticeJob("platform-announcements","平台公告","org"));
        }
        for(int i=0;i<count;i++){JSONObject row=roster.optJSONObject((offset+i)%rosterTotal);if(validRow(source,row))jobs.add(new Work(row));}
        if(jobs.isEmpty()){active=null;launching=false;return false;}
        handler.postDelayed(()->{if(active!=null){launching=true;for(Work job:jobs)if(!job.done)complete(job,false);launching=false;finish();}},source==Source.USST?SCHOOL_LIMIT:CX_LIMIT);
        try{WebProfiles.prepare(source==Source.USST);if(source==Source.USST){for(Work task:jobs)if(!task.notice){witnessUrl=task.url;break;}if(witnessUrl!=null)witnessCookie=SchoolDirectHomework.cookie(witnessUrl);}}
        catch(RuntimeException ignored){for(Work job:jobs)complete(job,false);}
        launching=false;handler.post(this::pump);return true;
    }
    private static Work noticeJob(String id,String name,String kind){
        try{return new Work(new JSONObject().put("id",id).put("course",name).put("url","https://1906.usst.edu.cn/bulletin-list/?type="+kind).put("notice",true));}
        catch(JSONException impossible){throw new IllegalStateException(impossible);}
    }
    private static boolean validNotice(String id,String url){
        try{
            Uri u=Uri.parse(url);String kind="course-announcements".equals(id)?"course":"platform-announcements".equals(id)?"org":"";
            return !kind.isBlank()&&"https".equals(u.getScheme())&&"1906.usst.edu.cn".equals(u.getHost())&&u.getUserInfo()==null
                    &&(u.getPort()==-1||u.getPort()==443)&&u.getFragment()==null&&"/bulletin-list/".equals(u.getEncodedPath())
                    &&u.getQueryParameterNames().size()==1&&u.getQueryParameters("type").size()==1&&kind.equals(u.getQueryParameter("type"));
        }catch(Exception ignored){return false;}
    }
    private void pump(){
        if(active==null||launching)return;
        launching=true;int running=0;for(Work j:jobs)if(j.started&&!j.done)running++;
        for(Work j:jobs){if(running>=CONCURRENCY)break;if(j.done||j.started)continue;
            j.started=true;if(!j.notice){startedCourses++;if(rosterTotal>0)cursorNext=(offset+startedCourses)%rosterTotal;}
            start(j);if(!j.done)running++;
        }
        launching=false;maybeFinish();
    }
    private boolean current(){
        if(CampusOwnerGate.blocked(this)||active==null||plan==null||!AcademicTerm.now().key().equals(plan.optString("term")))return false;
        try{if(source==Source.CHAOXING&&!CxNativeDrafts.current(this,jobScope))return false;if(source==Source.USST&&witnessUrl!=null&&witnessCookie!=null&&!SchoolDirectHomework.sameSession(witnessUrl,witnessCookie))return false;}catch(RuntimeException unavailable){return false;}
        long now=SystemClock.elapsedRealtime();if(planCheckedAt!=0&&now-planCheckedAt<1000)return planStillCurrent;planCheckedAt=now;
        JSONObject latest=read(file(this,source,"plan"));planStillCurrent=latest!=null&&plan.optString("generation").equals(latest.optString("generation"));return planStillCurrent;
    }
    private static String param(Uri u,String... keys){try{for(String k:keys){String x=u.getQueryParameter(k);if(x!=null&&!x.isBlank())return x;}}catch(Exception ignored){}return "";}
    private boolean coursePage(Work j,Uri u){
        if(source==Source.USST){
            if(j.notice)return validNotice(j.id,u.toString());
            return SchoolHomeworkApi.validResponseUrl(j.url,j.apiPage,u.toString());
        }
        if(!CxWorkRefreshService.validCourse(u)||!Objects.equals(j.origin.getHost(),u.getHost()))return false;
        if(j.origin.equals(u))return true;
        String id=param(j.origin,"courseid","courseId"),clazz=param(j.origin,"clazzid","clazzId","classId");
        return id.matches("[0-9]+")&&id.equals(param(u,"courseid","courseId"))&&(clazz.isEmpty()||clazz.equals(param(u,"clazzid","clazzId","classId")));
    }
    private boolean framePage(Work j,Uri u){return source==Source.CHAOXING&&CxWorkRefreshService.official(u)&&!j.frameHost.isBlank()&&j.frameHost.equals(u.getHost())&&j.framePath.equals(u.getEncodedPath());}
    private void start(Work job){
        if(job.notice){startWeb(job);return;}
        if(!current()){complete(job,false);return;}
        final Source platform=source;final CookieManager jar=CookieManager.getInstance();final String scope=platform==Source.CHAOXING?CxNativeDrafts.scope(this):"";
        final String session;try{session=platform==Source.USST?SchoolDirectHomework.cookie(job.url):jar.getCookie(job.url);}catch(RuntimeException e){startWeb(job);return;}
        if(session==null||session.isBlank()||platform==Source.CHAOXING&&(scope.isBlank()||CxDirectWorkList.courseIdentity(job.url)==null)){startWeb(job);return;}
        final int token=++job.generation;final long limitMs=platform==Source.USST?5000:6000;final long deadline=System.nanoTime()+limitMs*1_000_000L;
        String defaultAgent=WebSettings.getDefaultUserAgent(this);java.util.regex.Matcher chrome=java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(defaultAgent);
        final String ua=chrome.find()?"Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "+chrome.group()+" Safari/537.36":defaultAgent;
        java.util.function.BooleanSupplier unchanged=()->{try{return platform==Source.USST?SchoolDirectHomework.sameSession(job.url,session):CxNativeDrafts.current(this,scope)&&CxSessionGuard.sameAccount(session,jar.getCookie(job.url));}catch(RuntimeException unavailable){return false;}};
        Runnable fallback=()->{if(active==null||job.done||job.generation!=token)return;job.generation++;if(job.nativeCall!=null)job.nativeCall.cancel(true);job.nativeCall=null;if(current()&&unchanged.getAsBoolean())startWeb(job);else complete(job,false);};
        job.nativeCall=SchoolDirectHomework.run(()->{
            JSONObject observed=null;boolean verified=false;
            try{
                if(unchanged.getAsBoolean()){
                    if(platform==Source.USST){SchoolDirectHomework.Result r=SchoolDirectHomework.readAll(job.url,session);if(!r.partial()){observed=new JSONObject().put("rows",r.rows()).put("explicitEmpty",r.explicitEmpty());verified=true;}}
                    else{CxDirectWorkList.ListResult r=CxDirectWorkFetch.fetch(job.url,deadline,url->{if(!unchanged.getAsBoolean())return null;String cookie=jar.getCookie(url);return CxSessionGuard.destinationAllowed(CxSessionGuard.capture(session),cookie)?cookie:null;},ua);if(r!=null&&!r.partial()){JSONArray rows=new JSONArray();for(CxDirectWorkList.Row row:r.rows())rows.put(new JSONObject().put("id",row.id()).put("title",row.title()).put("status",row.status()).put("date",row.date()).put("deadlineEstimated",row.deadlineEstimated()));observed=new JSONObject().put("rows",rows).put("explicitEmpty",r.explicitEmpty());verified=true;}}
                }
            }catch(Exception ignored){}
            JSONObject out=observed;boolean ok=verified;handler.post(()->{if(active==null||job.done||job.generation!=token)return;if(!current()||!unchanged.getAsBoolean()){complete(job,false);return;}if(!ok||out==null){fallback.run();return;}job.last=out;complete(job,true);});
        });handler.postDelayed(fallback,limitMs);
    }
    private void startWeb(Work job){
        try{
            WebView w=new WebView(this);job.web=w;
            w.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));
            w.layout(0,0,1080,1920);w.setAlpha(0f);
            WebSettings s=w.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
            s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setSupportMultipleWindows(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            if(source==Source.CHAOXING){
                java.util.regex.Matcher chrome=java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(s.getUserAgentString());
                if(chrome.find())s.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "+chrome.group()+" Safari/537.36");
                s.setUseWideViewPort(true);
            }
            CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(w,source==Source.CHAOXING);
            w.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){
                    if(!req.isForMainFrame())return false;
                    if(current()&&"GET".equals(req.getMethod())&&(coursePage(job,req.getUrl())||framePage(job,req.getUrl())))return false;
                    complete(job,false);return true;
                }
                @Override public void onPageCommitVisible(WebView v,String url){begin(job,url);}
                @Override public void onPageFinished(WebView v,String url){begin(job,url);}
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())complete(job,false);}
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame())complete(job,false);}
            });
            if(!current()){complete(job,false);return;}String first=source==Source.USST&&!job.notice?SchoolHomeworkApi.requestUrl(job.url,job.apiPage):job.url;if(first==null){complete(job,false);return;}w.loadUrl(first);handler.postDelayed(()->{if(active!=null&&!job.done)complete(job,false);},PER_COURSE_LIMIT);
        }catch(RuntimeException e){complete(job,false);}
    }
    private void begin(Work j,String url){
        if(active==null||j.done||j.web==null)return;
        Uri u=Uri.parse(url==null?"":url);
        // A commit/finished callback for the previous API page can arrive after navigation advances.
        if(source==Source.USST&&!j.notice&&("about:blank".equals(u.toString())||j.apiPage>1&&SchoolHomeworkApi.validResponseUrl(j.url,j.apiPage-1,u.toString())))return;
        if(!(coursePage(j,u)||framePage(j,u))){complete(j,false);return;}
        poll(j,++j.generation);
    }
    private boolean live(Work job,int g){return active!=null&&!job.done&&job.web!=null&&g==job.generation;}
    private void poll(Work j,int token){handler.postDelayed(()->{
        if(!live(j,token))return;if(!current()){complete(j,false);return;}
        Uri u=Uri.parse(j.web.getUrl()==null?"":j.web.getUrl());
        if(source==Source.USST){
            if(coursePage(j,u)){if(j.notice)readWork(j,token,noticeScript());else readSchoolPage(j,token);return;}
            if("about:blank".equals(u.toString())||j.apiPage>1&&SchoolHomeworkApi.validResponseUrl(j.url,j.apiPage-1,u.toString())){poll(j,token);return;}
            complete(j,false);return;
        }
        if(framePage(j,u)){readWork(j,token,CxWorkRefreshService.workListScript());return;}
        if(!coursePage(j,u)){complete(j,false);return;}
        if(j.openRequested){poll(j,token);return;}
        j.web.evaluateJavascript(CxWorkRefreshService.courseStepScript(),value->{
            if(!live(j,token))return;
            try{
                JSONObject step=new JSONObject(value);String state=step.optString("state");
                if("blocked".equals(state)){complete(j,false);return;}
                if("frame".equals(state)){
                    String host=step.optString("host"),path=step.optString("path");Uri frame=Uri.parse("https://"+host+path);
                    if(path.isBlank()||!path.startsWith("/")||!CxWorkRefreshService.official(frame)||!host.equals(frame.getHost())||!path.equals(frame.getEncodedPath())||COURSE_PATH.equals(path)){complete(j,false);return;}
                    j.frameHost=host;j.framePath=path;j.openRequested=true;
                    j.web.evaluateJavascript(CxWorkRefreshService.openFrameScript(host,path),opened->{
                        if(!live(j,token))return;
                        if(!"true".equals(opened)){j.openRequested=false;j.frameHost="";j.framePath="";}
                        poll(j,token);
                    });return;
                }
            }catch(Exception ignored){}poll(j,token);
        });
    },POLL);}
    /**
     * Tracks a bounded school GET sequence. Exact duplicate titles are removed entirely,
     * even on a later page, because the existing cache identity is the exact title.
     * A partial/unstable sequence can contribute unique rows but can never clear a cache.
     */
    static final class SchoolPages<T> {
        final LinkedHashMap<String,T> rows=new LinkedHashMap<>();
        final Set<String> duplicates=new HashSet<>();
        int total=-1,pages=-1,rawSeen=0,expectedPage=1;
        boolean partial;
        boolean metadata(int page,int pageCount,int count,int rawCount,boolean integrityPartial){
            if(page!=expectedPage||page<1||page>SchoolHomeworkApi.MAX_PAGES||pageCount<0||count<0||rawCount<0||rawCount>SchoolHomeworkApi.PAGE_SIZE){partial=true;return false;}
            if(total<0){total=count;pages=pageCount;}else if(total!=count||pages!=pageCount)partial=true;
            rawSeen+=rawCount;partial|=integrityPartial;
            if(pageCount>SchoolHomeworkApi.MAX_PAGES)partial=true;
            expectedPage++;
            return true;
        }
        void add(String title,T row){
            if(title==null||title.isBlank()){partial=true;return;}
            if(duplicates.contains(title)){partial=true;return;}
            if(rows.containsKey(title)){rows.remove(title);duplicates.add(title);partial=true;return;}
            rows.put(title,row);
        }
        boolean cleanEnd(boolean hasMore,boolean explicitEmpty){
            return !partial&&!hasMore&&rawSeen==total&&(!rows.isEmpty()||explicitEmpty&&total==0);
        }
    }
    private void readSchoolPage(Work j,int token){
        j.web.evaluateJavascript(SchoolHomeworkApi.readScript(j.url,j.apiPage),value->{
            if(!live(j,token))return;
            JSONObject obs;
            try{obs=new JSONObject(value);}catch(Exception renderNotReady){poll(j,token);return;}
            try{
                String state=obs.optString("state");
                if("invalid".equals(state)||"blocked".equals(state)){complete(j,false);return;}
                JSONArray rows=obs.optJSONArray("rows");
                if("page".equals(state)&&rows!=null){
                    SchoolPages<JSONObject> aggregate=j.schoolPages;
                    if(!aggregate.metadata(obs.optInt("page",-1),obs.optInt("pages",-1),obs.optInt("total",-1),obs.optInt("rawCount",-1),obs.optBoolean("partial",true))){
                        complete(j,false);return;
                    }
                    for(int n=0;n<rows.length();n++){
                        JSONObject row=rows.getJSONObject(n);String title=row.getString("title");
                        aggregate.add(title,row);
                    }
                    boolean more=obs.optBoolean("hasMore"),empty=obs.optBoolean("explicitEmpty");
                    j.last=new JSONObject().put("rows",new JSONArray(aggregate.rows.values())).put("explicitEmpty",empty);
                    if(more){
                        int next=obs.optInt("nextPage",-1);
                        if(next!=j.apiPage+1||next>SchoolHomeworkApi.MAX_PAGES){complete(j,false);return;}
                        String nextUrl=SchoolHomeworkApi.requestUrl(j.url,next);
                        if(nextUrl==null||!current()){complete(j,false);return;}
                        j.apiPage=next;j.generation++;j.web.loadUrl(nextUrl);return;
                    }
                    complete(j,aggregate.cleanEnd(more,empty));return;
                }
            }catch(Exception ignored){complete(j,false);return;}
            poll(j,token);
        });
    }
    /** Only the first official notice page is read. Pagination/ambiguous rows remain partial. */
    static String noticeScript(){return """
        (() => {
          const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).display!=='none'&&getComputedStyle(e).visibility!=='hidden'&&!e.closest('.ng-hide');
          const text=e=>(e?.innerText||'').trim();
          const existing=EXISTING;
          if(!existing||!Array.isArray(existing.rows))return null;
          const containers=[...document.querySelectorAll('.bulletin-list-container')].filter(visible);
          const entries=[...document.querySelectorAll('.bulletin-list-container .bulletin')].filter(visible);
          if(!entries.length){
            const empty=/^(?:没有符合条件的搜索结果|暂无公告)[。！.!]?$/;
            const marker=containers.some(e=>empty.test(text(e))||[...e.querySelectorAll('p,div,span')].some(x=>visible(x)&&empty.test(text(x))));
            if(!marker||existing.rows.length||existing.partial)return null;
            return {rows:[],partial:false,explicitEmpty:true};
          }
          const seen=new Map();let incomplete=!!existing.partial;
          for(const e of entries){
            const titleNode=e.querySelector('.bulletin-title [ng-bind="bulletin.title"]');
            const title=text(titleNode),course=text(e.querySelector('.course-name-label [ng-bind]')),created=text(e.querySelector('[ng-bind*="created_at"]'));
            if(!visible(titleNode)||!title||!created){incomplete=true;continue;}
            const id=[course,created,title].join('/');
            seen.set(id,(seen.get(id)||0)+1);
          }
          const rows=existing.rows.filter(r=>r&&typeof r.id==='string'&&typeof r.title==='string'&&seen.get(r.id)===1);
          if(rows.length!==entries.length||rows.length!==existing.rows.length)incomplete=true;
          if(!rows.length)return null;
          return {rows,partial:incomplete,explicitEmpty:false};
        })()
        """.replace("EXISTING",PageScripts.forPage("schoolNotices"));}
    private void readWork(Work j,int token,String script){j.web.evaluateJavascript(script,value->{
        if(!live(j,token))return;
        try{
            JSONObject obs=new JSONObject(value);JSONArray rows=obs.optJSONArray("rows");boolean empty=obs.optBoolean("explicitEmpty");
            if(rows!=null&&(rows.length()>0||empty)){
                String sig=rows.toString()+"/"+obs.optBoolean("partial")+"/"+empty;
                j.repeated=sig.equals(j.signature)?j.repeated+1:1;j.signature=sig;j.last=obs;
                if(j.repeated>=2){complete(j,!obs.optBoolean("partial"));return;}
            }else{j.repeated=0;j.signature="";}
        }catch(Exception ignored){j.repeated=0;j.signature="";}
        poll(j,token);
    });}
    private void complete(Work j,boolean verifiedComplete){
        if(j.done)return;j.done=true;j.generation++;
        try{
            JSONArray rows=j.last==null?null:j.last.optJSONArray("rows");
            boolean empty=j.last!=null&&j.last.optBoolean("explicitEmpty");
            if(rows!=null&&(rows.length()>0||verifiedComplete&&empty)){
                observations.put(new JSONObject().put("id",j.id).put("course",j.title).put("url",j.url)
                        .put("rows",rows).put("complete",verifiedComplete).put("notice",j.notice));
            }
        }catch(JSONException ignored){}
        close(j);if(!launching)pump();
    }
    private void close(Work j){j.generation++;if(j.nativeCall!=null){j.nativeCall.cancel(true);j.nativeCall=null;}WebView w=j.web;j.web=null;if(w!=null){w.stopLoading();w.destroy();}}
    private void maybeFinish(){if(active==null||launching)return;for(Work j:jobs)if(!j.done)return;finish();}
    private void finish(){
        JobParameters params=active;if(params==null)return;
        planCheckedAt=0;
        if(current())try{
            JSONObject next=new JSONObject().put("generation",plan.getString("generation")).put("index",cursorNext);
            write(file(this,source,"cursor"),next);
            JSONObject result=new JSONObject().put("term",plan.getString("term")).put("generation",plan.getString("generation"))
                    .put("startedAt",startedAt).put("finishedAt",System.currentTimeMillis()).put("totalCourses",rosterTotal)
                    .put("plannedCourses",plannedCourses).put("startedCourses",startedCourses).put("rows",observations);
            if(write(file(this,source,"result"),result))
                sendBroadcast(new Intent(this,Deliver.class).putExtra("source",source.name()));
        }catch(JSONException ignored){}
        active=null;handler.removeCallbacksAndMessages(null);for(Work j:jobs)close(j);jobs.clear();plan=null;
        jobFinished(params,false);
    }
    @Override public boolean onStopJob(JobParameters params){
        active=null;handler.removeCallbacksAndMessages(null);for(Work j:jobs)close(j);jobs.clear();plan=null;
        // Periodic schedule remains; do not force an immediate retry after Doze/cancellation.
        return false;
    }
    @Override public void onDestroy(){active=null;handler.removeCallbacksAndMessages(null);for(Work j:jobs)close(j);jobs.clear();super.onDestroy();}

    /** Manifest receiver must run in the default process; serializes writes with foreground Repository.IO. */
    public static final class Deliver extends BroadcastReceiver {
        @Override public void onReceive(Context context,Intent intent){
            Source s;try{s=Source.valueOf(intent.getStringExtra("source"));}catch(Exception e){return;}
            Context app=context.getApplicationContext();PendingResult pending=goAsync();
            Repository.IO.execute(()->{try{deliver(app,s);}finally{pending.finish();}});
        }
        private static void deliver(Context c,Source s){if(CampusOwnerGate.blocked(c))return;
            AtomicFile resultFile=file(c,s,"result");JSONObject result=read(resultFile),plan=read(file(c,s,"plan"));
            if(result==null||plan==null||s==Source.CHAOXING&&!CxNativeDrafts.current(c,plan.optString("scope"))||!AcademicTerm.now().key().equals(result.optString("term"))
                    ||!result.optString("generation").equals(plan.optString("generation"))){resultFile.delete();return;}
            LocalData data=new LocalData(c);
            boolean linked=s==Source.USST?data.settings.getBoolean("campus-connected",false):data.settings.getBoolean("linked-"+s.name(),false);
            if(!linked||!data.settings.getBoolean(ENABLED,false)){resultFile.delete();return;}
            JSONArray rows=result.optJSONArray("rows"),allowed=plan.optJSONArray("roster");
            int successfulCourses=0,successfulNotices=0;
            if(rows!=null&&allowed!=null)for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(row==null||row.optJSONArray("rows")==null)continue;
                if(s==Source.USST&&row.optBoolean("notice")&&validNotice(row.optString("id"),row.optString("url"))){
                    data.mergeSchoolNotices(row.optString("id"),row.optString("course"),row.optString("url"),row.optJSONArray("rows").toString(),row.optBoolean("complete"));
                    successfulNotices++;continue;
                }
                if(!validRow(s,row))continue;
                boolean confirmed=false;for(int j=0;j<allowed.length();j++){JSONObject r=allowed.optJSONObject(j);if(r!=null&&r.optString("url").equals(row.optString("url"))&&r.optString("id").equals(row.optString("id"))){confirmed=true;break;}}
                if(!confirmed)continue;
                data.mergeCourseWork(s,row.optString("id"),row.optString("course"),row.optString("url"),row.optJSONArray("rows").toString(),row.optBoolean("complete"));
                successfulCourses++;
            }
            long stamp=result.optLong("finishedAt",System.currentTimeMillis());
            SharedPreferences.Editor summary=data.settings.edit().putLong("background-last-attempt-"+s.name(),stamp)
                    .putInt("background-total-courses-"+s.name(),result.optInt("totalCourses"))
                    .putInt("background-started-courses-"+s.name(),result.optInt("startedCourses"))
                    .putInt("background-success-courses-"+s.name(),successfulCourses);
            if(successfulCourses>0)summary.putLong("background-last-success-"+s.name(),stamp);
            if(s==Source.USST){summary.putInt("background-success-notices",successfulNotices);if(successfulNotices>0)summary.putLong("background-last-notice-success",stamp);}
            summary.apply();
            resultFile.delete();
        }
    }
}
