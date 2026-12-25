package org.unione.app;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.UUID;
import java.util.concurrent.*;

/** Personal major ranking: own official statistical result, with the official personal certificate workflow as fallback. The statistical date, semester and weighted-score basis are shown explicitly. No ranking is inferred from grades. */
public final class RankActivity extends Activity {
    private static final String ENTRY="https://jwgl.usst.edu.cn/sso/jziotlogin";
    private static final String ORIGIN="https://jwgl.usst.edu.cn";
    private static final int MAX_BYTES=8*1024*1024,CHUNK=24*1024;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private LinearLayout root,tools;
    private FrameLayout content;
    private TextView result,status,position;
    private Button query,showPage,prev,next;
    private ZoomImage image;
    private WebView web,popup,fetchWeb;
    private volatile File proof;
    private File pending;
    private OutputStream stream;
    private String fetchKey;
    private int bytesWritten,pageCount,pageIndex,generation,stage,attempts;
    private boolean closed,running,menu,own,printIssued,fetching,shownOfficial,queried,parsed;
    private static final int NAV=0,OWNER=1,TEMPLATE=2;
    private Button certificate; private int directGeneration;

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size,int color){
        TextView v=new TextView(this);v.setText(s);Chrome.type(v,size);v.setTextColor(getColor(color));v.setPadding(dp(16),dp(10),dp(16),dp(8));return v;
    }
    private Button button(String name,Runnable action){
        Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setElevation(0);b.setStateListAnimator(null);
        b.setTextColor(getColor(R.color.accent));android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(getColor(R.color.tint));bg.setCornerRadius(dp(20));b.setBackground(bg);b.setOnClickListener(v->action.run());return b;
    }

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        // Keep the native query screen visible; protect the actual personal certificate when displayed.
        WebProfiles.prepare(true);
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(getColor(R.color.paper));
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(12),dp(8),dp(12),0);
        header.addView(button("‹ 返回",this::finish),-2,-2);header.addView(text("专业排名",22,R.color.ink),new LinearLayout.LayoutParams(0,-2,1));root.addView(header);
        result=text("— / —",32,R.color.ink);result.setTypeface(null,android.graphics.Typeface.BOLD);root.addView(result,-1,-2);
        status=text("以教务处本人专业排名证明为准，不根据个人成绩推测排名。",14,R.color.muted);root.addView(status,-1,-2);
        query=button("查询官方专业排名",this::startQuery);root.addView(query,-1,-2);
        certificate=button("查看本人官方排名证明",this::startCertificate);certificate.setVisibility(View.GONE);root.addView(certificate,-1,-2);
        showPage=button("查看官方证书页面",this::revealOfficial);showPage.setVisibility(View.GONE);root.addView(showPage,-1,-2);
        content=new FrameLayout(this);root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        image=new ZoomImage(this);image.setContentDescription("本人专业排名证明 PDF 预览");image.setVisibility(View.GONE);content.addView(image,new FrameLayout.LayoutParams(-1,-1));
        tools=new LinearLayout(this);tools.setGravity(Gravity.CENTER);
        prev=button("上一页",()->render(pageIndex-1));next=button("下一页",()->render(pageIndex+1));position=text("",12,R.color.muted);
        tools.addView(prev);tools.addView(position);tools.addView(next);tools.setVisibility(View.GONE);root.addView(tools,-1,-2);
        Chrome.install(this,root);
        if(getIntent().getBooleanExtra("query",false)&&saved==null)startQuery();
    }

    private void startQuery(){
        if(closed||running||fetching||printIssued)return;
        CookieManager jar=CookieManager.getInstance();final String baseline=jar.getCookie(RegistrarDirect.MENU);
        if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){startCertificate();return;}
        String ua=WebSettings.getDefaultUserAgent(this);query.setEnabled(false);certificate.setVisibility(View.GONE);running=true;
        result.setText("— / —");status.setText("正在读取教务官方排名统计…");final int token=++directGeneration;long start=android.os.SystemClock.elapsedRealtime();
        final boolean[] ended={false};
        Future<?> call=io.submit(()->{
            RegistrarDirect.Ranking ranking=null;try{ranking=RegistrarDirect.readRanking(jar::getCookie,baseline,ua);}catch(Exception ignored){}
            RegistrarDirect.Ranking verified=ranking;runOnUiThread(()->{
                if(closed||ended[0]||directGeneration!=token)return;ended[0]=true;running=false;
                if(!RegistrarDirect.sessionSame(jar::getCookie,baseline)){fail("登录状态已改变，请重新登录校园账号。");return;}
                if(verified==null){startCertificate();return;}
                android.util.Log.i("UniOnePerf","rank-native elapsed="+(android.os.SystemClock.elapsedRealtime()-start)+"ms");
                result.setText(verified.rank()+" / "+verified.total());
                status.setText("教务官方统计 · 加权成绩专业排名\n"+verified.term()+" · 统计时间 "+verified.statTime());
                setResult(RESULT_OK,new Intent().putExtra("rank",verified.rank()).putExtra("total",verified.total()).putExtra("time",System.currentTimeMillis())
                    .putExtra("rankBasis","加权成绩").putExtra("rankTerm",verified.term()).putExtra("rankStatTime",verified.statTime()));
                certificate.setVisibility(View.VISIBLE);query.setEnabled(true);
            });
        });
        handler.postDelayed(()->{if(closed||ended[0]||directGeneration!=token)return;ended[0]=true;call.cancel(true);running=false;startCertificate();},6500);
    }

    private void startCertificate(){
        if(closed||running||fetching||printIssued)return;
        closeWeb();query.setEnabled(false);certificate.setVisibility(View.GONE);showPage.setVisibility(View.GONE);result.setText("— / —");
        status.setText("正在使用现有校园认证进入教务…");running=true;stage=NAV;attempts=0;menu=false;own=false;queried=false;shownOfficial=false;
        try{
            web=new WebView(this);setup(web);web.setAlpha(0f);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            web.setOnTouchListener((v,e)->true);content.addView(web,new FrameLayout.LayoutParams(-1,-1));
            web.loadUrl(ENTRY);handler.postDelayed(this::step,700);
            handler.postDelayed(()->{if(running&&!fetching)fail("教务页面暂未完成专业排名证明流程。");},20000);
        }catch(RuntimeException ignored){fail("暂时无法打开学校教务。");}
    }

    private static String path(Uri u){String p=u.getPath();return p==null?"":p.replaceAll(";[^/]*","");}
    private static boolean official(Uri u){
        if(u==null||!"https".equals(u.getScheme())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))return false;
        String h=u.getHost();return "jwgl.usst.edu.cn".equals(h)||"ehall.usst.edu.cn".equals(h)||"ids6.usst.edu.cn".equals(h);
    }
    private static boolean registrar(Uri u){return official(u)&&"jwgl.usst.edu.cn".equals(u.getHost())&&path(u).startsWith("/jwglxt/");}
    private static boolean certificateRoute(Uri u){return registrar(u)&&path(u).startsWith("/jwglxt/xszsdy/");}
    static boolean pdfUrl(String url){
        if(url==null||url.length()>4096)return false;
        if(url.startsWith("blob:"+ORIGIN+"/"))return true;
        Uri u=Uri.parse(url);
        String p=path(u);
        return registrar(u)&&u.getFragment()==null&&p.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")&&!p.contains("/../")&&!p.contains("\\");
    }

    private void setup(WebView w){
        WebSettings s=w.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);s.setLoadWithOverviewMode(true);s.setBuiltInZoomControls(true);s.setDisplayZoomControls(false);
        s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);s.setSupportMultipleWindows(true);s.setJavaScriptCanOpenWindowsAutomatically(false);
        CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(w,false);
        w.setDownloadListener((url,ua,disposition,mime,length)->{
            if(printIssued&&own&&pdfUrl(url)&&length<=MAX_BYTES)handler.post(()->download(w,url));
        });
        w.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onCreateWindow(WebView v,boolean dialog,boolean gesture,Message message){
                if(closed||!printIssued||!own||popup!=null||!registrar(Uri.parse(v.getUrl()==null?"":v.getUrl())))return false;
                popup=new WebView(RankActivity.this);setup(popup);popup.setAlpha(0f);
                popup.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                popup.setOnTouchListener((view,e)->true);content.addView(popup,new FrameLayout.LayoutParams(-1,-1));
                WebView.WebViewTransport transport=(WebView.WebViewTransport)message.obj;
                transport.setWebView(popup);message.sendToTarget();return true;
            }
        });
        w.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){
                if(!req.isForMainFrame())return false;
                Uri u=req.getUrl();
                if(printIssued&&own&&pdfUrl(u.toString())){handler.post(()->download(v,u.toString()));return true;}
                if("about:blank".equals(u.toString()))return false;
                String p=path(u),h=u.getHost();
                if("http".equals(u.getScheme())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==80)
                        &&"GET".equals(req.getMethod())&&( "jwgl.usst.edu.cn".equals(h)||"ehall.usst.edu.cn".equals(h)&&p.startsWith("/amp-auth-adapter/"))){
                    v.loadUrl(u.buildUpon().scheme("https").encodedAuthority(h).build().toString());return true;
                }
                if(official(u))return false;
                handler.post(()->fail("学校证明跳转到未验证地址，已停止读取。"));return true;
            }
            @Override public void onPageFinished(WebView v,String u){
                if(closed)return;
                if(CampusSignIn.officialForm(u)){fail("学校认证已失效，请先在账号管理重新登录校园账号。");return;}
                Uri uri=Uri.parse(u);
                if(registrar(uri)&&path(uri).contains("/xtgl/index_initMenu"))menu=true;
                if(v==web)generation++;
                if(printIssued&&own&&!fetching&&registrar(uri))lookForPdf(v);
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                if(r.isForMainFrame()&&!fetching)handler.post(()->fail("学校证明页面暂时不可达。"));
            }
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){
                if(r.isForMainFrame()&&!fetching)handler.post(()->fail("学校暂未返回有效专业排名证明。"));
            }
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail d){
                handler.post(()->fail("学校证明页面显示中断。"));return true;
            }
        });
    }

    /** One action per call, on positively identified official pages. No IDs or personal text returned. */
    static final String STEPS="""
      (()=>{try{
        const mode=MODE; if(location.origin!=='https://jwgl.usst.edu.cn')return 'waiting';
        const docs=[document];for(let i=0;i<docs.length&&i<12;i++)for(const f of docs[i].querySelectorAll('iframe,frame'))try{
          if(f.getClientRects().length&&f.contentDocument&&!docs.includes(f.contentDocument)&&f.contentDocument.location.origin===location.origin)docs.push(f.contentDocument);
        }catch(e){}
        const norm=s=>(s||'').replace(/\\s+/g,'').trim();
        const visible=e=>!!e&&e.getClientRects().length&&!e.hidden&&!e.disabled&&
          e.ownerDocument.defaultView.getComputedStyle(e).visibility!=='hidden'&&!e.closest('[aria-disabled=true],.disabled,.ui-state-disabled');
        const label=e=>norm(e.innerText||e.textContent||e.value||e.getAttribute('title'));
        const controls=(parent,caption)=>[...parent.querySelectorAll('a,button,input[type=button],input[type=submit],[role=button]')].filter(e=>visible(e)&&label(e)===caption);
        const path=d=>d.location.pathname.replace(/;[^/]*/g,'');
        const certificate=d=>path(d).startsWith('/jwglxt/xszsdy/');
        if(mode==='nav'){
          if(docs.some(certificate))return 'certificate';
          if(!path(document).includes('/xtgl/index_initMenu'))return 'waiting';
          const links=[...document.querySelectorAll('a,button,[role=menuitem]')];
          const exact=links.filter(e=>norm(e.textContent)==='学生证书打印');
          if(exact.length===1){const a=exact[0];if(a.tagName==='A')a.target='_self';a.click();return 'navigated';}
          const top=[...document.querySelectorAll('a,button,span,div')].find(e=>visible(e)&&label(e)==='功能菜单');
          if(top&&!window.uniRankMenu){window.uniRankMenu=true;top.click();return 'expanded';}
          const group=links.find(e=>visible(e)&&label(e)==='信息查询');
          if(group&&!window.uniRankQueries){window.uniRankQueries=true;group.click();return 'expanded';}
          return 'waiting';
        }
        for(const d of docs){
          if(!certificate(d))continue;
          if(mode==='owner'){
            let tables=[];
            for(const t of d.querySelectorAll('table')){
              let header;
              for(const r of t.rows){
                const h=[...r.cells].map(c=>norm(c.textContent));
                if(h.includes('学号')&&h.includes('姓名')&&h.includes('专业')){header=r;break;}
              }
              if(!header)continue;
              const grid=t.closest('.ui-jqgrid');
              const body=grid?.querySelector('table.ui-jqgrid-btable')||t;
              const rows=[...body.rows].filter(r=>r!==header&&!r.classList.contains('jqgfirstrow')&&
                r.querySelector('input[type=checkbox]')&&visible(r.querySelector('input[type=checkbox]')));
              const pager=[...(grid||t.parentElement||d).querySelectorAll('.ui-paging-info,.pagination,.pager')].map(e=>norm(e.textContent));
              tables.push({rows,pager});
            }
            if(tables.length!==1||!tables[0].rows.length){
              const q=controls(d,'查询');
              if(!QUERIED&&q.length===1){q[0].click();return 'queried';}
              return 'waiting';
            }
            const {rows,pager}=tables[0];
            // The official student certificate page identifies a single own record as
            // “1-1 共1条”. Never select from multiple records or uncertain pagination.
            if(rows.length!==1||!pager.some(t=>/共1条(?:$|[^0-9])/.test(t)))return 'unverified-owner';
            const checkbox=rows[0].querySelector('input[type=checkbox]');
            if(!checkbox.checked){checkbox.click();return 'owner-selected';}
            const print=controls(d,'在校证明打印');
            if(print.length!==1)return 'waiting';
            print[0].click();return 'settings';
          }
          const roots=[...new Set([...d.querySelectorAll('.modal-title,h3,h4,h5,[role=heading]')]
            .filter(e=>visible(e)&&label(e)==='打印设置').map(e=>e.closest('.modal,[role=dialog],.modal-dialog')).filter(Boolean))];
          if(roots.length!==1)continue;
          const modal=roots[0];
          const selects=[...modal.querySelectorAll('select')].filter(s=>[...s.options].some(o=>norm(o.textContent)==='专业排名证明'));
          let target=null,selected=false;
          if(selects.length===1){
            target=[...selects[0].options].find(o=>norm(o.textContent)==='专业排名证明');
            selected=target.selected;
          }else if(selects.length>1)return 'waiting';
          if(!selected)selected=[...modal.querySelectorAll('.chosen-single,.select2-selection__rendered')].some(e=>visible(e)&&label(e)==='专业排名证明');
          if(mode==='template'&&!selected){
            if(target){target.selected=true;selects[0].dispatchEvent(new Event('change',{bubbles:true}));return 'template-selected';}
            const options=[...modal.querySelectorAll('li,[role=option]')].filter(e=>visible(e)&&label(e)==='专业排名证明');
            if(options.length===1){options[0].click();return 'template-selected';}
            return 'waiting';
          }
          const buttons=controls(modal,'打印');
          if(!selected||buttons.length!==1)return 'waiting';
          if(mode==='template')return 'print-ready';
          if(mode==='print'){buttons[0].click();return 'printed';}
        }
        return 'waiting';
      }catch(e){return 'waiting'}})()
      """;
    static String script(String mode,boolean queried){
        return STEPS.replace("MODE",JSONObject.quote(mode)).replace("QUERIED",queried?"true":"false");
    }

    private void step(){
        if(closed||!running||fetching||web==null)return;
        if(printIssued){lookForPdf(web);if(popup!=null)lookForPdf(popup);handler.postDelayed(this::step,850);return;}
        String url=web.getUrl();if(url==null||web.getProgress()<100){handler.postDelayed(this::step,700);return;}
        Uri uri=Uri.parse(url);
        if(CampusSignIn.officialForm(url)){fail("学校认证已失效，请先在账号管理重新登录校园账号。");return;}
        if(!registrar(uri)||!menu&&!certificateRoute(uri)){handler.postDelayed(this::step,700);return;}
        if(++attempts>55){fail("当前官方页面未能确认专业排名证明流程。");return;}
        String mode=stage==NAV?"nav":stage==OWNER?"owner":"template";
        int token=generation;
        web.evaluateJavascript(script(mode,queried),raw->{
            if(closed||!running||fetching)return;
            // For actions causing navigation, accept the resulting state token even if the
            // browser has already switched to the official same-origin page.
            String value=raw==null?"":raw.replace("\"","");
            if("certificate".equals(value)){stage=OWNER;status.setText("正在确认本人专业排名证明…");}
            if("queried".equals(value))queried=true;
            if("owner-selected".equals(value))own=true;
            if("unverified-owner".equals(value)){fail("无法确认当前只显示本人记录，未生成任何证明。");return;}
            if("settings".equals(value)){own=true;stage=TEMPLATE;status.setText("正在选择学校专业排名证明…");}
            if("print-ready".equals(value)&&own&&!printIssued){
                printIssued=true;query.setEnabled(false);status.setText("正在生成本人专业排名证明…");
                web.getSettings().setJavaScriptCanOpenWindowsAutomatically(true);
                web.evaluateJavascript(script("print",true),clicked->{if(!closed&&!fetching)handler.postDelayed(this::step,700);});
                return;
            }
            handler.postDelayed(this::step,700);
        });
    }

    private void revealOfficial(){
        if(web==null)return;getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);shownOfficial=true;showPage.setVisibility(View.GONE);
        web.setAlpha(1f);web.setOnTouchListener(null);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        // The user can inspect why the school workflow did not advance. No additional
        // automatic printing is attempted. Reopen from the native entry to query again.
        status.setText("当前为学校官方证明页面；自动流程已停止，不会替你重复打印。");
    }

    // The official print action may navigate to a PDF, open a child preview window, or
    // expose an embed/object. Only actual same-origin PDF links are accepted.
    private void lookForPdf(WebView source){
        if(closed||!own||!printIssued||fetching||source==null)return;
        String current=source.getUrl();if(current==null)return;
        if(pdfUrl(current)){download(source,current);return;}
        if(!registrar(Uri.parse(current)))return;
        source.evaluateJavascript("""
          (()=>{try{
            if(location.origin!=='https://jwgl.usst.edu.cn')return null;
            const docs=[document];for(const f of document.querySelectorAll('iframe,frame'))try{if(f.contentDocument&&f.contentDocument.location.origin===location.origin)docs.push(f.contentDocument)}catch(e){}
            const urls=new Set();
            for(const d of docs)for(const e of d.querySelectorAll('iframe,embed,object,a')){
              const raw=e.getAttribute('src')||e.getAttribute('data')||e.getAttribute('href');if(!raw)continue;
              const u=new URL(raw,d.location.href);
              if(u.origin!==location.origin||u.username||u.password||u.hash)continue;
              if(u.protocol==='https:'&&u.pathname.startsWith('/jwglxt/')&&/[.]pdf$/i.test(u.pathname)||u.protocol==='blob:')urls.add(u.href);
            }
            return urls.size===1?[...urls][0]:null;
          }catch(e){return null}})()
          """,raw->{
            if(closed||fetching||raw==null||"null".equals(raw))return;
            try{String actual=new JSONArray("["+raw+"]").getString(0);if(pdfUrl(actual))download(source,actual);}catch(Exception ignored){}
        });
    }

    private void download(WebView origin,String url){
        if(closed||fetching||!printIssued||!own||!pdfUrl(url))return;
        // Fetch inside the existing authenticated WebView, never export Cookie/token headers.
        // For a popup about:blank or download navigation, the parent is still on the official menu.
        WebView selected=origin;
        if(selected==null||selected.getUrl()==null||!registrar(Uri.parse(selected.getUrl())))selected=web;
        if(selected==null||selected.getUrl()==null||!registrar(Uri.parse(selected.getUrl()))){fail("无法在现有教务会话内读取证明。");return;}
        fetching=true;running=false;fetchWeb=selected;fetchKey="__uniRank_"+UUID.randomUUID().toString().replace("-","");bytesWritten=0;
        status.setText("正在本地读取学校专业排名证明…");
        String init="""
          (()=>{try{
            if(location.origin!=='https://jwgl.usst.edu.cn')return false;
            const target=new URL(__PDF_URL__,location.href),key=__PDF_KEY__,limit=8388608;
            if(target.origin!==location.origin||target.username||target.password||target.hash)return false;
            if(!(target.protocol==='https:'&&target.pathname.startsWith('/jwglxt/')&&/[.]pdf$/i.test(target.pathname)||target.protocol==='blob:'))return false;
            window[key]={state:'busy'};
            (async()=>{
              try{
                const r=await fetch(target.href,{method:'GET',credentials:'same-origin',cache:'no-store',redirect:'error',headers:{Accept:'application/pdf,application/octet-stream;q=0.9'}});
                if(!r.ok||!r.body||+(r.headers.get('content-length')||0)>limit)throw 0;
                const reader=r.body.getReader(),parts=[];let length=0;
                while(true){const b=await reader.read();if(b.done)break;length+=b.value.length;if(length>limit){reader.cancel();throw 0;}parts.push(b.value);}
                const all=new Uint8Array(length);let offset=0;for(const p of parts){all.set(p,offset);offset+=p.length;}
                if(all.length<5||String.fromCharCode(...all.subarray(0,5))!=='%PDF-')throw 0;
                window[key]={state:'ready',bytes:all,length};
              }catch(e){window[key]={state:'failed'};}
            })();return true;
          }catch(e){return false}})()
          """.replace("__PDF_URL__",JSONObject.quote(url)).replace("__PDF_KEY__",JSONObject.quote(fetchKey));
        selected.evaluateJavascript(init,accepted->{
            if(closed)return;if(!"true".equals(accepted)){fetchFailed("学校证明暂无法在现有授权中读取。");return;}awaitBytes(0);
        });
        handler.postDelayed(()->{if(fetching)fetchFailed("学校证明读取超时，未保存无效结果。");},30000);
    }

    private void awaitBytes(int n){
        if(closed||!fetching||fetchWeb==null)return;
        String expr="(()=>{const p=window["+JSONObject.quote(fetchKey)+"];return p?{state:p.state,length:p.length||0}:null;})()";
        fetchWeb.evaluateJavascript(expr,raw->{
            if(closed||!fetching)return;
            try{
                JSONObject x=new JSONObject(raw);String state=x.optString("state");
                if("failed".equals(state)){fetchFailed("学校未返回有效 PDF 证明。");return;}
                if("ready".equals(state)){
                    int len=x.optInt("length");if(len<5||len>MAX_BYTES){fetchFailed("学校证明格式或大小不受支持。");return;}
                    pending=File.createTempFile("official-major-rank-",".pdf",getCacheDir());stream=new BufferedOutputStream(new FileOutputStream(pending));
                    readChunk(len);return;
                }
            }catch(Exception ignored){}
            if(n<40)handler.postDelayed(()->awaitBytes(n+1),450);else fetchFailed("学校证明读取超时。");
        });
    }
    private void readChunk(int length){
        if(closed||!fetching||fetchWeb==null)return;
        if(bytesWritten==length){
            try{stream.close();stream=null;proof=pending;pending=null;fetching=false;
                fetchWeb.evaluateJavascript("delete window["+JSONObject.quote(fetchKey)+"]",null);showProof();
            }catch(Exception e){fetchFailed("学校证明无法在本地预览。");}
            return;
        }
        int from=bytesWritten,to=Math.min(length,from+CHUNK);
        String js="(()=>{try{const p=window["+JSONObject.quote(fetchKey)+"];return btoa(String.fromCharCode(...p.bytes.subarray("+from+","+to+")));}catch(e){return null}})()";
        fetchWeb.evaluateJavascript(js,raw->{
            if(closed||!fetching)return;
            try{
                String encoded=new JSONArray("["+raw+"]").getString(0);byte[] data=android.util.Base64.decode(encoded,android.util.Base64.DEFAULT);
                if(data.length!=to-from)throw new IOException();
                stream.write(data);bytesWritten+=data.length;readChunk(length);
            }catch(Exception ignored){fetchFailed("学校证明传输中断。");}
        });
    }

    private void showProof(){
        File f=proof;if(f==null)return;
        io.execute(()->{
            try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd)){
                int pages=renderer.getPageCount();if(pages<1||pages>10)throw new IOException();
                RankParser.Rank rank=null;
                if(Build.VERSION.SDK_INT>=35)rank=NativePdfText.read(renderer);
                RankParser.Rank found=rank;
                runOnUiThread(()->{
                    if(closed)return;
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);parsed=found!=null;pageCount=pages;pageIndex=0;closeWeb();image.setVisibility(View.VISIBLE);tools.setVisibility(View.VISIBLE);
                    if(found!=null){
                        result.setText(found.rank()+" / "+found.total());
                        status.setText("教务处专业排名证明 · 官方本人专业排名");
                        setResult(RESULT_OK,new Intent().putExtra("rank",found.rank()).putExtra("total",found.total()).putExtra("time",System.currentTimeMillis()).putExtra("rankBasis","本人官方证明"));
                    }else{
                        status.setText("已读取本人官方专业排名证明，当前设备或 PDF 格式暂无法可靠提取数字，请查看下方原件。");
                        setResult(RESULT_FIRST_USER,new Intent().putExtra("proof",true));
                    }
                    query.setVisibility(View.GONE);showPage.setVisibility(View.GONE);render(0);
                });
            }catch(Exception ignored){runOnUiThread(()->fail("学校证明无法在本地打开。"));}
        });
    }

    @TargetApi(35)
    private static final class NativePdfText{
        static RankParser.Rank read(PdfRenderer renderer){
            StringBuilder text=new StringBuilder();
            try{
                for(int i=0;i<renderer.getPageCount();i++)try(PdfRenderer.Page page=renderer.openPage(i)){
                    for(android.graphics.pdf.content.PdfPageTextContent item:page.getTextContents()){
                        text.append(item.getText()).append('\n');if(text.length()>250000)return null;
                    }
                }
                return RankParser.extract(text.toString());
            }catch(RuntimeException|LinkageError ignored){return null;}
        }
    }

    private void render(int target){
        File f=proof;if(closed||f==null||target<0||target>=pageCount)return;
        prev.setEnabled(false);next.setEnabled(false);
        io.execute(()->{
            try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd);PdfRenderer.Page pdf=renderer.openPage(target)){
                float zoom=Math.min(1800f/pdf.getWidth(),2200f/pdf.getHeight());
                Bitmap bitmap=Bitmap.createBitmap(Math.max(1,(int)(pdf.getWidth()*zoom)),Math.max(1,(int)(pdf.getHeight()*zoom)),Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.WHITE);pdf.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                runOnUiThread(()->{if(closed){bitmap.recycle();return;}pageIndex=target;image.set(bitmap);position.setText((target+1)+" / "+pageCount);prev.setEnabled(target>0);next.setEnabled(target+1<pageCount);});
            }catch(Exception ignored){runOnUiThread(()->{if(!closed)status.setText("学校证明页面暂无法预览。");});}
        });
    }

    private void fetchFailed(String message){
        fetching=false;
        if(fetchWeb!=null&&fetchKey!=null)try{fetchWeb.evaluateJavascript("delete window["+JSONObject.quote(fetchKey)+"]",null);}catch(RuntimeException ignored){}
        closePending();fail(message);
    }
    private void fail(String message){
        if(closed)return;running=false;handler.removeCallbacksAndMessages(null);status.setText(message);
        query.setEnabled(!printIssued);if(web!=null&&!shownOfficial&&registrar(Uri.parse(web.getUrl()==null?"":web.getUrl())))showPage.setVisibility(View.VISIBLE);
    }
    private void closePending(){
        if(stream!=null)try{stream.close();}catch(IOException ignored){}finally{stream=null;}
        if(pending!=null){pending.delete();pending=null;}
    }
    private void closeWeb(){
        for(WebView w:new WebView[]{popup,web})if(w!=null)try{w.stopLoading();content.removeView(w);w.destroy();}catch(RuntimeException ignored){}
        popup=null;web=null;fetchWeb=null;
    }
    @Override protected void onDestroy(){
        closed=true;directGeneration++;running=false;fetching=false;handler.removeCallbacksAndMessages(null);closePending();closeWeb();io.shutdownNow();
        File f=proof;proof=null;if(f!=null)f.delete();super.onDestroy();
    }
}
