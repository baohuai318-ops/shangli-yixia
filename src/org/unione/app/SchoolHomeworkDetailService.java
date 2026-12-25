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

/** Quiet, read-only detail lookup using the observed first-party homework-list GET. */
public final class SchoolHomeworkDetailService extends Service {
    private static final long TIMEOUT_MS=12000,POLL_MS=150;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WebView web; private java.util.concurrent.Future<?> nativeRead;
    private ResultReceiver receiver;
    private String id,title,source;
    private int page,generation,latestStartId,matched,expectedTotal=-1,expectedPages=-1;
    private JSONObject found;
    private boolean done=true;

    @Override public IBinder onBind(Intent intent){return null;}

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        latestStartId=startId;
        if(intent==null){if(done)stopSelfResult(startId);return START_NOT_STICKY;}
        ResultReceiver requested=intent.getParcelableExtra("receiver");
        if(requested==null){if(done)stopSelfResult(startId);return START_NOT_STICKY;}
        String requestId=intent.getStringExtra("id"),requestTitle=intent.getStringExtra("title"),requestUrl=intent.getStringExtra("url");
        if(!done){send(requested,requestId,requestTitle,null,"另一份作业详情正在读取，请稍后重试。");return START_NOT_STICKY;}
        if(requestId==null||requestId.isBlank()||requestTitle==null||requestTitle.isBlank()||SchoolHomeworkApi.requestUrl(requestUrl,1)==null){
            send(requested,requestId,requestTitle,null,"无效的作业来源，未读取平台详情。");stopSelfResult(startId);return START_NOT_STICKY;
        }
        receiver=requested;id=requestId;title=requestTitle;source=requestUrl;done=false;matched=0;found=null;expectedTotal=-1;expectedPages=-1;page=1;generation++;
        handler.postDelayed(()->finish(null,"作业详情读取超时，请稍后重试。"),TIMEOUT_MS);
        try{WebProfiles.prepare(true);startNative();}catch(RuntimeException ignored){finish(null,"暂时无法读取学校作业详情。");}
        return START_NOT_STICKY;
    }
    private void startNative(){
        final String auth=SchoolDirectHomework.cookie(source);if(auth==null||auth.isBlank()){startWeb();return;}
        final int token=generation;final String url=source,wanted=title;final long nativeStart=android.os.SystemClock.elapsedRealtime();
        nativeRead=SchoolDirectHomework.run(()->{
            try{JSONObject result=SchoolDirectHomework.readDetail(url,auth,wanted);android.util.Log.i("UniOnePerf","school-detail native elapsed="+(android.os.SystemClock.elapsedRealtime()-nativeStart)+"ms");handler.post(()->{if(done||generation!=token)return;if(!SchoolDirectHomework.sameSession(url,auth)){finish(null,"登录状态已改变，未读取详情。");return;}finish(result,result.optString("failure"));});}
            catch(Exception e){handler.post(()->{if(done||generation!=token)return;if(SchoolDirectHomework.sameSession(url,auth))startWeb();else finish(null,"登录状态已改变，未读取详情。");});}
        });
    }
    private void startWeb(){
        try{
            web=new WebView(this);web.setAlpha(0f);
            web.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));web.layout(0,0,1080,1920);
            WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){
                    if(!request.isForMainFrame())return false;
                    if("GET".equals(request.getMethod())&&SchoolHomeworkApi.validResponseUrl(source,page,request.getUrl().toString()))return false;
                    finish(null,"学校会话可能失效或详情来源已改变，请重新登录。");return true;
                }
                @Override public void onPageCommitVisible(WebView v,String url){begin(url);}
                @Override public void onPageFinished(WebView v,String url){begin(url);}
                @Override public void onReceivedError(WebView v,WebResourceRequest request,WebResourceError error){if(request.isForMainFrame()&&!previous(request.getUrl().toString()))finish(null,"学校作业详情暂不可用。");}
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest request,WebResourceResponse response){if(request.isForMainFrame()&&!previous(request.getUrl().toString()))finish(null,"学校作业详情暂不可用。");}
            });loadPage();
        }catch(RuntimeException ignored){finish(null,"暂时无法读取学校作业详情。");}
    }

    private void loadPage(){String url=SchoolHomeworkApi.requestUrl(source,page);if(url==null){finish(null,"超过已验证的作业页范围，未确认唯一作业。");return;}generation++;web.loadUrl(url);}
    private boolean previous(String url){return page>1&&SchoolHomeworkApi.validResponseUrl(source,page-1,url);}
    private void begin(String url){if(done||web==null)return;if(previous(url))return;
        if(!SchoolHomeworkApi.validResponseUrl(source,page,url)){finish(null,"学校未返回指定课程的作业查询页面。");return;}poll(++generation,0);}

    private void poll(int token,long delay){handler.postDelayed(()->{
        if(done||web==null||token!=generation)return;String current=web.getUrl();
        if(!SchoolHomeworkApi.validResponseUrl(source,page,current)){finish(null,"学校会话已改变，未读取详情。");return;}
        web.evaluateJavascript(detailPageScript(source,page,title),value->{
            if(done||web==null||token!=generation)return;
            try{
                JSONObject data=new JSONObject(value);String state=data.optString("state");
                if("invalid".equals(state)||"blocked".equals(state)){finish(null,"学校返回的作业名单不完整，无法确认唯一作业。");return;}
                if("page".equals(state)){
                    int pages=data.optInt("pages",-1),total=data.optInt("total",-1),matches=data.optInt("matches",-1);
                    if(pages<0||pages>SchoolHomeworkApi.MAX_PAGES||total<0||matches<0||data.optBoolean("invalid")){
                        finish(null,"学校作业名单不完整或超出验证范围，无法确认唯一作业。");return;
                    }
                    if(expectedPages<0){expectedPages=pages;expectedTotal=total;}
                    else if(pages!=expectedPages||total!=expectedTotal){finish(null,"学校作业名单在刷新期间发生变化，请重新读取。");return;}
                    matched+=matches;
                    if(matched>1){finish(null,"存在同名作业，未读取不确定的作业详情。");return;}
                    if(matches==1){found=data.optJSONObject("target");if(found==null){finish(null,"学校未提供此作业的有效详情。");return;}}
                    if(page<pages){page++;loadPage();return;}
                    if(matched==1&&found!=null){finish(found,found.optString("failure"));return;}
                    finish(null,"没有找到这份已发布的作业。");return;
                }
            }catch(Exception ignored){}
            poll(token,POLL_MS);
        });
    },delay);}

    /** Direct API document parser. Only the exact requested title can produce detail. */
    static String detailPageScript(String source,int page,String title){
        String courseId=SchoolHomeworkApi.courseId(source);if(courseId.isEmpty()||page<1||page>SchoolHomeworkApi.MAX_PAGES||title==null||title.isBlank())return "({state:'blocked'})";
        return """
            (()=>{
              const wantedTitle=EXPECTED_TITLE,expectedPage=EXPECTED_PAGE,pageSize=EXPECTED_SIZE;
              const u=new URL(location.href);
              if(u.protocol!=='https:'||u.hostname!=='1906.usst.edu.cn'||u.username||u.password||(u.port&&u.port!=='443')||u.hash||u.pathname!=='/api/courses/EXPECTED_COURSE/homework-activities')return {state:'blocked'};
              const query={conditions:'{"itemsSortBy":{"predicate":"module","reverse":false}}',page:String(expectedPage),page_size:String(pageSize),reloadPage:'false'};
              if([...u.searchParams.keys()].length!==4||Object.keys(query).some(k=>u.searchParams.getAll(k).length!==1||u.searchParams.get(k)!==query[k]))return {state:'blocked'};
              const raw=document.body?.innerText;if(typeof raw!=='string'||!raw.trim()||raw.length>4000000)return {state:'wait'};
              let data;try{data=JSON.parse(raw);}catch(e){return {state:'wait'};}
              if(!data||!Array.isArray(data.homework_activities))return {state:'invalid'};
              const items=data.homework_activities,page=data.page,pages=data.pages,total=data.total;
              const n=x=>Number.isSafeInteger(x)&&x>=0;
              if(!n(page)||page!==expectedPage||!n(pages)||!n(total)||items.length>pageSize)return {state:'invalid'};
              if((total===0?(pages!==0&&pages!==1||page!==1):pages!==Math.ceil(total/pageSize)||page>pages)||items.length!==Math.min(pageSize,Math.max(0,total-(page-1)*pageSize)))return {state:'invalid'};
              // Re-emit a restricted set of formatting tags with ALL attributes
              // removed. Escape stray angle brackets; suppress non-text elements.
              // DOMParser therefore receives no remote URLs or executable markup.
              function safeText(html){
                if(typeof html!=='string')return null;
                if(html.length>250000)return null;
                const suppressed=new Set(['script','style','iframe','object','embed','template','noscript','svg','math','textarea']);
                const block=new Set(['p','div','li','h1','h2','h3','h4','h5','h6','ul','ol','tr','table','section','article','pre','blockquote']);
                const inline=new Set(['b','strong','i','em','u','span','code','sub','sup','td','th']);
                const token=/<!--[\\s\\S]*?-->|<\\/?[A-Za-z][^>]*>/g;
                const escape=s=>s.replace(/</g,'&lt;').replace(/>/g,'&gt;');
                let out='',last=0,skip='',match;
                while((match=token.exec(html))!==null){
                  if(!skip)out+=escape(html.slice(last,match.index));last=token.lastIndex;
                  const tag=match[0].match(/^<(\\/?)([A-Za-z][A-Za-z0-9:-]*)/);if(!tag)continue;
                  const closing=tag[1]==='/',name=tag[2].toLowerCase();
                  if(skip){if(closing&&name===skip)skip='';continue;}
                  if(!closing&&suppressed.has(name)){if(!/\\/\\s*>$/.test(match[0]))skip=name;continue;}
                  if(name==='br'||name==='hr'){out+='\\n';continue;}
                  if(block.has(name)){out+='\\n';continue;}
                  if(inline.has(name)){if(closing&&(name==='td'||name==='th'))out+=' ';continue;}
                  // All other tags including links, images and their attributes are ignored.
                }
                if(!skip)out+=escape(html.slice(last));
                const inert=new DOMParser().parseFromString('<!doctype html><body>'+out,'text/html');
                return (inert.body?.textContent||'').replace(/\\r\\n/g,'\\n').replace(/\\u00a0/g,' ').replace(/[ \\t]+\\n/g,'\\n').replace(/\\n{3,}/g,'\\n\\n').trim();
              }
              let count=0,invalid=false,target=null;
              for(const item of items){
                if(!item||typeof item!=='object'||typeof item.published!=='boolean'||typeof item.type!=='string'||!item.type){invalid=true;continue;}
                if(!item.published||item.type!=='homework')continue;
                if(typeof item.title!=='string'||!item.title.trim()){invalid=true;continue;}
                if(item.title.trim()!==wantedTitle.trim())continue;
                count++;if(count!==1)continue;
                if(!Number.isSafeInteger(item.id)||item.id<1){invalid=true;continue;}
                const notes=[];let body='';
                const description=item.data?.description;
                if(description===null)body='';else {
                  const clean=safeText(description);
                  if(clean===null)notes.push('学校未提供可读取的作业正文。');
                  else if(clean.length>20000){body=clean.slice(0,20000);notes.push('作业正文过长，当前仅显示前 20000 个字符。');}
                  else body=clean;
                }
                const files=[];const seen=new Set();
                if(!Array.isArray(item.uploads))notes.push('学校未提供可确认的附件列表。');
                else for(const file of item.uploads){
                  if(!file||file.allow_download!==true||file.deleted||!Number.isSafeInteger(file.reference_id)||file.reference_id<1)continue;
                  if(typeof file.name!=='string'||!file.name.trim()||file.name.trim().length>255)continue;
                  const name=file.name.trim();if(/[\\/\\\\\\u0000-\\u001f]/.test(name)||name==='.'||name==='..')continue;
                  if(seen.has(file.reference_id))continue;seen.add(file.reference_id);
                  files.push({name,url:'https://1906.usst.edu.cn/api/uploads/reference/'+file.reference_id+'/blob'});
                }
                target={body,files,status:item.submitted===true?'已交':item.submitted===false?'未交':'',failure:notes.join(' ')};
                if(typeof item.data?.allow_retract==='boolean')target.allowRetract=item.data.allow_retract;
                if(typeof item.enable_edit==='boolean')target.enableEdit=item.enable_edit;
              }
              return {state:'page',page,pages,total,matches:count,invalid,target:count===1?target:null};
            })()
            """.replace("EXPECTED_PAGE",String.valueOf(page)).replace("EXPECTED_SIZE",String.valueOf(SchoolHomeworkApi.PAGE_SIZE))
                .replace("EXPECTED_COURSE",courseId).replace("EXPECTED_TITLE",JSONObject.quote(title));
    }

    private static void send(ResultReceiver callback,String id,String title,JSONObject detail,String failure){
        Bundle out=new Bundle();out.putString("id",id);out.putString("title",title);out.putString("failure",failure);
        out.putString("body",detail==null?"":detail.optString("body"));
        JSONArray files=detail==null?null:detail.optJSONArray("files");out.putString("files",files==null?"[]":files.toString());
        out.putString("status",detail==null?"":detail.optString("status"));
        if(detail!=null&&detail.opt("allowRetract") instanceof Boolean value)out.putBoolean("allowRetract",value);
        if(detail!=null&&detail.opt("enableEdit") instanceof Boolean value)out.putBoolean("enableEdit",value);
        callback.send(detail==null?0:1,out);
    }

    private void finish(JSONObject detail,String failure){if(done)return;done=true;generation++;handler.removeCallbacksAndMessages(null);
        ResultReceiver callback=receiver;receiver=null;if(callback!=null)send(callback,id,title,detail,failure);closeWeb();stopSelfResult(latestStartId);}
    private void closeWeb(){if(nativeRead!=null){nativeRead.cancel(true);nativeRead=null;}WebView w=web;web=null;if(w!=null){w.stopLoading();w.destroy();}}
    @Override public void onDestroy(){if(!done){done=true;handler.removeCallbacksAndMessages(null);ResultReceiver callback=receiver;receiver=null;if(callback!=null)send(callback,id,title,null,"读取已中断。");}closeWeb();super.onDestroy();}
}
