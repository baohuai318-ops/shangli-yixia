package org.unione.app;

import android.app.ActivityManager;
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
import java.util.*;

/** Optional, bounded, read-only grade monitoring. No background credential entry. */
public final class GradeWatchJob extends JobService {
    static final String CONFIG="grade-watch-enabled";
    static final String LAST_ATTEMPT="grade-watch-last-attempt";
    static final String LAST_SUCCESS="grade-watch-last-success";
    static final String STATUS="grade-watch-status";
    private static final int ID=62803, MAX_ROWS=1000, MAX_BYTES=512*1024, MAX_PAGES=20;
    private static final long PERIOD=60*60*1000L, LIMIT=55000L, POLL=650L;
    private static final String ENTRY="https://jwgl.usst.edu.cn/sso/jziotlogin";
    private static final String MENU="/jwglxt/xtgl/index_initMenu";
    private static final String PREFIX="grade-watch-";
    private static final String OK="complete", UNAVAILABLE="unavailable", EXPIRED="auth_required", PARTIAL="partial";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private JobParameters active;
    private WebView web;
    private JSONObject plan;
    private boolean menuConfirmed, opened, queried, waitingPage;
    private int pageCount, polls, stablePolls, navigationGeneration;
    private String pageSignature="";
    private final LinkedHashMap<String,JSONObject> gathered=new LinkedHashMap<>();
    private final Map<String,List<JSONObject>> attempts=new LinkedHashMap<>();
    private int observedRows;

    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("platforms",Context.MODE_PRIVATE);}
    private static AtomicFile file(Context c,String kind){return new AtomicFile(new File(c.getFilesDir(),PREFIX+kind+".json"));}
    private static JSONObject read(AtomicFile f){
        try{byte[] b=f.readFully();if(b.length>MAX_BYTES)return null;return new JSONObject(new String(b,StandardCharsets.UTF_8));}
        catch(Exception ignored){return null;}
    }
    private static boolean write(AtomicFile f,JSONObject body){
        FileOutputStream out=null;
        try{byte[] b=body.toString().getBytes(StandardCharsets.UTF_8);if(b.length>MAX_BYTES)return false;
            out=f.startWrite();out.write(b);f.finishWrite(out);return true;
        }catch(Exception ignored){if(out!=null)f.failWrite(out);return false;}
    }

    /** Called in the default process after opt-in or connection/notification permission changes. */
    static boolean schedule(Context c,boolean enabled){
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);if(scheduler==null)return false;
        SharedPreferences p=prefs(c);
        if(!enabled||!p.getBoolean("campus-connected",false)||!Reminders.allowed(c)){cancel(c);return false;}
        String t=AcademicTerm.now().key();JSONObject old=read(file(c,"plan"));
        try{
            JSONObject account=read(file(c,"account"));
            if(account==null||account.optString("token").isBlank()){
                account=new JSONObject().put("token",UUID.randomUUID().toString());
                if(!write(file(c,"account"),account))return false;
            }
            if(old==null||!t.equals(old.optString("term"))||old.optString("generation").isBlank()||!account.optString("token").equals(old.optString("account"))){
                // A new opt-in or term begins with a fresh baseline, not a burst of old notifications.
                scheduler.cancel(ID);file(c,"result").delete();file(c,"baseline").delete();
                p.edit().putString(STATUS,"等待首次检查").apply();
                if(!write(file(c,"plan"),new JSONObject().put("term",t).put("generation",UUID.randomUUID().toString()).put("account",account.getString("token"))))return false;
            }
            if(scheduler.getPendingJob(ID)!=null)return true;
            JobInfo job=new JobInfo.Builder(ID,new ComponentName(c,GradeWatchJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true)
                    .setRequiresStorageNotLow(true).setPeriodic(PERIOD).setPersisted(true).build();
            return scheduler.schedule(job)==JobScheduler.RESULT_SUCCESS;
        }catch(Exception ignored){return false;}
    }

    /** Pause/opt out, while keeping verified local grades and the most recent success timestamp. */
    static void cancel(Context c){
        JobScheduler s=c.getSystemService(JobScheduler.class);if(s!=null)s.cancel(ID);
        file(c,"plan").delete();file(c,"result").delete();file(c,"baseline").delete();
        prefs(c).edit().putString(STATUS,"已暂停成绩检查").apply();
    }

    /** Call explicitly when unlinking/switching the campus account; clears all watch data. */
    static void clearOnLogout(Context c){
        // Invalidate the local account generation before deleting personal results. Any
        // in-flight result from the old generation is then unusable even across process races.
        file(c,"account").delete();cancel(c);file(c,"verified").delete();
        prefs(c).edit().remove(STATUS).remove(LAST_ATTEMPT).remove(LAST_SUCCESS).apply();
    }

    private boolean current(){
        if(CampusOwnerGate.blocked(this)||active==null||plan==null||!AcademicTerm.now().key().equals(plan.optString("term")))return false;
        JSONObject latest=read(file(this,"plan"));
        JSONObject account=read(file(this,"account"));
        return latest!=null&&account!=null&&account.optString("token").equals(plan.optString("account"))&&latest.optString("generation").equals(plan.optString("generation"));
    }

    private boolean hasVisibleActivity(){
        ActivityManager m=getSystemService(ActivityManager.class);
        try{if(m!=null&&m.getRunningAppProcesses()!=null)for(ActivityManager.RunningAppProcessInfo p:m.getRunningAppProcesses())
            if((getPackageName().equals(p.processName)||(getPackageName()+":school").equals(p.processName))
                    &&p.importance<=ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE)return true;
        }catch(Exception ignored){}
        return false;
    }

    @Override public boolean onStartJob(JobParameters params){
        if(CampusOwnerGate.blocked(this)||active!=null||hasVisibleActivity()||!Reminders.allowed(this))return false;
        JSONObject next=read(file(this,"plan"));
        if(next==null||!AcademicTerm.now().key().equals(next.optString("term"))||next.optString("generation").isBlank())return false;
        active=params;plan=next;opened=false;queried=false;menuConfirmed=false;waitingPage=false;
        pageCount=0;polls=0;stablePolls=0;navigationGeneration=0;pageSignature="";gathered.clear();attempts.clear();observedRows=0;
        handler.postDelayed(()->finish(attempts.isEmpty()?UNAVAILABLE:PARTIAL),LIMIT);
        handler.post(this::start);
        return true;
    }

    private static String path(Uri uri){String p=uri.getPath();return p==null?"":p.replaceAll(";[^/]*","");}
    private static boolean official(Uri uri){
        if(uri==null||!"https".equals(uri.getScheme())||uri.getUserInfo()!=null||(uri.getPort()!=-1&&uri.getPort()!=443))return false;
        String host=uri.getHost();return "jwgl.usst.edu.cn".equals(host)||"ehall.usst.edu.cn".equals(host)||"ids6.usst.edu.cn".equals(host);
    }
    private static boolean registrar(Uri uri){return official(uri)&&"jwgl.usst.edu.cn".equals(uri.getHost())&&path(uri).startsWith("/jwglxt");}
    private static boolean login(Uri uri){return CampusSignIn.officialForm(uri.toString())||
            ("jwgl.usst.edu.cn".equals(uri.getHost())&&path(uri).contains("/xtgl/login"));}

    private void start(){
        if(!current()){finish(UNAVAILABLE);return;}
        try{
            WebProfiles.prepare(true);
            web=new WebView(this);
            web.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));
            web.layout(0,0,1080,1920);web.setAlpha(0f);
            WebSettings s=web.getSettings();
            s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            s.setSupportMultipleWindows(false);s.setJavaScriptCanOpenWindowsAutomatically(false);
            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){
                    if(!req.isForMainFrame())return false;
                    Uri u=req.getUrl();
                    if(!current()){handler.post(()->finish(UNAVAILABLE));return true;}
                    if(login(u)){handler.post(()->finish(EXPIRED));return true;}
                    if(official(u))return false;
                    String p=path(u);
                    if("http".equals(u.getScheme())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==80)
                            &&"GET".equals(req.getMethod())&&("jwgl.usst.edu.cn".equals(u.getHost())||
                            ("ehall.usst.edu.cn".equals(u.getHost())&&p.startsWith("/amp-auth-adapter/")))){
                        String secure=u.buildUpon().scheme("https").encodedAuthority(u.getHost()).build().toString();
                        v.loadUrl(secure);return true;
                    }
                    handler.post(()->finish(UNAVAILABLE));return true;
                }
                @Override public void onPageStarted(WebView v,String u,android.graphics.Bitmap icon){
                    navigationGeneration++;
                    if(login(Uri.parse(u)))handler.post(()->finish(EXPIRED));
                    else if(!"about:blank".equals(u)&&!official(Uri.parse(u)))handler.post(()->finish(UNAVAILABLE));
                }
                @Override public void onPageFinished(WebView v,String u){
                    if(active==null||web!=v)return;
                    Uri page=Uri.parse(u);
                    if(login(page)){handler.post(()->finish(EXPIRED));return;}
                    if(registrar(page)&&path(page).startsWith(MENU))menuConfirmed=true;
                }
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                    if(r.isForMainFrame())handler.post(()->finish(attempts.isEmpty()?UNAVAILABLE:PARTIAL));
                }
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){
                    if(r.isForMainFrame())handler.post(()->finish(e.getStatusCode()==401||e.getStatusCode()==403?EXPIRED:UNAVAILABLE));
                }
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail d){
                    if(v==web){web=null;WebRendererRecovery.dispose(v);finish(UNAVAILABLE);}else WebRendererRecovery.dispose(v);return true;
                }
            });
            web.loadUrl(ENTRY);
            pollLater();
        }catch(RuntimeException ignored){finish(UNAVAILABLE);}
    }

    // Reuses the application's already verified grade table/navigation scripts. For an enabled
    // next-page control, only click a unique one within the positively identified grade grid.
    private static final String NEXT_PAGE="""
        (()=>{try{
          const docs=[document];
          for(const f of document.querySelectorAll('iframe')){try{if(f.getClientRects().length&&f.contentDocument)docs.push(f.contentDocument)}catch(e){}}
          const norm=s=>(s||'').replace(/\\s/g,'');
          for(const d of docs){
            for(const t of d.querySelectorAll('table')){
              const row=t.querySelector('th')?.closest('tr');if(!row)continue;
              const h=[...row.cells].map(e=>norm(e.textContent));
              if(!h.some(x=>['课程名称','课程名'].includes(x))||!h.some(x=>['课程代码','课程号'].includes(x))||
                !h.some(x=>['成绩','总评成绩','最终成绩','课程成绩','总成绩'].includes(x))||h.includes('修读状态'))continue;
              const grid=t.closest('.ui-jqgrid');if(!grid)continue;
              const next=[...grid.querySelectorAll('a,button,.ui-pg-button')].filter(e=>e.getClientRects().length&&!e.disabled&&
                !e.closest('.ui-state-disabled,.disabled,[aria-disabled=true]')&&(/^(下一页|Next)$/i.test(norm(e.textContent))||/^next_/i.test(e.id||'')));
              if(next.length===1){next[0].click();return true;}
            }
          }
          return false;
        }catch(e){return false}})()
        """;

    private void pollLater(){if(active!=null)handler.postDelayed(this::poll,POLL);}
    private void poll(){
        if(active==null||web==null)return;
        if(!current()||hasVisibleActivity()){finish(UNAVAILABLE);return;}
        String url=web.getUrl();if(url==null){pollLater();return;}
        Uri u=Uri.parse(url);
        if(login(u)){finish(EXPIRED);return;}
        if(!menuConfirmed||!registrar(u)||web.getProgress()<100){pollLater();return;}
        if(++polls>70){finish(attempts.isEmpty()?UNAVAILABLE:PARTIAL);return;}
        final int serial=navigationGeneration;
        web.evaluateJavascript(RegistrarTables.scriptFor("grades"),value->{
            if(active==null||web==null||navigationGeneration!=serial){pollLater();return;}
            if(!current()){finish(UNAVAILABLE);return;}
            JSONObject capture=null;
            try{if(value!=null&&!"null".equals(value)&&value.length()<=MAX_BYTES)capture=new JSONObject(value);}catch(JSONException ignored){}
            if(capture!=null&&"grades".equals(capture.optString("kind"))&&capture.optJSONArray("rows")!=null){
                consume(capture);return;
            }
            if(!opened){
                web.evaluateJavascript(RegistrarTables.navigation("grades"),action->{
                    if(active==null)return;opened="\"opened\"".equals(action);pollLater();});
            }else if(!queried&&polls>=3){
                web.evaluateJavascript(RegistrarTables.QUERY,action->{if(active==null)return;queried=true;pollLater();});
            }else pollLater();
        });
    }

    private void consume(JSONObject capture){
        JSONArray rows=capture.optJSONArray("rows");
        String fingerprint=rows.toString();
        if(fingerprint.length()>MAX_BYTES){finish(PARTIAL);return;}
        if(waitingPage&&fingerprint.equals(pageSignature)){pollLater();return;}
        // Wait for a second identical read before considering a newly rendered grid settled.
        if(!fingerprint.equals(pageSignature)){pageSignature=fingerprint;stablePolls=1;waitingPage=false;pollLater();return;}
        if(++stablePolls<2){pollLater();return;}
        stablePolls=0;pageCount++;
        for(int i=0;i<rows.length()&&observedRows<MAX_ROWS;i++){
            JSONObject clean=clean(rows.optJSONObject(i),AcademicTerm.now());if(clean==null)continue;
            attempts.computeIfAbsent(identity(clean),k->new ArrayList<>()).add(clean);
            observedRows++;
        }
        if(observedRows>=MAX_ROWS){finish(PARTIAL);return;}
        if(capture.optBoolean("complete")){
            try{
                for(var entry:attempts.entrySet()){
                    JSONObject grade=GradeAttempts.resolve(entry.getValue());
                    if(grade!=null)gathered.put(entry.getKey(),grade);
                }
            }catch(JSONException invalid){finish(PARTIAL);return;}
            finish(!gathered.isEmpty()?OK:PARTIAL);return;
        }
        if(pageCount>=MAX_PAGES){finish(PARTIAL);return;}
        web.evaluateJavascript(NEXT_PAGE,result->{
            if(active==null)return;
            if(!"true".equals(result)){finish(PARTIAL);return;}
            waitingPage=true;pollLater();
        });
    }

    private static JSONObject clean(JSONObject row,AcademicTerm expected){
        if(row==null||!expected.equals(Forecast.term(row)))return null;
        String code=row.optString("code").trim(), name=row.optString("name").trim(), grade=row.optString("grade").trim();
        if(code.isBlank()||code.length()>64||!code.matches("[A-Za-z0-9._-]+")||name.isBlank()||name.length()>180||grade.length()>24)return null;
        // Exact released grades only; blank/pending/unrecognized labels never become grades.
        if(!grade.matches("(?i)^(?:[0-9]{1,3}(?:[.][0-9]{1,3})?|[A-F][+-]?|P|NP|优秀|良好|中等|合格|不合格|及格|不及格|通过|不通过|缺考)$"))return null;
        try{
            if(grade.matches("[0-9].*")&&Double.parseDouble(grade)>100)return null;
            JSONObject next=new JSONObject().put("code",code).put("name",name).put("term",expected.key()).put("grade",grade);
            for(String k:new String[]{"credit","gpa","requirement"}){String s=row.optString(k);if(s.length()<=80)next.put(k,s);}
            if(row.optBoolean("natureConflict"))next.put("natureConflict",true);
            else next.put("examNature",GradeAttempts.examNature(row.optString("examNature"),""));
            if(row.optBoolean("codeIsId"))next.put("codeIsId",true);
            String id=row.optString("courseId");if(!id.isBlank()&&id.length()<=500)next.put("courseId",id);
            return next;
        }catch(Exception ignored){return null;}
    }
    private static String identity(JSONObject row){return row.optString("term")+"/"+row.optString("code");}

    private void finish(String status){
        JobParameters params=active;if(params==null)return;
        boolean deliver=current();long now=System.currentTimeMillis();
        if(deliver)try{
            JSONObject result=new JSONObject().put("generation",plan.getString("generation")).put("term",plan.getString("term"))
                    .put("account",plan.getString("account")).put("status",status).put("time",now).put("rows",new JSONArray(gathered.values()));
            if(write(file(this,"result"),result))sendBroadcast(new Intent(this,Deliver.class));
        }catch(Exception ignored){}
        active=null;cleanup();
        jobFinished(params,false);
    }
    private void cleanup(){
        handler.removeCallbacksAndMessages(null);if(web!=null){WebView w=web;web=null;try{w.stopLoading();w.destroy();}catch(RuntimeException ignored){}}
        gathered.clear();attempts.clear();plan=null;
    }
    @Override public boolean onStopJob(JobParameters params){active=null;cleanup();return false;}
    @Override public void onDestroy(){active=null;cleanup();super.onDestroy();}

    public static final class Deliver extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent intent){
            Context app=c.getApplicationContext();PendingResult pending=goAsync();
            Repository.IO.execute(()->{try{accept(app);}finally{pending.finish();}});
        }
        private static void accept(Context c){if(CampusOwnerGate.blocked(c))return;
            AtomicFile f=file(c,"result");JSONObject result=read(f),plan=read(file(c,"plan")),account=read(file(c,"account"));
            try{
                SharedPreferences p=prefs(c);
                if(result==null||plan==null||account==null||!account.optString("token").equals(result.optString("account"))||!p.getBoolean(CONFIG,false)||!p.getBoolean("campus-connected",false)||
                    !Reminders.allowed(c)||!AcademicTerm.now().key().equals(result.optString("term"))||
                    !plan.optString("generation").equals(result.optString("generation")))return;
                long time=result.optLong("time");String status=result.optString("status");
                p.edit().putLong(LAST_ATTEMPT,time).putString(STATUS,switch(status){
                    case OK->"成绩检查完成";case EXPIRED->"教务登录已过期，请打开应用重新认证";
                    case PARTIAL->"本次成绩结果不完整，已保留上次有效记录";default->"本次暂未取得成绩";
                }).apply();
                if(!OK.equals(status))return;
                JSONArray rows=result.optJSONArray("rows");if(rows==null||rows.length()==0)return;
                JSONObject old=read(file(c,"baseline"));
                LinkedHashMap<String,JSONObject> baseline=new LinkedHashMap<>();
                boolean established=old!=null&&result.optString("term").equals(old.optString("term"))&&result.optString("generation").equals(old.optString("generation"));
                if(established){JSONArray oldRows=old.optJSONArray("rows");for(int i=0;oldRows!=null&&i<oldRows.length();i++){
                    JSONObject r=clean(oldRows.optJSONObject(i),AcademicTerm.now());if(r!=null)baseline.put(identity(r),r);
                }}
                Map<String,JSONObject> foreground=new LinkedHashMap<>();
                JSONObject registrar=read(new AtomicFile(new File(c.getFilesDir(),RegistrarActivity.CACHE)));
                JSONArray known=registrar==null?null:registrar.optJSONArray("grades");
                Set<String> mixed=new HashSet<>();
                for(int i=0;known!=null&&i<known.length();i++){
                    JSONObject r=clean(known.optJSONObject(i),AcademicTerm.now());if(r==null)continue;
                    String k=identity(r);
                    if(mixed.contains(k))continue;
                    if(foreground.containsKey(k)&&!foreground.get(k).optString("grade").equals(r.optString("grade"))){foreground.remove(k);mixed.add(k);}
                    else foreground.put(k,r);
                }
                int changed=0;
                for(int i=0;i<rows.length();i++){
                    JSONObject fresh=clean(rows.optJSONObject(i),AcademicTerm.now());if(fresh==null)continue;
                    JSONObject prior=baseline.put(identity(fresh),fresh);
                    JSONObject knownGrade=foreground.get(identity(fresh));
                    if(established&&(prior==null||!prior.optString("grade").equals(fresh.optString("grade")))&&
                            (knownGrade==null||!knownGrade.optString("grade").equals(fresh.optString("grade"))))changed++;
                }
                JSONObject latest=read(file(c,"plan")),stillAccount=read(file(c,"account"));
                if(latest==null||stillAccount==null||!result.optString("account").equals(stillAccount.optString("token"))||
                        !result.optString("generation").equals(latest.optString("generation"))||!p.getBoolean(CONFIG,false)||!p.getBoolean("campus-connected",false))return;
                // Separate persistent verified snapshot from the notification baseline: turning
                // off the schedule or starting a new watch period never discards these grades.
                JSONObject verified=read(file(c,"verified"));
                LinkedHashMap<String,JSONObject> local=new LinkedHashMap<>();
                if(verified!=null&&result.optString("account").equals(verified.optString("account"))){
                    JSONArray saved=verified.optJSONArray("rows");
                    for(int i=0;saved!=null&&i<saved.length();i++){
                        JSONObject r=saved.optJSONObject(i);if(r==null)continue;
                        AcademicTerm term=Forecast.term(r);if(term==null)continue;
                        JSONObject clean=clean(r,term);if(clean!=null){clean.put("observedAt",r.optLong("observedAt"));local.put(identity(clean),clean);}
                    }
                }
                for(int i=0;i<rows.length();i++){
                    JSONObject fresh=clean(rows.optJSONObject(i),AcademicTerm.now());if(fresh!=null){
                        String key=identity(fresh);
                        JSONObject refreshed=GradeAttempts.newerObservation(local.get(key),fresh);
                        if(refreshed!=local.get(key))local.put(key,refreshed.put("observedAt",time));
                    }
                }
                if(local.isEmpty()||!write(file(c,"verified"),new JSONObject().put("account",result.getString("account")).put("rows",new JSONArray(local.values()))))return;
                if(!baseline.isEmpty()&&write(file(c,"baseline"),new JSONObject().put("term",result.getString("term")).put("generation",result.getString("generation"))
                        .put("time",time).put("rows",new JSONArray(baseline.values())))){
                    p.edit().putLong(LAST_SUCCESS,time).apply();
                    // Lock-screen notification does not expose any marks, course or identity.
                    // Open the app to view the updated official grades.
                    JSONObject stillActive=read(file(c,"plan"));
                    if(changed>0&&stillActive!=null&&result.optString("generation").equals(stillActive.optString("generation"))&&p.getBoolean(CONFIG,false)&&p.getBoolean("campus-connected",false))Reminders.send(c,"教务成绩有更新","有 "+changed+" 门课程的成绩已公布或更新，打开应用查看。");
                }
            }catch(Exception ignored){}finally{f.delete();}
        }
    }

    /** Combine background-confirmed grades with the regular registrar cache. Call on Repository.IO.
     * No cross-process modification of RegistrarActivity.CACHE occurs. Fresh foreground data wins;
     * the watch cache fills gaps, and replaces an older observed grade only when strictly newer. */
    static JSONObject mergeInto(Context c,JSONObject records){
        if(records==null)return null;
        JSONObject watch=read(file(c,"verified")),account=read(file(c,"account"));
        SharedPreferences p=prefs(c);
        if(watch==null||account==null||!p.getBoolean("campus-connected",false)||!account.optString("token").equals(watch.optString("account")))return records;
        JSONArray incoming=watch.optJSONArray("rows");if(incoming==null)return records;
        JSONArray existing=records.optJSONArray("grades");if(existing==null)existing=new JSONArray();
        long foregroundAt=records.optLong("updated-grades",new File(c.getFilesDir(),RegistrarActivity.CACHE).lastModified());
        try{
            Map<String,JSONObject> combined=new LinkedHashMap<>();
            Set<String> duplicate=new HashSet<>();
            for(int i=0;i<existing.length();i++){
                JSONObject r=existing.optJSONObject(i);if(r==null)continue;
                AcademicTerm term=Forecast.term(r);
                String k=term==null||r.optString("code").isBlank()?"legacy-"+i:term.key()+"/"+r.optString("code").trim();
                if(combined.containsKey(k)){duplicate.add(k);k="legacy-"+i;}
                combined.put(k,r);
            }
            for(int i=0;i<incoming.length();i++){
                JSONObject raw=incoming.optJSONObject(i);if(raw==null)continue;
                AcademicTerm observed=Forecast.term(raw);if(observed==null)continue;
                JSONObject row=clean(raw,observed);if(row==null)continue;
                String k=identity(row);
                if(!duplicate.contains(k)&&GradeAttempts.mergeWatchObservation(records.has("updated-grades"),foregroundAt,raw.optLong("observedAt"),combined.containsKey(k))){
                    combined.put(k,GradeAttempts.newerObservation(combined.get(k),row));
                }
            }
            records.put("grades",new JSONArray(combined.values()));
        }catch(JSONException ignored){}
        return records;
    }
}
