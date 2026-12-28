package org.unione.app;

import android.app.*;
import android.content.Intent;
import android.os.*;
import android.net.Uri;
import android.webkit.*;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import org.json.*;
import java.util.*;

/**
 * Read-only discovery against the school's documented one-stop portal,
 * in the same campus WebView profile. No requests to guessed APIs,
 * no stored passwords, no payment or attendance submission.
 */
public final class CampusServicesActivity extends Activity {
    private static final String ENTRY="https://myportal.usst.edu.cn/"; private static final String DORM="https://ssgl.usst.edu.cn/default.aspx";
    private WebView web; private CampusSignIn officialSignIn; private boolean electric;
    private TextView status,found;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private int visit;
    private boolean foundPortal,authRequired,loginClicked,cardClicked,directDorm,networkOpened,dormTried;
    private final Set<String> matches=new LinkedHashSet<>(); private final Set<String> upgraded=new HashSet<>();
    private static boolean allowed(Uri uri){
        String h=uri.getHost();
        return "https".equals(uri.getScheme())&&uri.getUserInfo()==null&&h!=null&&
          (h.equals("usst.edu.cn")||h.endsWith(".usst.edu.cn"));
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(LinearLayout root,String s,int size,int color){
        TextView t=new TextView(this);t.setText(s);Chrome.type(t,size);t.setTextColor(getColor(color));t.setPadding(0,dp(8),0,dp(8));root.addView(t,-1,-2);return t;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);CampusSignIn.prepareProfile();electric="electric".equals(getIntent().getStringExtra("service"));
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(getColor(R.color.paper));
        LinearLayout front=new LinearLayout(this);front.setOrientation(1);front.setPadding(dp(20),dp(16),dp(20),dp(16));root.addView(front,-1,-2);
        Button back=ButtonChrome.create(this,"‹ 返回",ButtonChrome.Role.BACK);back.setOnClickListener(v->finish());
        text(front,electric?"宿舍电费":"校园卡",28,R.color.ink);
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(16),dp(14),dp(16),dp(14));GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(24));bg.setColor(getColor(R.color.surface));box.setBackground(bg);front.addView(box,-1,-2);
        status=text(box,"正在核对校园统一认证…",17,R.color.ink);
        found=text(box,"只读检查校园卡与宿舍服务，不提交充值或读取动态消费码。",14,R.color.muted);
        Button retry=ButtonChrome.create(this,"重新检查",ButtonChrome.Role.PRIMARY);retry.setOnClickListener(v->open());
        web=new WebView(this);web.setAlpha(0f);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        officialSignIn=new CampusSignIn(this,root,()->officialSignIn.submit(web,status));
        WebSettings settings=web.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);settings.setSupportMultipleWindows(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){
                if(!req.isForMainFrame())return false;
                Uri u=req.getUrl();
                                if(allowed(u))return false;
                if("http".equals(u.getScheme())&&u.getHost()!=null&&("myportal.usst.edu.cn".equals(u.getHost())||(cardClicked&&u.getHost().endsWith(".usst.edu.cn")))&&u.getUserInfo()==null&&"GET".equals(req.getMethod())){
                    String safe=u.buildUpon().scheme("https").build().toString();
                    if(upgraded.add(safe)){v.loadUrl(safe);return true;}
                    status.setText("校园门户未支持安全 HTTPS 回跳");found.setText("已尝试学校同域 HTTPS 入口，未继续发送或降级到 HTTP。");return true;
                }
                if("http".equals(u.getScheme())&&"ehall.usst.edu.cn".equals(u.getHost())&&u.getUserInfo()==null&&"GET".equals(req.getMethod())&&u.getPath()!=null&&u.getPath().startsWith("/amp-auth-adapter/")){
                    v.loadUrl(u.buildUpon().scheme("https").build().toString());return true;
                }
                status.setText("入口跳转需要独立授权");found.setText("跳转目标："+u.getScheme()+" / "+u.getHost()+"；尚未打开对应服务。");return true;
            }
            public void onPageFinished(WebView v,String url){
                int n=++visit;inspect(n,0);
            }
            public void onReceivedError(WebView v,WebResourceRequest q,WebResourceError e){
                if(q.isForMainFrame()){if(directDorm){directDorm=false;cardClicked=false;web.loadUrl(directDorm?DORM:ENTRY);}else status.setText("校园服务暂不可访问");}
            }
            public void onReceivedHttpError(WebView v,WebResourceRequest q,WebResourceResponse e){
                if(q.isForMainFrame()){if(directDorm){directDorm=false;cardClicked=false;web.loadUrl(directDorm?DORM:ENTRY);}else status.setText("校园服务返回 HTTP "+e.getStatusCode());}
            }
        });
        root.addView(SyncActions.footer(this,back,retry,null),new LinearLayout.LayoutParams(-1,-2));
        Chrome.install(this,root);open();
    }
    private void open(){matches.clear();upgraded.clear();foundPortal=false;authRequired=false;loginClicked=false;networkOpened=false;directDorm=false;dormTried=false;cardClicked=false;status.setText("正在查询校园服务…");found.setText("使用现有校园认证会话。");web.loadUrl(directDorm?DORM:ENTRY);}
    private void inspect(int n,int attempt){
        handler.postDelayed(()->{
            if(isDestroyed()||isFinishing()||n!=visit)return;
            String u=web.getUrl();if(u==null)return;Uri uri=Uri.parse(u);
            if(!allowed(uri))return;
            if("ids6.usst.edu.cn".equals(uri.getHost())){
                if(attempt<8){inspect(n,attempt+1);return;}
                authRequired=true;status.setText("需要确认校园服务授权");found.setText("此服务没有自动接受教务会话，请完成学校正式认证。");
                if(CampusSignIn.officialForm(web.getUrl())){web.setAlpha(1f);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);officialSignIn.arrive(web,status);}
                return;
            }
            if(!electric&&"ecard.usst.edu.cn".equals(uri.getHost())){
                web.evaluateJavascript("""
                    (() => {
                      const docs=[document];
                      for(let i=0;i<docs.length&&i<12;i++)for(const f of docs[i].querySelectorAll('frame,iframe'))try{if(f.contentDocument&&!docs.includes(f.contentDocument))docs.push(f.contentDocument)}catch(e){}
                      for(const doc of docs){
                        if(doc.location.origin!=="https://ecard.usst.edu.cn"||doc.location.pathname!=="/epay/index/persontop.jsp")continue;
                        const match=[...doc.querySelectorAll("span.xt-span")].map(e=>(e.innerText||"").trim().match(/账号\\s*[：:]\\s*\\d+\\s+余额\\s*[：:]\\s*([0-9]{1,7}(?:[.][0-9]{1,2})?)\\s*元/)).filter(Boolean);
                        if(match.length===1)return {amount:match[0][1]};
                      }
                      return null;
                    })()
                    """,value->{
                    if(n!=visit||isDestroyed()||isFinishing())return;
                    try{if(value!=null&&!value.equals("null")){String amount=new JSONObject(value).optString("amount");
                        if(amount.matches("[0-9]{1,7}(?:[.][0-9]{1,2})?")){
                            status.setText("已读取校园卡真实余额");found.setText(amount+" 元 · 学校一卡通账户");
                            setResult(RESULT_OK,new Intent().putExtra("service","card").putExtra("amount",amount).putExtra("time",System.currentTimeMillis()));
                            foundPortal=true;return;
                        }
                    }}catch(Exception ignored){}
                    if(attempt<25)inspect(n,attempt+1);else{status.setText("已进入一卡通，暂未读取账户余额");found.setText("学校账号可能需要进一步授权。");}
                });return;
            }
            if(!"myportal.usst.edu.cn".equals(uri.getHost())&&!cardClicked&&!directDorm){
                if(attempt<15)inspect(n,attempt+1);else {status.setText("校园服务尚未完成授权");found.setText("当前官方入口："+uri.getHost());}return;
            }
            if(officialSignIn.visible())officialSignIn.hide(web);
            web.setAlpha(0f);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            web.evaluateJavascript("""
                (() => {
                    const visible=e=>e.getClientRects().length && getComputedStyle(e).visibility!=='hidden';
                    const links=[...document.querySelectorAll('a,button,[role=button],span,li')].filter(visible)
                       .map(e=>(e.innerText||'').trim()).filter(s=>s.length<=24&&/校园卡|一卡通|宿舍系统|宿舍管理|后勤服务|生活服务|水电|电费|消费码|校园支付|服务大厅|登录|校园服务|网络服务/.test(s));
                    const body=(document.body?.innerText||'');
                                        const balance=body.match(/(?:校园卡余额|一卡通余额|账户余额|卡内余额)\\s*[：:]?\\s*(?:[¥￥]\\s*)?([0-9]{1,7}\\.[0-9]{1,2})\\s*(?:元|[¥￥])?/);
                    const power=body.match(/(?:剩余电量|电量余额|剩余用电)\\s*[：:]?\\s*([0-9]{1,7}(?:\\.[0-9]{1,3})?)\\s*(?:度|kWh|千瓦时)/i);
                    const cardScreen=/(校园卡|一卡通)/.test(body)&&/(持卡人|学生姓名|学工号|账户信息|卡号|交易明细|消费明细)/.test(body)&&!/操作指南|示例|办理流程/.test(body.slice(0,300));
                    const powerScreen=/(宿舍|房间)/.test(body)&&/(电量|电费)/.test(body)&&!/操作指南|示例|办理流程/.test(body.slice(0,300));
                    return {labels:[...new Set(links)].slice(0,35), ready:body.trim().length>20,
                        signIn:document.querySelector('input[type=password]')!==null,
                        portalLogin:/您好[，,]?\\s*请登录/.test(body)||links.some(t=>/^(您好[，,]?\\s*请登录|请登录)$/.test(t)), balance:cardScreen?(balance?.[1]||''):'', power:powerScreen?(power?.[1]||''):''};
                })()
                """,value->{
                if(n!=visit||isDestroyed()||isFinishing())return;
                try{
                    JSONObject o=new JSONObject(value);
                    JSONArray a=o.getJSONArray("labels");
                    Set<String> currentLabels=new LinkedHashSet<>();
                    for(int i=0;i<a.length();i++){currentLabels.add(a.getString(i));matches.add(a.getString(i));}
                    if(o.optBoolean("signIn")){
                        status.setText("一网通办需要独立登录");found.setText("当前未接通校园一卡通的数据授权。");return;
                    }
                                        if(o.optBoolean("portalLogin")&&!loginClicked){
                        loginClicked=true;status.setText("使用校园统一认证进入门户…");
                        if(officialSignIn.visible())officialSignIn.hide(web);
            web.setAlpha(0f);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            web.evaluateJavascript("""
                            (()=>{const v=e=>e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden';
                              const p=[...document.querySelectorAll('a,button,[role=button],span')].filter(v)
                                .find(e=>/^(您好[，,]?\\s*请登录|登录|请登录)$/.test((e.innerText||'').trim()));
                              if(!p)return false;const t=p.closest('a,button,[role=button]')||p;
                              if(t.tagName==='A')t.target='_self';t.click();return true;})()
                            """,res->{ if(n==visit)inspect(n,attempt+1); });
                        return;
                    }
                    String safeNames=electric?"^(宿舍系统|宿舍管理|水电支付|电费查询|宿舍电费|水电费查询)$":"^(校园卡|一卡通服务|校园一卡通|一卡通门户网站|一卡通余额|校园卡余额)$";
                    if(electric&&!o.optBoolean("portalLogin")&&!cardClicked&&!networkOpened&&!directDorm&&currentLabels.stream().anyMatch(t->t.equals("生活服务")||t.equals("后勤服务"))&&!currentLabels.stream().anyMatch(t->t.matches(safeNames))){
                        networkOpened=true;web.evaluateJavascript("(()=>{const e=[...document.querySelectorAll('a,button,[role=button],span')].find(x=>x.getClientRects().length&&/^(生活服务|后勤服务)$/.test((x.innerText||'').trim()));if(!e)return false;e.click();return true})()",res->{if(n==visit)inspect(n,attempt+1);});return;
                    }
                    if(electric&&!cardClicked&&!dormTried&&attempt>=14&&!o.optBoolean("portalLogin")&&!currentLabels.stream().anyMatch(t->t.matches(safeNames))){
                        dormTried=true;directDorm=true;web.loadUrl(DORM);return;
                    }
                    if(!electric&&!o.optBoolean("portalLogin")&&!cardClicked&&!networkOpened&&currentLabels.stream().anyMatch(t->t.equals("网络服务"))&&!currentLabels.stream().anyMatch(t->t.matches(safeNames))){
                        networkOpened=true;web.evaluateJavascript("(()=>{const e=[...document.querySelectorAll('a,button,[role=button],span')].find(x=>x.getClientRects().length&&(x.innerText||'').trim()==='网络服务');if(!e)return false;e.click();return true})()",res->{if(n==visit)inspect(n,attempt+1);});return;
                    }
                    if(!o.optBoolean("portalLogin")&&!cardClicked&&currentLabels.stream().anyMatch(t->t.matches(safeNames))){
                        cardClicked=true;status.setText(electric?"正在查宿舍电费服务…":"正在查校园卡只读服务…");
                        if(officialSignIn.visible())officialSignIn.hide(web);
            web.setAlpha(0f);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            web.evaluateJavascript("""
                            (()=>{const v=e=>e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden';
                              const p=[...document.querySelectorAll('a,button,[role=button],span')].filter(v)
                               .find(e=>new RegExp(NAMES).test((e.innerText||'').trim()));
                              if(!p)return false;const t=p.closest('a,button,[role=button]')||p;
                              if(t.tagName==='A')t.target='_self';t.click();return true;})()
                            """.replace("NAMES",JSONObject.quote(safeNames)),res->{if(n==visit)inspect(n,attempt+1);});
                        return;
                    }
                    String amount=o.optString(electric?"power":"balance");
                    if((cardClicked||directDorm)&&!o.optBoolean("portalLogin")&&amount.matches("[0-9]{1,7}(?:[.][0-9]{1,3})?")){
                        status.setText(electric?"已读取宿舍剩余电量":"已读取校园卡余额");
                        found.setText(amount+(electric?" 度":" 元")+" · 服务页面显示的余额");
                        setResult(RESULT_OK,new Intent().putExtra("service",electric?"electric":"card").putExtra("amount",amount).putExtra("time",System.currentTimeMillis()));
                        foundPortal=true;return;
                    }
                    if(!matches.isEmpty()){
                        status.setText(o.optBoolean("portalLogin")?"校园服务尚未授权":"发现可见的校园服务入口");found.setText(String.join(" · ",matches)+"\n尚未读取真实余额；不会自动充值。");foundPortal=true;
                    }else if(attempt==15){status.setText(electric?"宿舍系统需要 WeLink 授权":"未发现校园一卡通服务入口");found.setText(electric?"已打开学校宿舍页面，尚未获真实电费数据授权。":"未读取真实余额，请检查学校认证。");}
                    if(attempt<15)inspect(n,attempt+1);
                }catch(Exception e){if(attempt<15)inspect(n,attempt+1);}
            });
        },650);
    }
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);if(web!=null){web.stopLoading();web.destroy();}super.onDestroy();}
}