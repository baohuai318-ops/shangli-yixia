package org.unione.app;

import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.View;
import android.webkit.*;
import org.json.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Foreground-triggered read-only, verified recent transactions on the existing campus web profile.
 * The full-history list was not independently verified in this build. No fabricated totals,
 * credential storage, payment or other external write is performed.
 */
public final class CardSpendingService extends Service {
    private static final String CARD="https://ecard.usst.edu.cn/epay/";
    private static final String HOME="https://ecard.usst.edu.cn/epay/myepay/index";
    private static final String PORTAL="https://myportal.usst.edu.cn/";
    private static final long LIMIT=45000L, POLL=650L;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WebView web;
    private ResultReceiver receiver;
    private boolean done,portal,clickedLogin,clickedCard,homeRequested;
    private int generation;

    // Positive identification: ONLY the verified ecard homepage and #all tab table, with
    // all five known columns. Never read account numbers, transaction/order identifiers,
    // action links, other tabs or unrelated tables.
    static final String SCRIPT="""
      (()=>{try{
        const docs=[document];
        for(let i=0;i<docs.length&&i<12;i++)for(const f of docs[i].querySelectorAll('frame,iframe'))try{
          if(f.contentDocument&&!docs.includes(f.contentDocument))docs.push(f.contentDocument);
        }catch(e){}
        const norm=s=>(s||'').replace(/\\s+/g,' ').trim();
        const key=s=>norm(s).replace(/\\s/g,'');
        const text=e=>norm(e?.innerText||e?.textContent||'');
        let session=false,homepage=false;
        for(const d of docs){
          if(d.location.origin!=='https://ecard.usst.edu.cn')continue;
          if(d.location.pathname==='/epay/index/persontop.jsp'&&d.querySelector('.xt-geren .xt-exit span.xt-span'))session=true;
          if(d.location.pathname!=='/epay/myepay/index')continue;
          homepage=true;
          const candidates=[];
          for(const table of d.querySelectorAll('#all table')){
            for(const header of table.rows){
              const heads=[...header.cells].map(c=>key(c.textContent));
              const indices=['创建时间','名称','对方','金额','状态','操作'].map(v=>heads.indexOf(v));
              if(indices.some(n=>n<0)||new Set(heads).size!==heads.length)continue;
              candidates.push({table,header,heads,indices});break;
            }
          }
          if(candidates.length!==1)continue;
          const {table,header,heads,indices}=candidates[0],rows=[];
          let empty=false,ambiguous=false;
          for(const r of table.rows){
            if(r===header||r.querySelector('th'))continue;
            if(r.cells.length===1&&/^(暂无交易记录|无交易记录|暂无记录)$/.test(key(r.cells[0].textContent))){empty=true;continue;}
            if(r.cells.length!==heads.length){ambiguous=true;continue;}
            const v=i=>text(r.cells[indices[i]]);
            let created=v(0),name=v(1),counterparty=v(2),amount=v(3),status=v(4);
            if(!created&&!name&&!amount&&!status)continue;
            if(created.length>40||name.length>60||amount.length>30||status.length>40){ambiguous=true;continue;}
            // Only created/name/merchant/amount/status leave this verified table. The existing
            // action column and any payment/order/identity data are intentionally never read.
            rows.push({created,name,counterparty:counterparty.slice(0,100),amount,status});
            if(rows.length>=6)break;
          }
          if(rows.length)return {state:'recent',rows,ambiguous,session:true};
          if(empty&&!ambiguous)return {state:'recent',rows:[],empty:true,session:true};
        }
        return {state:'pending',session,homepage};
      }catch(e){return {state:'pending',session:false}}})()
      """;

    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        ResultReceiver r=i.getParcelableExtra("receiver");
        if(r==null){stopSelf();return START_NOT_STICKY;}
        if(web!=null&&!done){r.send(0,new Bundle());return START_NOT_STICKY;}
        receiver=r;done=false;portal=false;clickedLogin=false;clickedCard=false;homeRequested=false;generation=0;
        try{
            WebProfiles.prepare(true);
            web=new WebView(this);web.setAlpha(0f);
            web.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));
            web.layout(0,0,1080,1920);
            WebSettings s=web.getSettings();
            s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setUseWideViewPort(true);
            s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setSupportMultipleWindows(false);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){
                    if(!request.isForMainFrame())return false;
                    Uri u=request.getUrl();String host=u.getHost();
                    if(official(u))return false;
                    if("http".equals(u.getScheme())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==80)
                            &&"GET".equals(request.getMethod())&&("ecard.usst.edu.cn".equals(host)||"myportal.usst.edu.cn".equals(host)||"ehall.usst.edu.cn".equals(host))){
                        v.loadUrl(u.buildUpon().scheme("https").encodedAuthority(host).build().toString());return true;
                    }
                    handler.post(()->fallback());return true;
                }
                @Override public void onPageFinished(WebView v,String url){poll(++generation,0);}
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())handler.post(()->fallback());}
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame())handler.post(()->fallback());}
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail d){if(v==web){web=null;WebRendererRecovery.dispose(v);finish(null);}else WebRendererRecovery.dispose(v);return true;}
            });
            web.loadUrl(CARD);
            handler.postDelayed(()->finish(null),LIMIT);
        }catch(Exception ignored){finish(null);}
        return START_NOT_STICKY;
    }
    private static boolean official(Uri uri){
        if(uri==null||!"https".equals(uri.getScheme())||uri.getUserInfo()!=null||(uri.getPort()!=-1&&uri.getPort()!=443))return false;
        String host=uri.getHost();
        return "ecard.usst.edu.cn".equals(host)||"myportal.usst.edu.cn".equals(host)||"ehall.usst.edu.cn".equals(host)||"ids6.usst.edu.cn".equals(host);
    }
    private boolean live(int n){return !done&&web!=null&&n==generation;}
    private void fallback(){
        if(done||web==null)return;
        if(!portal){portal=true;homeRequested=false;generation++;web.loadUrl(PORTAL);}
        else finish(null);
    }
    private void poll(int n,int count){handler.postDelayed(()->{
        if(!live(n))return;
        String url=web.getUrl();if(url==null){if(count<8)poll(n,count+1);else fallback();return;}
        Uri u=Uri.parse(url);
        if(CampusSignIn.officialForm(url)){
            // Existing CAS may redirect automatically; no hidden/manual credential entry.
            if(count<5)poll(n,count+1);else fallback();return;
        }
        if(!official(u)){fallback();return;}
        if("ecard.usst.edu.cn".equals(u.getHost())){
            web.evaluateJavascript(SCRIPT,value->{
                if(!live(n))return;
                try{
                    JSONObject o=new JSONObject(value);
                    if("recent".equals(o.optString("state"))){
                        JSONArray array=o.getJSONArray("rows");
                        if(array.length()>0||o.optBoolean("empty")){
                            finish(capture(array,o.optBoolean("ambiguous")));return;
                        }
                    }
                    // The positive personal header marker proves the existing card session is
                    // active. Navigate only to the officially observed, read-only recent page.
                    if(o.optBoolean("session")&&!o.optBoolean("homepage")&&!homeRequested){
                        homeRequested=true;generation++;web.loadUrl(HOME);return;
                    }
                }catch(Exception ignored){}
                if(count<18)poll(n,count+1);else fallback();
            });return;
        }
        if("myportal.usst.edu.cn".equals(u.getHost())){
            String portalScript="""
                (()=>{const visible=e=>e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden';
                  const nodes=[...document.querySelectorAll('a,button,[role=button],span')].filter(visible);
                  const login=nodes.find(e=>/^(您好[，,]?\\s*请登录|登录|请登录)$/.test((e.innerText||'').trim()));
                  if(login&&!LOGIN){const a=login.closest('a,button,[role=button]')||login;if(a.tagName==='A')a.target='_self';a.click();return 'login';}
                  const card=nodes.find(e=>/^(校园卡|一卡通服务|校园一卡通|一卡通门户网站|一卡通余额|校园卡余额)$/.test((e.innerText||'').trim()));
                  if(card&&!CARDCLICK&&!login){const a=card.closest('a,button,[role=button]')||card;if(a.tagName==='A')a.target='_self';a.click();return 'card';}
                  return null;
                })()
                """.replace("LOGIN",clickedLogin?"true":"false").replace("CARDCLICK",clickedCard?"true":"false");
            web.evaluateJavascript(portalScript,value->{
                if(!live(n))return;
                if("\"login\"".equals(value))clickedLogin=true;
                if("\"card\"".equals(value))clickedCard=true;
                if(count<23)poll(n,count+1);else fallback();
            });return;
        }
        if(count<15)poll(n,count+1);else fallback();
    },POLL);}

    private static JSONObject capture(JSONArray raw,boolean ambiguous)throws JSONException{
        long time=System.currentTimeMillis();
        LocalDateTime now=Instant.ofEpochMilli(time).atZone(AcademicTerm.SHANGHAI).toLocalDateTime();
        CardSpending.Collector model=new CardSpending.Collector(now,false);
        List<CardSpending.Raw> input=new ArrayList<>();
        for(int i=0;i<raw.length()&&i<6;i++){
            JSONObject row=raw.optJSONObject(i);if(row==null){input.add(null);continue;}
            input.add(new CardSpending.Raw(row.optString("created"),row.optString("name"),
                    row.optString("counterparty"),row.optString("amount"),row.optString("status")));
        }
        model.page(1,input,true,false);
        CardSpending.Snapshot snapshot=model.result();
        JSONArray rows=new JSONArray();long day=0,month=0;
        for(CardSpending.Transaction tx:snapshot.transactions()){
            rows.put(new JSONObject().put("time",DATE.format(tx.created())).put("merchant",tx.merchant()).put("cents",tx.cents()).put("amount",CardSpending.amount(tx.cents())));
            if(!tx.created().isAfter(now)){
                if(tx.created().toLocalDate().equals(now.toLocalDate()))day+=tx.cents();
                if(YearMonth.from(tx.created()).equals(YearMonth.from(now)))month+=tx.cents();
            }
        }
        boolean reliable=snapshot.reliable()&&!ambiguous;
        JSONObject out=new JSONObject().put("source","recent").put("time",time).put("rowsRead",snapshot.rowsRead())
                .put("rows",rows).put("reliable",reliable).put("todayComplete",false).put("monthComplete",false).put("historyComplete",false)
                .put("reason",reliable?"仅最近六笔交易中的成功POS消费；未核实今日及本月完整消费总额":"最近交易格式或重复不确定；仅展示可核实记录");
        // These are explicitly sums of the subset read, NEVER complete totals. Omit if uncertain.
        if(reliable)out.put("observedToday",CardSpending.amount(day)).put("observedMonth",CardSpending.amount(month));
        if(snapshot.oldest()!=null)out.put("oldest",DATE.format(snapshot.oldest()));
        return out;
    }

    private void finish(JSONObject result){
        if(done)return;done=true;
        handler.removeCallbacksAndMessages(null);Bundle out=new Bundle();
        if(result!=null){
            out.putString("json",result.toString());out.putLong("time",result.optLong("time",0));
            out.putString("rows",result.optJSONArray("rows").toString());out.putString("source","recent");
            out.putBoolean("todayComplete",false);out.putBoolean("monthComplete",false);
            out.putBoolean("reliable",result.optBoolean("reliable"));out.putInt("rowsRead",result.optInt("rowsRead"));
            if(result.has("observedToday"))out.putString("observedToday",result.optString("observedToday"));
            if(result.has("observedMonth"))out.putString("observedMonth",result.optString("observedMonth"));
        }
        if(receiver!=null)receiver.send(result==null?0:1,out);receiver=null;
        if(web!=null){WebView w=web;web=null;try{w.stopLoading();w.destroy();}catch(RuntimeException ignored){}}
        stopSelf();
    }
    @Override public void onDestroy(){
        if(!done){done=true;handler.removeCallbacksAndMessages(null);if(web!=null){WebView w=web;web=null;try{w.stopLoading();w.destroy();}catch(RuntimeException ignored){}}}
        super.onDestroy();
    }
}
