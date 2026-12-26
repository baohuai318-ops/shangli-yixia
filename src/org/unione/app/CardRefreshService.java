package org.unione.app;
import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.webkit.*;
import android.view.View;
import org.json.JSONObject;

/** Foreground-triggered, read-only refresh using the shared school WebView session. */
public final class CardRefreshService extends Service {
    private static final String CARD="https://ecard.usst.edu.cn/epay/",PORTAL="https://myportal.usst.edu.cn/";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WebView web;private ResultReceiver receiver;private String studentName="";private boolean done,portal,clickedLogin,clickedCard;private int generation,attempt;
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        ResultReceiver r=i.getParcelableExtra("receiver");if(r==null){stopSelf();return START_NOT_STICKY;}
        if(web!=null&&!done){r.send(0,new Bundle());return START_NOT_STICKY;}
        receiver=r;done=false;attempt=0;portal=false;studentName="";
        try{
            WebProfiles.prepare(true);web=new WebView(this);web.setAlpha(0f);
            web.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));web.layout(0,0,1080,1920);
            WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                    if(v==web){web=null;WebRendererRecovery.dispose(v);finish(null);}else WebRendererRecovery.dispose(v);
                    return true;
                }
                public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest q){
                    if(!q.isForMainFrame())return false;
                    Uri u=q.getUrl();String h=u.getHost();if(h==null||u.getUserInfo()!=null||!h.endsWith(".usst.edu.cn")){fallback();return true;}
                    if("https".equals(u.getScheme()))return false;
                    if("http".equals(u.getScheme())&&"GET".equals(q.getMethod())&&(h.equals("ecard.usst.edu.cn")||h.equals("myportal.usst.edu.cn")||h.equals("ehall.usst.edu.cn"))){v.loadUrl(u.buildUpon().scheme("https").build().toString());return true;}
                    fallback();return true;
                }
                public void onPageFinished(WebView v,String u){poll(++generation,0);}
                public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())fallback();}
                public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame())fallback();}
            });
            web.loadUrl(CARD);handler.postDelayed(()->finish(null),45000);
        }catch(Exception e){finish(null);}
        return START_NOT_STICKY;
    }
    private void fallback(){if(done||web==null)return;if(!portal){portal=true;web.loadUrl(PORTAL);}else finish(null);}
    private void poll(int n,int count){handler.postDelayed(()->{
        if(done||web==null||n!=generation)return;String url=web.getUrl();if(url==null){fallback();return;}Uri u=Uri.parse(url);
        if(CampusSignIn.officialForm(url)){if(count<5)poll(n,count+1);else finish(null);return;}
        if("ecard.usst.edu.cn".equals(u.getHost())){
            web.evaluateJavascript("""
              (()=>{const docs=[document];for(let i=0;i<docs.length&&i<12;i++)for(const f of docs[i].querySelectorAll('frame,iframe'))try{if(f.contentDocument&&!docs.includes(f.contentDocument))docs.push(f.contentDocument)}catch(e){}
              for(const d of docs){if(d.location.origin!=="https://ecard.usst.edu.cn"||d.location.pathname!=="/epay/index/persontop.jsp")continue;
              const matches=[...d.querySelectorAll("span.xt-span")].map(e=>(e.innerText||"").trim().match(/账号\\s*[：:]\\s*\\d+\\s+余额\\s*[：:]\\s*([0-9]{1,7}(?:[.][0-9]{1,2})?)\\s*元/)).filter(Boolean);if(matches.length===1){
  const names=[...d.querySelectorAll(".xt-geren .xt-exit span.xt-span span.xt-yanse")].map(e=>(e.innerText||"").trim()).filter(t=>/^[一-龥·]{2,8}$/.test(t));
  return {amount:matches[0][1],name:names.length===1?names[0]:""};
}}return null;})()
              """,val->{if(done||generation!=n)return;try{if(val!=null&&!val.equals("null")){JSONObject result=new JSONObject(val);String amount=result.optString("amount");String name=result.optString("name");if(name.matches("[一-龥·]{2,8}"))studentName=name;if(amount.matches("[0-9]{1,7}(?:[.][0-9]{1,2})?")){finish(amount);return;}}}catch(Exception ignored){}if(count<14)poll(n,count+1);else fallback();});return;
        }
        if("myportal.usst.edu.cn".equals(u.getHost())){
            String js="""
              (()=>{const v=e=>e.getClientRects().length&&getComputedStyle(e).visibility!=="hidden";const nodes=[...document.querySelectorAll("a,button,[role=button],span")].filter(v);
              const login=nodes.find(e=>/^(您好[，,]?\\s*请登录|登录|请登录)$/.test((e.innerText||"").trim()));
              if(login&&!LOGIN){const a=login.closest("a,button,[role=button]")||login;if(a.tagName==="A")a.target="_self";a.click();return "login";}
              const card=nodes.find(e=>/^(校园卡|一卡通服务|校园一卡通|一卡通门户网站|一卡通余额|校园卡余额)$/.test((e.innerText||"").trim()));
              if(card&&!CARDCLICK&&!login){const a=card.closest("a,button,[role=button]")||card;if(a.tagName==="A")a.target="_self";a.click();return "card";}return null;})()
              """.replace("LOGIN",clickedLogin?"true":"false").replace("CARDCLICK",clickedCard?"true":"false");
            web.evaluateJavascript(js,val->{if(done||generation!=n)return;if("\"login\"".equals(val))clickedLogin=true;if("\"card\"".equals(val))clickedCard=true;if(count<23)poll(n,count+1);else finish(null);});return;
        }
        if(count<12)poll(n,count+1);else fallback();
    },650);}
    private void finish(String amount){
        if(done)return;done=true;handler.removeCallbacksAndMessages(null);Bundle out=new Bundle();if(amount!=null){out.putString("amount",amount);out.putLong("time",System.currentTimeMillis());if(!studentName.isBlank())out.putString("studentName",studentName);}
        if(receiver!=null)receiver.send(amount==null?0:1,out);receiver=null;
        if(web!=null){web.stopLoading();web.destroy();web=null;}stopSelf();
    }
    @Override public void onDestroy(){if(!done){done=true;handler.removeCallbacksAndMessages(null);if(web!=null){web.stopLoading();web.destroy();web=null;}}super.onDestroy();}
}