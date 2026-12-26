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

/** Read-only refresh of up to three already-discovered school homework lists. */
public final class SchoolWorkRefreshService extends Service {
    private static final int MAX_COURSES=3;
    private static final long TIMEOUT_MS=15000;
    private static final long POLL_MS=200;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final List<Job> jobs=new ArrayList<>();
    private ResultReceiver receiver;
    private String batchId="";
    private boolean active,finishingBatch,startingBatch;
    private int latestStartId;

    private static final class Job {
        final String id,name,url,path;
        WebView web; java.util.concurrent.Future<?> nativeRead;
        int generation,page=1,total=-1;
        boolean done,partial;
        final java.util.LinkedHashMap<String,JSONObject> accumulated=new java.util.LinkedHashMap<>();final java.util.HashSet<String> duplicateTitles=new java.util.HashSet<>();
        JSONObject lastObserved;
        String lastSignature="";
        int repeated;
        Job(String id,String name,String url,String path){this.id=id;this.name=name;this.url=url;this.path=path;}
    }

    @Override public IBinder onBind(Intent intent){return null;}

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        latestStartId=startId;
        if(intent==null){if(!active)stopSelfResult(startId);return START_NOT_STICKY;}
        if("CANCEL".equals(intent.getAction())){
            String requested=intent.getStringExtra("batchId");
            if(active&&(requested==null||requested.equals(batchId)))endPending("刷新已取消，保留原有作业。");
            else if(!active)stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        ResultReceiver requested=intent.getParcelableExtra("receiver");
        String requestedBatch=intent.getStringExtra("batchId");
        if(requestedBatch==null)requestedBatch="";
        if(requested==null){if(!active)stopSelfResult(startId);return START_NOT_STICKY;}
        if(active){sendDone(requested,requestedBatch,"已有课程作业正在刷新。");return START_NOT_STICKY;}
        JSONArray courses;
        try{courses=new JSONArray(intent.getStringExtra("courses"));}
        catch(Exception invalid){sendDone(requested,requestedBatch,"无效的课程列表。");stopSelfResult(startId);return START_NOT_STICKY;}
        if(courses.length()<1||courses.length()>MAX_COURSES){
            sendDone(requested,requestedBatch,"每次只能刷新一至三门已同步课程。");stopSelfResult(startId);return START_NOT_STICKY;
        }
        receiver=requested;batchId=requestedBatch;active=true;finishingBatch=false;startingBatch=true;jobs.clear();
        Set<String> seen=new HashSet<>();
        for(int i=0;i<courses.length();i++){
            JSONObject course=courses.optJSONObject(i);
            if(course==null)continue;
            String id=course.optString("id"),name=course.optString("course",course.optString("name")),url=course.optString("url");
            Uri uri=Uri.parse(url);
            if(!TaskStatusActivity.validHomeworkUrl(uri)||!id.matches("[0-9]+")||name.isBlank()
                    ||!normalize(uri.getEncodedPath()).equals("/course/"+id+"/homework")||!seen.add(id)){
                Job invalid=new Job(id,name,url,"");
                sendCourse(invalid,"FAILED",null,false,"课程来源无效或重复，未读取任何作业。");
                continue;
            }
            jobs.add(new Job(id,name,url,normalize(uri.getEncodedPath())));
        }
        handler.postDelayed(()->endPending("课程作业刷新超时，保留原有缓存。"),TIMEOUT_MS);
        try{
            WebProfiles.prepare(true);
            for(Job job:jobs)startJob(job);
        }catch(RuntimeException ignored){endPending("暂时无法读取学校作业。");}
        startingBatch=false;
        maybeEnd();
        return START_NOT_STICKY;
    }

    private static String normalize(String path){return path.endsWith("/")?path.substring(0,path.length()-1):path;}
    private static boolean expected(Job job,Uri uri){return SchoolHomeworkApi.validResponseUrl(job.url,job.page,uri.toString());}

    private void startJob(Job job){
        if(!active||job.done)return;
        String session;try{session=SchoolDirectHomework.cookie(job.url);}catch(RuntimeException e){session=null;}
        if(session==null||session.isBlank()){startWebJob(job);return;}
        final String auth=session;final int token=++job.generation;final long nativeStart=android.os.SystemClock.elapsedRealtime();
        job.nativeRead=SchoolDirectHomework.run(()->{
            try{
                SchoolDirectHomework.Result result=SchoolDirectHomework.readAll(job.url,auth);android.util.Log.i("UniOnePerf","school-list native elapsed="+(android.os.SystemClock.elapsedRealtime()-nativeStart)+"ms");
                handler.post(()->{
                    if(!active||job.done||job.generation!=token)return;
                    if(!SchoolDirectHomework.sameSession(job.url,auth)){fail(job,"登录状态已改变，请重新同步。");return;}
                    if(result.partial())finishJob(job,result.rows().length()>0?"PARTIAL":"FAILED",result.rows().length()>0?result.rows():null,false,"部分作业数据未通过校验");
                    else finishJob(job,"COMPLETE",result.rows(),result.explicitEmpty(),"");
                });
            }catch(Exception e){android.util.Log.i("UniOnePerf","school-list fallback elapsed="+(android.os.SystemClock.elapsedRealtime()-nativeStart)+"ms");handler.post(()->{if(!active||job.done||job.generation!=token)return;if(SchoolDirectHomework.sameSession(job.url,auth))startWebJob(job);else fail(job,"登录状态已改变，请重新同步。");});}
        });
    }

    private void startWebJob(Job job){
        if(!active||job.done)return;
        try{
            WebView w=new WebView(this);job.web=w;
            w.setAlpha(0f);
            w.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));
            w.layout(0,0,1080,1920);
            WebSettings s=w.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
            s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setSupportMultipleWindows(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(w,false);
            w.setWebViewClient(new WebViewClient(){
                @Override public boolean onRenderProcessGone(WebView v,android.webkit.RenderProcessGoneDetail detail){
                    if(v==job.web){job.web=null;WebRendererRecovery.dispose(v);fail(job,"同步暂时中断，请稍后重试。");}else WebRendererRecovery.dispose(v);
                    return true;
                }
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){
                    if(!request.isForMainFrame())return false;
                    if(expected(job,request.getUrl())&&"GET".equals(request.getMethod()))return false;
                    fail(job,"学校会话可能失效，请重新登录。");return true;
                }
                @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap favicon){if(expected(job,Uri.parse(url)))beginPoll(job,url);}
                @Override public void onPageCommitVisible(WebView v,String url){beginPoll(job,url);}
                @Override public void onPageFinished(WebView v,String url){beginPoll(job,url);}
                @Override public void onReceivedError(WebView v,WebResourceRequest request,WebResourceError error){
                    if(request.isForMainFrame())fail(job,"学校作业列表无法载入。");
                }
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest request,WebResourceResponse response){
                    if(request.isForMainFrame())fail(job,"学校作业列表暂不可用。");
                }
            });
            w.loadUrl(SchoolHomeworkApi.requestUrl(job.url,job.page));
        }catch(RuntimeException ignored){fail(job,"暂时无法读取该课程作业。");}
    }

    private void beginPoll(Job job,String url){
        if(!active||job.done||job.web==null)return;
        if(url==null||"about:blank".equals(url))return;if(!expected(job,Uri.parse(url))){fail(job,"学校未返回指定课程作业列表。");return;}
        poll(job,++job.generation,0);
    }

    /** Reuse the established schoolWork parser, requiring visible rows and an explicit empty-list marker. */
    static String schoolWorkScript(){
        return """
            (()=>{
              const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).display!=='none'&&getComputedStyle(e).visibility!=='hidden';
              const text=e=>(e?.innerText||'').trim();
              const sections=[...document.querySelectorAll('.homework-section')].filter(visible);
              const entries=[...document.querySelectorAll('.homework-section .list-item')].filter(visible);
              const existing=EXISTING;
              if(!existing||!Array.isArray(existing.rows))return null;
              if(!entries.length){
                const empty=sections.some(e=>/暂无作业|没有任何作业|没有找到作业/.test(text(e)));
                if(!empty||existing.rows.length||existing.partial)return null;
                return {rows:[],partial:false,explicitEmpty:true};
              }
              const counts=new Map();
              let incomplete=!!existing.partial;
              for(const entry of entries){
                const title=entry.querySelector('.shorten-title');
                if(!visible(title)||!text(title)){incomplete=true;continue;}
                counts.set(text(title),(counts.get(text(title))||0)+1);
                if(!visible(entry.children[2]?.querySelector('.detail')))incomplete=true;
              }
              const rows=existing.rows.filter(row=>row.title&&counts.get(row.title)===1).map(row=>{
                const entry=entries.find(e=>text(e.querySelector('.shorten-title'))===row.title);
                const detail=entry?.children[2]?.querySelector('.detail');
                const time=entry?.querySelector('activity-time-status');
                const dates=visible(time)?text(time).match(/[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}/g):null;
                const out={title:row.title,status:visible(detail)?text(detail):'',date:dates?.length===2?dates[1]:''};
                if(!out.status)incomplete=true;
                // An identically titled hidden/template entry cannot supply this visible entry's link.
                if(row.detailUrl&&[...entry.querySelectorAll('a[href]')].some(a=>visible(a)&&a.href===row.detailUrl))out.detailUrl=row.detailUrl;
                return out;
              });
              if(!rows.length)return null;
              if(rows.length!==entries.length||rows.length!==existing.rows.length)incomplete=true;
              return {rows,partial:incomplete,explicitEmpty:false};
            })()
            """.replace("EXISTING",PageScripts.forPage("schoolWork"));
    }

    private void poll(Job job,int token,long delay){
        handler.postDelayed(()->{
            if(!active||job.done||job.web==null||token!=job.generation)return;
            String url=job.web.getUrl();
            if(url==null||"about:blank".equals(url)){poll(job,token,200);return;}if(!expected(job,Uri.parse(url))){fail(job,"学校会话已改变。");return;}
            job.web.evaluateJavascript(SchoolHomeworkApi.readScript(job.url,job.page),value->{
                if(!active||job.done||job.web==null||token!=job.generation)return;
                try{
                    JSONObject observation=new JSONObject(value);
                    String state=observation.optString("state");JSONArray rows=observation.optJSONArray("rows");
                    boolean empty=observation.optBoolean("explicitEmpty");
                    if("page".equals(state)&&rows!=null){
                        int t=observation.optInt("total",-1);if(job.total<0)job.total=t;else if(job.total!=t)job.partial=true;
                        job.partial|=observation.optBoolean("partial");
                        for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);String key=row.getString("title");if(job.accumulated.containsKey(key)||job.duplicateTitles.contains(key)){job.partial=true;job.accumulated.remove(key);job.duplicateTitles.add(key);}else job.accumulated.put(key,row);}
                        JSONArray observed=new JSONArray(job.accumulated.values());job.lastObserved=new JSONObject().put("rows",observed);
                        if(observation.optBoolean("hasMore")&&!observation.isNull("nextPage")){
                            job.page=observation.getInt("nextPage");job.generation++;job.web.loadUrl(SchoolHomeworkApi.requestUrl(job.url,job.page));return;
                        }
                        if(job.partial||observed.length()==0&&!empty){finishJob(job,observed.length()>0?"PARTIAL":"FAILED",observed.length()>0?observed:null,false,"部分作业数据未通过校验");return;}
                        finishJob(job,"COMPLETE",observed,empty,"");return;
                    }
                    if("invalid".equals(state)||"blocked".equals(state)){fail(job,"作业数据未通过校验");return;}
                }catch(Exception ignored){}
                poll(job,token,POLL_MS);
            });
        },delay);
    }

    private void fail(Job job,String failure){
        if(job.done)return;
        // Partial visible records may be merged; do not mark the course complete.
        JSONArray rows=job.lastObserved==null?null:job.lastObserved.optJSONArray("rows");
        if(rows!=null&&rows.length()>0)finishJob(job,"PARTIAL",rows,false,failure);
        else finishJob(job,"FAILED",null,false,failure);
    }

    private void finishJob(Job job,String outcome,JSONArray rows,boolean explicitEmpty,String failure){
        if(job.done)return;
        job.done=true;job.generation++;
        sendCourse(job,outcome,rows,explicitEmpty,failure);
        close(job);
        if(!startingBatch&&!finishingBatch)maybeEnd();
    }

    private void sendCourse(Job job,String outcome,JSONArray rows,boolean explicitEmpty,String failure){
        if(receiver==null)return;
        Bundle data=new Bundle();data.putString("event","course");data.putString("batchId",batchId);
        data.putString("id",job.id);data.putString("course",job.name);data.putString("url",job.url);
        data.putString("outcome",outcome);data.putBoolean("explicitEmpty",explicitEmpty);data.putString("failure",failure);
        if(rows!=null){data.putString("rows",rows.toString());data.putLong("time",System.currentTimeMillis());}
        receiver.send("COMPLETE".equals(outcome)?1:"PARTIAL".equals(outcome)?2:0,data);
    }

    private static void sendDone(ResultReceiver callback,String batch,String failure){
        Bundle data=new Bundle();data.putString("event","batchComplete");data.putString("batchId",batch);data.putString("failure",failure);
        callback.send(3,data);
    }

    private void close(Job job){if(job.nativeRead!=null){job.nativeRead.cancel(true);job.nativeRead=null;}WebView w=job.web;job.web=null;if(w!=null){w.stopLoading();w.destroy();}}
    private void maybeEnd(){if(!active||startingBatch||finishingBatch)return;for(Job j:jobs)if(!j.done)return;endBatch("");}
    private void endPending(String reason){
        if(!active)return;finishingBatch=true;
        for(Job j:jobs)if(!j.done)fail(j,reason);
        endBatch(reason);
    }
    private void endBatch(String reason){
        if(!active)return;active=false;handler.removeCallbacksAndMessages(null);
        ResultReceiver callback=receiver;receiver=null;
        if(callback!=null)sendDone(callback,batchId,reason);
        jobs.clear();finishingBatch=false;startingBatch=false;
        stopSelfResult(latestStartId);
    }
    @Override public void onDestroy(){
        if(active)endPending("刷新中断，保留原有缓存。");
        handler.removeCallbacksAndMessages(null);
        for(Job j:jobs)close(j);
        super.onDestroy();
    }
}
