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
import org.json.JSONObject;

/** Quiet, foreground-triggered refresh of one exact school homework row. */
public final class TaskStatusService extends Service {
    private static final long TIMEOUT_MS=12000;
    private static final long POLL_MS=200;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WebView web; private java.util.concurrent.Future<?> nativeRead;
    private ResultReceiver receiver;
    private String taskId,title,sourceUrl,matchedStatus;private int page,matches,total=-1;private boolean incomplete;
    private boolean done=true;
    private int generation,latestStartId;private boolean shapeLogged;

    @Override public IBinder onBind(Intent intent){return null;}

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        latestStartId=startId;
        if(intent==null){if(done)stopSelfResult(startId);return START_NOT_STICKY;}
        ResultReceiver requested=intent.getParcelableExtra("receiver");
        if(requested==null){if(done)stopSelfResult(startId);return START_NOT_STICKY;}
        String requestedId=intent.getStringExtra("id");
        String requestedTitle=intent.getStringExtra("title");
        if(!done){
            send(requested,requestedId,requestedTitle,"","已有作业状态正在刷新，请稍后重试。");
            return START_NOT_STICKY;
        }
        String source=intent.getStringExtra("url");
        Uri uri=Uri.parse(source==null?"":source);
        if(requestedId==null||requestedId.isBlank()||requestedTitle==null||requestedTitle.isBlank()||!TaskStatusActivity.validHomeworkUrl(uri)){
            send(requested,requestedId,requestedTitle,"","无效的作业来源，未读取平台状态。");
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        receiver=requested;
        taskId=requestedId;
        title=requestedTitle;
        sourceUrl=source;page=1;matches=0;matchedStatus="";total=-1;incomplete=false;
        done=false;shapeLogged=false;
        generation++;
        handler.postDelayed(()->finish("","单项状态刷新超时，未确认提交结果。"),TIMEOUT_MS);
        try{WebProfiles.prepare(true);startNative();}catch(RuntimeException unavailable){finish("","暂时无法刷新学校作业状态。");}
        return START_NOT_STICKY;
    }

    private void startNative(){
        final String auth=SchoolDirectHomework.cookie(sourceUrl);if(auth==null||auth.isBlank()){startWeb();return;}
        final int token=generation;final String source=sourceUrl;final long nativeStart=android.os.SystemClock.elapsedRealtime();
        nativeRead=SchoolDirectHomework.run(()->{
            try{
                SchoolDirectHomework.Result result=SchoolDirectHomework.readAll(source,auth);android.util.Log.i("UniOnePerf","school-status native elapsed="+(android.os.SystemClock.elapsedRealtime()-nativeStart)+"ms");
                handler.post(()->{
                    if(done||generation!=token)return;
                    if(!SchoolDirectHomework.sameSession(source,auth)){finish("","登录状态已改变，未确认提交结果。");return;}
                    if(result.partial()){finish("","学校作业数据不完整，未确认提交结果。");return;}
                    int count=0;String status="";for(int i=0;i<result.rows().length();i++){JSONObject row=result.rows().optJSONObject(i);if(row!=null&&title.trim().equals(row.optString("title").trim())){count++;status=row.optString("status");}}
                    if(count==1)finish(status,"");else finish("","未唯一确认这份作业状态");
                });
            }catch(Exception e){handler.post(()->{if(done||generation!=token)return;if(SchoolDirectHomework.sameSession(source,auth))startWeb();else finish("","登录状态已改变，未确认提交结果。");});}
        });
    }

    private void startWeb(){
        try{
            web=new WebView(this);web.setAlpha(0f);
            web.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));web.layout(0,0,1080,1920);
            WebSettings settings=web.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            settings.setSupportMultipleWindows(false);
            settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                    if(!request.isForMainFrame())return false;
                    if(isExpectedPage(request.getUrl())&&"GET".equals(request.getMethod()))return false;
                    finish("","学校会话可能失效，未确认作业状态，请重新登录。");
                    return true;
                }
                @Override public void onPageStarted(WebView view,String url,android.graphics.Bitmap favicon){if(isExpectedPage(Uri.parse(url)))beginPoll(url);}
                @Override public void onPageCommitVisible(WebView view,String url){beginPoll(url);}
                @Override public void onPageFinished(WebView view,String url){beginPoll(url);}
                @Override public void onReceivedError(WebView view,WebResourceRequest request,WebResourceError error){
                    if(request.isForMainFrame())finish("","作业列表无法载入，状态未知。");
                }
                @Override public void onReceivedHttpError(WebView view,WebResourceRequest request,WebResourceResponse error){
                    if(request.isForMainFrame())finish("","学校作业列表暂不可用，状态未知。");
                }
            });
            web.loadUrl(SchoolHomeworkApi.requestUrl(sourceUrl,page));
        }catch(RuntimeException unavailable){finish("","暂时无法刷新学校作业状态。");}
    }

    private static String normalizePath(String value){
        return value.endsWith("/")?value.substring(0,value.length()-1):value;
    }

    private boolean isExpectedPage(Uri uri){return SchoolHomeworkApi.validResponseUrl(sourceUrl,page,uri.toString());}

    private void beginPoll(String url){
        if(done||web==null)return;
        if(url==null||"about:blank".equals(url))return;
        if(!isExpectedPage(Uri.parse(url))){
            Uri actual=Uri.parse(url);
            finish("","学校未返回指定课程的作业列表。");
            return;
        }
        poll(++generation,0);
    }

    private void poll(int token,long delay){
        handler.postDelayed(()->{
            if(done||web==null||token!=generation)return;
            String url=web.getUrl();
            if(url==null||"about:blank".equals(url)){poll(token,200);return;}if(!isExpectedPage(Uri.parse(url))){finish("","学校会话已改变，状态未知。");return;}
            web.evaluateJavascript(SchoolHomeworkApi.readScript(sourceUrl,page),value->{
                if(done||web==null||token!=generation)return;
                try{
                    JSONObject result=new JSONObject(value);
                    String state=result.optString("state");
                    if("page".equals(state)){
                        org.json.JSONArray rows=result.optJSONArray("rows");int seenTotal=result.optInt("total",-1);
                        if(total<0)total=seenTotal;else if(total!=seenTotal)incomplete=true;
                        incomplete|=result.optBoolean("partial")||rows==null;
                        if(rows!=null)for(int j=0;j<rows.length();j++){
                            JSONObject row=rows.optJSONObject(j);if(row!=null&&title.trim().equals(row.optString("title").trim())){matches++;matchedStatus=row.optString("status");}
                        }
                        if(result.optBoolean("hasMore")&&!result.isNull("nextPage")){
                            page=result.getInt("nextPage");generation++;web.loadUrl(SchoolHomeworkApi.requestUrl(sourceUrl,page));return;
                        }
                        if(!incomplete&&matches==1){finish(matchedStatus,"");return;}
                        finish("","未唯一确认这份作业状态");return;
                    }
                    if("invalid".equals(state)||"blocked".equals(state)){finish("","学校作业数据未通过校验");return;}
                }catch(Exception ignored){}
                poll(token,POLL_MS);
            });
        },delay);
    }

    private static void send(ResultReceiver callback,String id,String title,String raw,String failure){
        String submission=TaskStatusActivity.submissionFor(raw);
        boolean known=!"UNKNOWN".equals(submission);
        Bundle result=new Bundle();
        result.putString("id",id);
        result.putString("title",title);
        result.putString("status",raw);
        result.putString("submission",submission);
        result.putBoolean("known",known);
        result.putString("failure",failure);
        if(known)result.putLong("time",System.currentTimeMillis());
        callback.send(known?1:0,result);
    }

    private void finish(String raw,String failure){
        if(done)return;
        done=true;
        generation++;
        handler.removeCallbacksAndMessages(null);
        ResultReceiver callback=receiver;receiver=null;
        if(callback!=null)send(callback,taskId,title,raw,failure);
        closeWeb();
        stopSelfResult(latestStartId);
    }

    private void closeWeb(){if(nativeRead!=null){nativeRead.cancel(true);nativeRead=null;}
        WebView view=web;web=null;
        if(view!=null){view.stopLoading();view.destroy();}
    }

    @Override public void onDestroy(){
        if(!done){
            done=true;
            handler.removeCallbacksAndMessages(null);
            ResultReceiver callback=receiver;receiver=null;
            if(callback!=null)send(callback,taskId,title,"","状态刷新中断，未确认提交结果。");
        }
        closeWeb();
        super.onDestroy();
    }
}
