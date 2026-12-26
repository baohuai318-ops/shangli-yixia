package org.unione.app;

import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.View;
import android.webkit.*;
import org.json.JSONObject;
import java.util.Map;

/** User-triggered, read-only dorm lookup through established official school SSO. */
public final class DormRefreshService extends Service {
    private static final String ENTRY="https://ssgl.usst.edu.cn/default.aspx";
    static final String API="https://ssgl.usst.edu.cn/api/Voucher/GetDormElectricityFees?IsLoadData=false";
    private static final String ORIGIN="https://ssgl.usst.edu.cn";
    private static final String ENDPOINT="/api/Voucher/GetDormElectricityFees";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WebView web;
    private ResultReceiver receiver;
    private boolean done,queryStarted;
    private int generation;

    @Override public IBinder onBind(Intent i){return null;}

    private static boolean official(Uri u){
        if(u==null||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))return false;
        String host=u.getHost();
        return "https".equals(u.getScheme())&&("ssgl.usst.edu.cn".equals(host)||"ids6.usst.edu.cn".equals(host));
    }
    private static boolean response(Uri u){
        return official(u)&&"ssgl.usst.edu.cn".equals(u.getHost())&&ENDPOINT.equals(u.getEncodedPath())
                &&"IsLoadData=false".equals(u.getEncodedQuery())&&u.getFragment()==null;
    }

    @Override public int onStartCommand(Intent request,int flags,int startId){
        ResultReceiver r=request==null?null:request.getParcelableExtra("receiver");
        if(r==null){stopSelf();return START_NOT_STICKY;}
        if(web!=null&&!done){Bundle b=new Bundle();b.putString("error","busy");r.send(0,b);return START_NOT_STICKY;}
        receiver=r;done=false;queryStarted=false;generation++;
        try{
            WebProfiles.prepare(true);
            web=new WebView(this);web.setAlpha(0f);
            web.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));
            web.layout(0,0,1080,1920);
            WebSettings s=web.getSettings();
            s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setSupportMultipleWindows(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            java.util.regex.Matcher chrome=java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(s.getUserAgentString());
            if(chrome.find())s.setUserAgentString("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "+chrome.group()+" Safari/537.36");
            CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                    if(v==web){web=null;WebRendererRecovery.dispose(v);fail("renderer");}else WebRendererRecovery.dispose(v);
                    return true;
                }
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){
                    if(!req.isForMainFrame())return false;
                    Uri u=req.getUrl();
                    if(queryStarted){if(response(u)&&"GET".equals(req.getMethod()))return false;fail("auth");return true;}
                    // Follow only normal school HTTPS SSO redirects. Upgrade the school's
                    // legacy cleartext dorm redirect before a GET ever leaves the app.
                    if(official(u)&&"GET".equals(req.getMethod()))return false;
                    if("http".equals(u.getScheme())&&"ssgl.usst.edu.cn".equals(u.getHost())&&u.getUserInfo()==null&&
                            (u.getPort()==-1||u.getPort()==80)&&"GET".equals(req.getMethod())){
                        v.loadUrl(u.buildUpon().scheme("https").encodedAuthority("ssgl.usst.edu.cn").build().toString());return true;
                    }
                    fail("auth");return true;
                }
                @Override public void onPageFinished(WebView v,String url){page(url);}
                @Override public void onPageCommitVisible(WebView v,String url){page(url);}
                @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError e){if(req.isForMainFrame())fail("network");}
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest req,WebResourceResponse res){if(req.isForMainFrame())fail(res.getStatusCode()==401||res.getStatusCode()==403?"auth":"network");}
            });
            web.loadUrl(ENTRY);handler.postDelayed(()->fail("timeout"),18000);
        }catch(RuntimeException ex){fail("network");}
        return START_NOT_STICKY;
    }

    private void page(String url){
        if(done||web==null||url==null||"about:blank".equals(url))return;
        Uri u=Uri.parse(url);if(!official(u)){fail("auth");return;}
        if(queryStarted){
            if(!response(u))return; // late callback from preceding entry page
            final int token=++generation;parse(token,0);return;
        }
        if("ids6.usst.edu.cn".equals(u.getHost())){
            // SSO may have an active session and be redirecting. Never complete
            // credentials or captcha in this background WebView.
            final int token=++generation;
            handler.postDelayed(()->{if(!done&&token==generation&&web!=null&&
                    "ids6.usst.edu.cn".equals(Uri.parse(web.getUrl()==null?"":web.getUrl()).getHost()))fail("auth");},2300);
            return;
        }
        final int token=++generation;handler.postDelayed(()->{
            if(done||web==null||queryStarted||token!=generation)return;
            Uri current=Uri.parse(web.getUrl()==null?"":web.getUrl());
            if(!official(current)||!"ssgl.usst.edu.cn".equals(current.getHost()))return;
            // Normal desktop same-site session navigation; the verified read-only
            // endpoint determines whether the school actually authenticated us.
            queryStarted=true;
            web.loadUrl(API,Map.of("Access_platform","pc","Referer",ORIGIN+"/SSGL/StuMobile/StuView/VoucherCenter.html"));
        },350);
    }

    /** Project only the meter values from the response, never return any identity
     * or dorm location to Java/IPC, and never interpret missing data as zero. */
    static String meterScript(){return """
      (() => {
        if(location.origin!=="https://ssgl.usst.edu.cn"||location.pathname!=="/api/Voucher/GetDormElectricityFees"||location.search!=="?IsLoadData=false")return {error:"auth"};
        let x;const body=(document.body?.innerText||"").trim();if(!body)return {error:"pending"};
        try{x=JSON.parse(body)}catch(e){return {error:"invalid"}}
        if(!x||typeof x!=="object")return {error:"invalid"};
        if(x.Status===999||x.Status==="999")return {error:"auth"};
        if(x.Status!==200||x.Success!==true||!x.Data||typeof x.Data!=="object")return {error:"invalid"};
        const d=x.Data;
        if(typeof d.HasZM!=="boolean"||typeof d.HasKT!=="boolean"||
           typeof d.ZMFlg!=="boolean"||typeof d.KTFlg!=="boolean")return {error:"invalid"};
        const number=(v,unit)=>{
          if(typeof v==="number")return Number.isFinite(v)&&Math.abs(v)<1e8?String(v):null;
          if(typeof v!=="string")return null;
          const m=v.trim().match(/^(-?\\d{1,8}(?:\\.\\d{1,4})?)\\s*(元|度|kWh|千瓦时)?$/);
          if(!m||m[2]&&(unit==="money"?m[2]!=="元":m[2]==="元"))return null;
          return m[1];
        };
        const hasLighting=d.HasZM,hasAir=d.HasKT;
        const lightingMoney=hasLighting&&d.ZMFlg?number(d.SurplusZMMoney,"money"):null;
        const lightingKwh=hasLighting&&d.ZMFlg?number(d.SurplusZM,"kwh"):null;
        const airMoney=hasAir&&d.KTFlg?number(d.SurplusKTMoney,"money"):null;
        const airKwh=hasAir&&d.KTFlg?number(d.SurplusKT,"kwh"):null;
        return {hasLighting,hasAir,lightingAvailable:lightingMoney!==null||lightingKwh!==null,
                airAvailable:airMoney!==null||airKwh!==null,lightingMoney,lightingKwh,airMoney,airKwh};
      })()
      """;}

    private void parse(int token,int attempt){
        if(done||web==null||token!=generation)return;
        if(!response(Uri.parse(web.getUrl()==null?"":web.getUrl()))){fail("auth");return;}
        web.evaluateJavascript(meterScript(),value->{
            if(done||web==null||token!=generation)return;
            try{
                JSONObject projected=new JSONObject(value);
                String error=projected.optString("error","");
                if("pending".equals(error)&&attempt<5){handler.postDelayed(()->parse(token,attempt+1),180);return;}
                if(!error.isEmpty()){fail("auth".equals(error)?"auth":"invalid");return;}
                Bundle out=new Bundle();
                for(String key:new String[]{"hasLighting","hasAir","lightingAvailable","airAvailable"}){
                    if(!(projected.get(key) instanceof Boolean)){fail("invalid");return;}
                    out.putBoolean(key,projected.getBoolean(key));
                }
                for(String key:new String[]{"lightingKwh","lightingMoney","airKwh","airMoney"}){
                    if(projected.isNull(key))continue;
                    String v=projected.optString(key,"");
                    if(v.matches("-?[0-9]{1,8}(?:\\.[0-9]{1,4})?"))out.putString(key,v);
                }
                if(out.containsKey("lightingKwh"))out.putString("amount",out.getString("lightingKwh"));
                out.putLong("time",System.currentTimeMillis());
                finish(1,out);
            }catch(Exception e){fail("invalid");}
        });
    }

    private void fail(String error){Bundle b=new Bundle();b.putString("error",error);finish(0,b);}
    private void finish(int result,Bundle out){
        if(done)return;done=true;generation++;handler.removeCallbacksAndMessages(null);
        ResultReceiver r=receiver;receiver=null;if(r!=null)r.send(result,out);
        if(web!=null){web.stopLoading();web.destroy();web=null;}stopSelf();
    }
    @Override public void onDestroy(){
        if(!done){done=true;generation++;handler.removeCallbacksAndMessages(null);if(web!=null){web.stopLoading();web.destroy();web=null;}}
        super.onDestroy();
    }
}