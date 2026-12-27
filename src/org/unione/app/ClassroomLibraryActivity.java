package org.unione.app;

import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Native, verified read-only classroom query. No WeLink authorization or embedded website. */
public final class ClassroomLibraryActivity extends Activity {
    static final String ROOM="https://lapp.usst.edu.cn/_web/_customizes/usst/emptyRoom/mobile/pc/pub/index.html";
    private static final String PATH="/_web/_customizes/usst/emptyRoom/mobile/pc/pub/index.html";
    private static final String[] KEYS={"CampusName","buildName","floorNum","teachType","zyjc"};
    private static final String[] LABELS={"校区","教学楼","楼层","教室类型","节次"};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ArrayList<View> inputs=new ArrayList<>();
    private LinearLayout content,form,results;private TextView status;private Button query;
    private WebView web;private boolean stopped,busy,ready,canQuery;private int generation,connection;
    private JSONObject fields;private String date="",previousRows="",stableSignature="",pendingFilterKey="",pendingFilterValue="";
    private String displayedPage="";
    private int expectedPage=-1,repetitions;private final Set<String> upgraded=new HashSet<>();
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);Chrome.type(t,size);t.setTextColor(getColor(color));if(bold)t.setTypeface(null,1);t.setPadding(0,dp(4),0,dp(4));return t;}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(getColor(color));d.setCornerRadius(dp(radius));return d;}
    private LinearLayout card(LinearLayout parent){LinearLayout b=column();b.setBackground(shape(R.color.surface,24));b.setPadding(dp(16),dp(14),dp(16),dp(14));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);parent.addView(b,lp);return b;}
    private Button button(String label,boolean primary,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(getColor(primary?R.color.on_primary:R.color.accent));b.setBackground(shape(primary?R.color.accent:R.color.tint,22));b.setElevation(0);b.setStateListAnimator(null);b.setMinHeight(dp(44));b.setOnClickListener(v->action.run());return b;}
    private void line(LinearLayout box,String title,String body){box.addView(text(title,17,R.color.ink,true));box.addView(text(body,15,R.color.muted,false));}
    private void title(String s){content.addView(text(s,30,R.color.ink,true));}
    private void space(LinearLayout box,int height){box.addView(new View(this),1,dp(height));}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(getColor(R.color.paper));
        WebProfiles.prepare(true);
        web=new WebView(this);web.setAlpha(0f);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        root.addView(web,new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(getColor(R.color.paper));root.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        content=column();content.setPadding(dp(18),dp(16),dp(18),dp(28));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        content.addView(button("返回",false,this::finish),-1,-2);
        showClassroom();
        Chrome.install(this,root);
        connect();
    }
    private void showClassroom(){
        title("空教室查询");status=text("正在使用现有校园认证会话连接查询服务…",14,R.color.muted,false);content.addView(status);
        form=card(content);form.addView(text("正在读取校园筛选条件",16,R.color.ink,true));
        content.addView(text("楼栋仅来自学校空教室查询的当前校区选项。未列出不代表没有这栋楼，也不代表空闲。",14,R.color.muted,false));
        results=column();content.addView(results);
    }
    private static boolean school(Uri u){String h=u.getHost();return "https".equals(u.getScheme())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&("lapp.usst.edu.cn".equals(h)||"ehall.usst.edu.cn".equals(h)||"ids6.usst.edu.cn".equals(h));}
    static boolean roomPage(Uri u){return school(u)&&"lapp.usst.edu.cn".equals(u.getHost())&&PATH.equals(u.getPath());}
    private static boolean allowed(Uri u){return school(u)&&(!"lapp.usst.edu.cn".equals(u.getHost())||roomPage(u));}
    private void connect(){connect(0);}
    // Retry a failed initial read once. Never replay a query, login step or throttled request.
    static boolean retryEntry(int attempt,boolean entryGet,int code){
        return attempt==0&&entryGet&&(code==WebViewClient.ERROR_TIMEOUT||code==WebViewClient.ERROR_CONNECT||
            code==WebViewClient.ERROR_HOST_LOOKUP||code==502||code==504);
    }
    private void connect(int attempt){
        if(stopped||web==null)return;
        int session=++connection;
        ++generation;upgraded.clear();inputs.clear();form.removeAllViews();results.removeAllViews();
        ready=false;busy=true;canQuery=false;pendingFilterKey="";pendingFilterValue="";status.setText("正在核对校园授权…");
        WebSettings settings=web.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);settings.setSupportMultipleWindows(false);settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        WebViewClient client=new WebViewClient(){
            boolean entered;
            {handler.postDelayed(()->{
                if(active()&&!entered)unavailable("校园服务连接超时，请检查网络和校园认证后重试。");
            },18000);}
            private boolean active(){return !stopped&&session==connection;}
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){
                if(!active())return;
                if(url==null||!allowed(Uri.parse(url))){unavailable("未进入指定校园服务。");return;}
                // A full navigation invalidates callbacks from the previous document.
                final int page=++generation;
                ready=false;busy=true;pendingFilterKey="";pendingFilterValue="";
                form.removeAllViews();results.removeAllViews();inputs.clear();
                status.setText("正在连接校园查询服务…");
                if(entered)handler.postDelayed(()->{
                    if(active()&&page==generation&&!ready)unavailable("校园页面跳转超时，请重试。");
                },18000);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){
                if(!request.isForMainFrame())return false;if(!active())return true;Uri u=request.getUrl();
                if(allowed(u)&&"GET".equals(request.getMethod()))return false;
                if("http".equals(u.getScheme())&&"ehall.usst.edu.cn".equals(u.getHost())&&u.getUserInfo()==null&&u.getPath()!=null&&u.getPath().startsWith("/amp-auth-adapter/")&&"GET".equals(request.getMethod())){
                    String next=u.buildUpon().scheme("https").build().toString();if(upgraded.add(next)){v.loadUrl(next);return true;}
                }
                unavailable("校园服务要求其他授权或页面发生变化，未继续查询。");return true;
            }
            @Override public void onPageFinished(WebView v,String url){
                if(!active()||url==null||!url.equals(v.getUrl()))return;
                Uri u=Uri.parse(url);
                if(roomPage(u)){
                    if(!ready){
                        entered=true;status.setText("正在核验学校筛选条件…");
                        pollFilters(++generation,0,null,0);
                    }
                }else if(allowed(u)){
                    status.setText("正在等待校园认证跳转…");
                }else unavailable("未进入指定空教室服务。");
            }
            private void failure(WebResourceRequest r,int code){
                if(!active()||!r.isForMainFrame())return;
                if(retryEntry(attempt,!entered&&"GET".equals(r.getMethod())&&ROOM.equals(r.getUrl().toString()),code)){
                    int retry=++connection;++generation;
                    status.setText("校园连接暂时中断，正在重试一次…");
                    handler.postDelayed(()->{if(!stopped&&retry==connection)connect(attempt+1);},650);
                }else unavailable(failureMessage(code));
            }
            @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e){failure(r,e.getErrorCode());}
            @Override public void onReceivedHttpError(WebView w,WebResourceRequest r,WebResourceResponse e){failure(r,e.getStatusCode());}
            @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError e){
                h.cancel();
                if(active())unavailable("校园服务安全连接未通过验证，已停止读取。");
            }
        };
        web.setWebViewClient(client);
        web.loadUrl(ROOM);
    }
    static String failureMessage(int code){
        return switch(code){
            case 401,403->"校园授权未通过，请在账号管理重新同步校园认证。";
            case 429->"学校服务限制了查询频率，请稍后再试。";
            case WebViewClient.ERROR_FAILED_SSL_HANDSHAKE->"校园服务安全连接失败，已停止读取。";
            default->code>0?"学校查询暂不可用（HTTP "+code+"），请稍后重试。":"未能完成学校查询，请检查网络后重试。";
        };
    }
    // Also cover a WebView that never calls its JavaScript result callback.
    private void guard(int token,String message){
        handler.postDelayed(()->{if(!stopped&&token==generation&&busy)unavailable(message);},15000);
    }
    private void unavailable(String message){
        if(stopped)return;++connection;++generation;busy=false;ready=false;results.removeAllViews();status.setText(message);form.removeAllViews();
        form.addView(text("未获得可核验的教室数据",16,R.color.ink,true));form.addView(button("重试连接",false,this::connect));
        if(query!=null)query.setEnabled(false);
    }
    static String filterScript(){return """
      (()=>{const names=['CampusName','buildName','floorNum','teachType','zyjc'];
      const vis=e=>e&&e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden'&&!e.closest('.ng-hide');
      const text=e=>(e?.innerText||e?.textContent||'').trim();
      if(document.readyState!=='complete'||window.jQuery?.active>0)return {state:'wait'};
      try{
        const root=document.querySelector('[ng-app],[data-ng-app]')||document;
        if(window.angular?.element(root).injector()?.get('$http')?.pendingRequests?.length)return {state:'wait'};
      }catch(ignored){}
      const fields={};for(const name of names){
        const nodes=[...document.querySelectorAll('select[name="'+name+'"]')].filter(vis);
        if(nodes.length!==1)return {state:'wait'};
        const e=nodes[0];
        const awaitingCampus=name==='buildName'&&!fields.CampusName.selected&&e.matches(':disabled');
        const primary=name==='CampusName'||(name==='buildName'&&!awaitingCampus);
        if((primary&&e.matches(':disabled'))||e.getAttribute('aria-busy')==='true')return {state:'wait'};
        const options=[...e.options].filter(o=>!o.matches(':disabled')&&!o.hidden&&!o.closest('optgroup[hidden]')).map(o=>({value:o.value,label:text(o)}));
        if(options.length>200)return {state:'blocked'};
        if((primary&&!options.length)||options.some(o=>!o.label&&o.value))return {state:'wait'};
        if(!options.some(o=>o.value===e.value)){
          if(e.value)return {state:'wait'};
          const placeholder=e.options[e.selectedIndex];
          options.unshift({value:'',label:text(placeholder),placeholder:true});
        }
        if(new Set(options.map(o=>o.value)).size!==options.length)return {state:'wait'};
        fields[name]={selected:e.value,options,disabled:e.matches(':disabled')};
      }
      const link=window.__uniRoomCampus;
      if(link){
        const current=[...document.querySelectorAll('select[name="buildName"]')].find(vis);
        if(link.value!==fields.CampusName.selected||(!link.changed&&current===link.node))return {state:'wait'};
      }
      const dates=[...document.querySelectorAll('input#test1')].filter(vis);
      const actions=[...document.querySelectorAll('button,input[type=button],input[type=submit],a')].filter(e=>vis(e)&&
        ['查询','查询空教室','空教室查询'].includes((e.tagName==='INPUT'?e.value:text(e)).replace(/[\\s　]+/g,'')));
      if(dates.length!==1||actions.length!==1)return {state:'wait'};
      const canQuery=!fields.buildName.disabled&&!actions[0].matches(':disabled')&&!actions[0].closest('.disabled,[aria-disabled=true]');
      return {state:'ready',fields,canQuery,date:dates[0].value};})()
      """;}
    private boolean live(int token){return !stopped&&token==generation&&web!=null&&roomPage(Uri.parse(web.getUrl()==null?"":web.getUrl()));}
    private void pollFilters(int token,int attempt,String prev,int repeat){
        if(attempt==0)guard(token,"学校筛选条件读取超时，请重新连接。");
        handler.postDelayed(()->{
        if(!live(token))return;
        web.evaluateJavascript(filterScript(),value->{
            if(!live(token))return;
            try{
                JSONObject obj=new JSONObject(value);
                if("blocked".equals(obj.optString("state"))){unavailable("校园筛选结构超出可安全读取范围。");return;}
                JSONObject found=obj.optJSONObject("fields");String signature=found==null?"":found.toString()+"/"+obj.optString("date")+"/"+obj.optBoolean("canQuery");
                int n=!signature.isBlank()&&signature.equals(prev)?repeat+1:1;
                boolean changedConfirmed=pendingFilterKey.isBlank()||("date".equals(pendingFilterKey)?pendingFilterValue.equals(obj.optString("date")):found!=null&&found.optJSONObject(pendingFilterKey)!=null&&pendingFilterValue.equals(found.optJSONObject(pendingFilterKey).optString("selected")));
                boolean dependent="CampusName".equals(pendingFilterKey)||"buildName".equals(pendingFilterKey)||"floorNum".equals(pendingFilterKey);
                if("ready".equals(obj.optString("state"))&&found!=null&&n>=4&&changedConfirmed&&(!dependent||attempt>=5)){
                    fields=found;date=obj.optString("date");canQuery=obj.optBoolean("canQuery");pendingFilterKey="";pendingFilterValue="";ready=true;busy=false;renderFilters();status.setText("已连接校园查询 · 请选择条件");watchFilters();return;
                }
                if(attempt>=36){unavailable("未能核验官方查询筛选条件。");return;}
                pollFilters(token,attempt+1,signature,n);
            }catch(Exception e){if(attempt>=36)unavailable("未能读取校园查询条件。");else pollFilters(token,attempt+1,null,0);}
        });
    },350);}
    // Official selects may change again after the first stable screen.
    private void watchFilters(){
        handler.removeCallbacks(checkFilters);
        if(!stopped&&ready)handler.postDelayed(checkFilters,2000);
    }
    private final Runnable checkFilters=()->{
        int token=generation;
        if(!ready||stopped)return;
        if(busy||!hasWindowFocus()||!live(token)){watchFilters();return;}
        web.evaluateJavascript(filterScript(),value->{
            if(!live(token)||busy||!ready){watchFilters();return;}
            try{
                JSONObject snapshot=new JSONObject(value);
                if(!"ready".equals(snapshot.optString("state"))||
                   canQuery!=snapshot.optBoolean("canQuery")||!fields.toString().equals(snapshot.getJSONObject("fields").toString())||!date.equals(snapshot.optString("date"))){
                    refreshFilters();return;
                }
            }catch(JSONException ignored){refreshFilters();return;}
            watchFilters();
        });
    };
    private void refreshFilters(){
        if(!ready||busy||!live(generation))return;
        setBusy(true);results.removeAllViews();status.setText("正在复核学校筛选条件…");
        pollFilters(++generation,0,null,0);
    }
    private record Option(String value,String label){@Override public String toString(){return label;}}
    private void renderFilters(){
        form.removeAllViews();inputs.clear();
        for(int k=0;k<KEYS.length;k++){
            String key=KEYS[k];JSONObject fld=fields.optJSONObject(key);JSONArray arr=fld==null?null:fld.optJSONArray("options");
            form.addView(text(LABELS[k],14,R.color.muted,true));ArrayList<Option> options=new ArrayList<>();int selected=0;
            if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject o=arr.optJSONObject(i);if(o==null)continue;Option option=new Option(o.optString("value"),o.optString("label"));if(option.value.equals(fld.optString("selected")))selected=options.size();options.add(option);}
            Map<String,Integer> counts=new HashMap<>(),order=new HashMap<>();
            for(Option o:options)counts.merge(o.label,1,Integer::sum);
            for(int i=0;i<options.size();i++){
                Option o=options.get(i);
                if(counts.get(o.label)>1)options.set(i,new Option(o.value,o.label+"（选项 "+order.merge(o.label,1,Integer::sum)+"）"));
            }
            Spinner spinner=new Spinner(this);spinner.setBackground(shape(R.color.paper,14));ArrayAdapter<Option> adapter=new ArrayAdapter<Option>(this,android.R.layout.simple_spinner_item,options){
                @Override public boolean areAllItemsEnabled(){return false;}
                @Override public boolean isEnabled(int position){return arr!=null&&arr.optJSONObject(position)!=null&&!arr.optJSONObject(position).optBoolean("placeholder");}
            };
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(adapter);if(!options.isEmpty())spinner.setSelection(selected,false);
            boolean selectable=!options.isEmpty()&&!fld.optBoolean("disabled")&&(options.size()>1||adapter.isEnabled(0));
            spinner.setEnabled(selectable);form.addView(spinner,-1,dp(48));if(selectable)inputs.add(spinner);space(form,5);
            spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(AdapterView<?> p){}
                public void onItemSelected(AdapterView<?> p,View v,int pos,long id){
                    if(busy||!ready||!spinner.isAttachedToWindow()||pos<0||pos>=options.size())return;Option choice=options.get(pos);
                    JSONObject current=fields.optJSONObject(key);if(current!=null&&!choice.value.equals(current.optString("selected")))change(key,choice.value);
                }
            });
        }
        Button refresh=button("重新读取学校筛选项",false,this::refreshFilters);form.addView(refresh,-1,-2);inputs.add(refresh);
        form.addView(text("查询日期",14,R.color.muted,true));Button choose=button(date.isBlank()?"选择日期":date,false,this::pickDate);form.addView(choose,-1,-2);inputs.add(choose);space(form,8);
        query=button("查询空教室",true,()->submit("query"));form.addView(query,-1,-2);query.setEnabled(canQuery&&ready&&!busy&&!date.isBlank());
    }
    private void pickDate(){LocalDate now=LocalDate.now(ZoneId.of("Asia/Shanghai"));try{now=LocalDate.parse(date);}catch(Exception ignored){}
        new DatePickerDialog(this,(picker,y,m,d)->change("date",LocalDate.of(y,m+1,d).toString()),now.getYear(),now.getMonthValue()-1,now.getDayOfMonth()).show();}
    static String changeScript(String name,String value){return """
      (()=>{const name=NAME,value=VALUE;if(name==='date'){
        const e=document.getElementById('test1');if(!e||e.tagName!=='INPUT'||!/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(value))return false;
        e.value=value;e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));return e.value===value;
      }
      if(!['CampusName','buildName','floorNum','teachType','zyjc'].includes(name))return false;
      const visible=e=>e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden'&&!e.closest('.ng-hide');
      const nodes=[...document.querySelectorAll('select[name="'+name+'"]')].filter(visible);if(nodes.length!==1)return false;
      const e=nodes[0];if(e.matches(':disabled')||[...e.options].filter(o=>!o.matches(':disabled')&&!o.hidden&&!o.closest('optgroup[hidden]')&&o.value===value).length!==1)return false;
      if(name==='CampusName'&&value!==e.value){
        const buildings=[...document.querySelectorAll('select[name="buildName"]')].filter(visible);
        if(buildings.length!==1)return false;
        window.__uniRoomCampus?.observer?.disconnect();
        const link={value,node:buildings[0],changed:false};
        window.__uniRoomCampus=link;
        link.observer=new MutationObserver(()=>{link.changed=true;link.observer.disconnect()});
        link.observer.observe(link.node,{childList:true,subtree:true,characterData:true,attributes:true,attributeFilter:['value','label']});
      }
      e.value=value;e.dispatchEvent(new Event('change',{bubbles:true}));return e.value===value;})()
      """.replace("NAME",JSONObject.quote(name)).replace("VALUE",JSONObject.quote(value));}
    private void setBusy(boolean value){busy=value;for(View v:inputs)v.setEnabled(!value);if(query!=null)query.setEnabled(canQuery&&!value&&ready&&!date.isBlank());}
    private void change(String key,String value){
        if(!ready||busy||!live(generation))return;pendingFilterKey=key;pendingFilterValue=value;setBusy(true);status.setText("正在更新筛选条件…");results.removeAllViews();int token=++generation;
        guard(token,"筛选更新超时，请重新连接。");
        web.evaluateJavascript(changeScript(key,value),ok->{if(!live(token))return;
            if(!"true".equals(ok)){unavailable("筛选更新未确认，请重新读取学校选项。");return;}
            pollFilters(token,0,null,0);
        });
    }
    private JSONObject expected()throws JSONException{JSONObject e=new JSONObject().put("date",date);for(String key:KEYS)e.put(key,fields.getJSONObject(key).getString("selected"));return e;}
    /** Exact observed DataTables table headers, plus active filter values; never infer availability. */
    static String tableScript(){return """
      (()=>{const vis=e=>e&&e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden'&&!e.closest('.ng-hide');
      const text=e=>(e?.innerText||e?.textContent||'').trim();const expected=['序号','校区','教室名称','教室类别','座位数','考试座位数','使用状态'];
      const q=window.__uniOneRoomQuery;
      if(q?.failed)return {state:'failed',httpStatus:q.httpStatus||0};
      const tables=[...document.querySelectorAll('table')].filter(t=>{const th=[...t.querySelectorAll('thead tr:first-child > th,thead tr:first-child > td')];return /^tablelist[0-9]+-table$/.test(t.id)&&!!t.tBodies.length&&vis(t)&&th.length===8&&expected.every((label,i)=>text(th[i+1])===label);});
      if(tables.length!==1)return {state:'wait',reason:'table-count',tableCount:tables.length};
      const table=tables[0],rows=[];let empty='';for(const row of [...table.querySelectorAll('tbody tr')].filter(vis)){
        const cells=[...row.querySelectorAll('td')];if(cells.length===1&&cells[0].matches('.dataTables_empty,.dt-empty')){empty=text(cells[0]);continue;}
        if(cells.length!==8||!text(cells[2])||!text(cells[3])||!text(cells[7]))return {state:'wait'};
        rows.push({campus:text(cells[2]),room:text(cells[3]),type:text(cells[4]),seats:text(cells[5]),exam:text(cells[6]),status:text(cells[7])});
      }
      if(empty){
        const message=empty.replace(/[\\s　。.!！…]+/g,'').toLowerCase();
        if(/失败|错误|登录|过期|超时|error|failed/.test(message))return {state:'failed'};
        if(rows.length||!['暂无数据','暂无数据可用','无数据','表中数据为空','没有数据','无记录','暂无记录','未查询到数据','没有匹配结果','没有找到匹配的记录','没有找到符合条件的记录','nodataavailableintable','nomatchingrecordsfound'].includes(message))return {state:'wait'};
      }
      const scope=table.closest('.dataTables_wrapper,.dt-container')||document;
      const pager=(labels,suffix)=>[...scope.querySelectorAll('a,button')].filter(e=>vis(e)&&
        (labels.includes(text(e).replace(/[\\s　]+/g,''))||e.id===table.id+suffix||e.parentElement?.id===table.id+suffix)&&
        !e.disabled&&!e.closest('.disabled,[aria-disabled=true]')).length===1;
      let page=null,pages=null,total=null;
      try{
        const jq=window.jQuery;
        if(jq?.fn?.dataTable?.isDataTable?.(table)){
          const info=jq(table).DataTable().page.info();
          if([info.page,info.pages,info.start,info.end,info.recordsDisplay].every(x=>Number.isSafeInteger(x)&&x>=0)){
            if(info.end-info.start!==rows.length||info.end>info.recordsDisplay||
              (info.recordsDisplay>0&&(info.page>=info.pages||rows.length===0))||
              (info.page+1===info.pages&&info.end!==info.recordsDisplay))return {state:'wait',reason:'incomplete-page'};
            page=info.page;pages=info.pages;total=info.recordsDisplay;
          }
        }
      }catch(ignored){}
      const prev=(page===null||page>0)&&pager(['上页','上一页'],'_previous');
      const next=(page===null||page+1<pages)&&pager(['下页','下一页'],'_next');
      const selected={},labels={};for(const name of ['CampusName','buildName','floorNum','teachType','zyjc']){
        const nodes=[...document.querySelectorAll('select[name="'+name+'"]')].filter(vis);
        if(nodes.length!==1)return {state:'wait',reason:'filter-missing'};
        const e=nodes[0];selected[name]=e.value;labels[name]=text(e.options[e.selectedIndex]);
      }
      selected.date=document.getElementById('test1')?.value||'';
      let pending=false;
      try{
        const root=document.querySelector('[ng-app],[data-ng-app]')||document;
        pending=!!window.angular?.element(root).injector()?.get('$http')?.pendingRequests?.length;
      }catch(ignored){}
      const processing=pending||!!q?.processing||window.jQuery?.active>0||[...scope.querySelectorAll('.dataTables_processing,.dt-processing')].some(e=>vis(e)&&getComputedStyle(e).display!=='none');
      const redrawn=!!q&&q.table===table&&q.redrawn;
      const networkProof=!!q&&!processing&&!q.pending&&redrawn&&q.confirmed;
      return {state:'table',rows,empty,selected,labels,processing:processing||!!q?.pending,redrawn,networkProof,
        ajaxCount:q?.ajaxCount||0,dtCount:q?.dtCount||0,drawCount:q?.drawCount||0,mutations:q?.mutations||0,
        prev,next,page,pages,total,signature:JSON.stringify([rows,empty,page,pages,total,prev,next])};})()
      """;}
    static String queryScript(String expected,String action){return """
      (()=>{const expected=EXPECTED,action=ACTION;
      const vis=e=>e&&e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden'&&!e.closest('.ng-hide');
      const text=e=>(e?.innerText||e?.textContent||'').trim();
      for(const name of ['CampusName','buildName','floorNum','teachType','zyjc']){
        const nodes=[...document.querySelectorAll('select[name="'+name+'"]')].filter(vis);if(nodes.length!==1||nodes[0].value!==expected[name])return false;
      }
      const date=document.getElementById('test1');if(!date||date.value!==expected.date)return false;
      const labels=action==='query'?['查询','查询空教室','空教室查询']:action==='next'?['下页','下一页']:action==='prev'?['上页','上一页']:[];
      const tables=[...document.querySelectorAll('table')].filter(e=>vis(e)&&/^tablelist[0-9]+-table$/.test(e.id));
      if(action!=='query'&&tables.length!==1)return false;
      const scope=action==='query'?document:(tables[0].closest('.dataTables_wrapper,.dt-container')||document);
      const pagerId=action==='next'?tables[0].id+'_next':action==='prev'?tables[0].id+'_previous':null;
      const buttons=[...scope.querySelectorAll(action==='query'?'button,input[type=button],input[type=submit],a':'button,a')].filter(e=>vis(e)&&
        (labels.includes((e.tagName==='INPUT'?e.value:text(e)).replace(/[\\s　]+/g,''))||(pagerId&&(e.id===pagerId||e.parentElement?.id===pagerId))));
      if(buttons.length!==1||buttons[0].matches(':disabled')||buttons[0].closest('.disabled,[aria-disabled=true]'))return false;
      // Observe only this user-initiated query; never alter official request payloads.
      const before=window.__uniOneRoomQuery;if(before?.observer)before.observer.disconnect();
      const liveTable=t=>{if(!t||t.tagName!=='TABLE'||!/^tablelist[0-9]+-table$/.test(t.id)||!t.tBodies.length)return false;const h=[...t.querySelectorAll('thead tr:first-child > th,thead tr:first-child > td')];
         const names=['序号','校区','教室名称','教室类别','座位数','考试座位数','使用状态'];return h.length===8&&names.every((x,i)=>text(h[i+1])===x);};
      const q={table:null,redrawn:false,confirmed:false,processing:false,pending:false,
        dtCount:0,drawCount:0,mutations:0,ajaxCount:0};
      window.__uniOneRoomQuery=q;
      const current=()=>window.__uniOneRoomQuery===q;
      const reset=()=>{q.redrawn=false;q.confirmed=false;q.observer.takeRecords()};
      const redraw=t=>{
        if(!current()||!liveTable(t)||q.pending||(q.requestTable&&q.requestTable!==t))return;
        q.table=t;q.redrawn=true;q.confirmed=q.dtCount>0||q.ajaxCount>0;
      };
      q.observer=new MutationObserver(records=>{
        if(!current())return;
        for(const r of records){
          const target=r.target.nodeType===1?r.target:r.target.parentElement;
          const body=target?.closest('tbody');
          if(body){q.mutations++;redraw(body.closest('table'));}
          for(const node of r.addedNodes)if(node.nodeType===1){
            if(node.matches('tbody'))redraw(node.closest('table'));
            else if(node.matches('table'))redraw(node);
            else for(const t of node.querySelectorAll('table'))redraw(t);
          }
        }
      });
      q.observer.observe(document.body,{childList:true,subtree:true,characterData:true});
      const jq=window.jQuery;
      let clicking=true;
      if(typeof jq==='function'){
        const doc=jq(document);
        let request=null,settingsRef=null,draw=null;
        doc.off('.uniRoomQuery');
        doc.on('preXhr.dt.uniRoomQuery',(event,settings,data)=>{
          if(!current()||!liveTable(settings?.nTable))return;
          settingsRef=settings;q.requestTable=settings.nTable;draw=data?.draw==null?null:String(data.draw);
          request=null;q.pending=true;q.dtCount=0;q.ajaxCount=0;reset();
        });
        doc.on('ajaxSend.uniRoomQuery',(event,xhr,settings)=>{
          if(!current()||(!clicking&&!q.pending)||request)return;
          try{
            const u=new URL(settings.url,location.href);
            if(u.origin===location.origin&&!u.username&&!u.password){request=xhr;q.pending=true;}
          }catch(ignored){}
        });
        doc.on('error.dt.uniRoomQuery dt-error.dt.uniRoomQuery',(event,settings)=>{
          if(current()&&settingsRef&&settingsRef===settings)q.failed=true;
        });
        doc.on('ajaxError.uniRoomQuery',(event,xhr)=>{
          if(current()&&xhr===request){q.failed=true;q.httpStatus=xhr.status;}
        });
        doc.on('ajaxComplete.uniRoomQuery',(event,xhr)=>{
          if(!current()||xhr!==request||settingsRef)return;
          if(xhr.status<200||xhr.status>=300||xhr.responseJSON?.error||xhr.responseJSON?.success===false){
            q.failed=true;q.httpStatus=xhr.status;return;
          }
          q.pending=false;q.ajaxCount++;
        });
        doc.on('xhr.dt.uniRoomQuery',(event,settings,json,xhr)=>{
          if(!current()||settings!==settingsRef||!liveTable(settings?.nTable))return;
          if(request&&request!==xhr)return;
          if(!json||!xhr||xhr.status<200||xhr.status>=300||json.error||json.sError||json.success===false){
            q.failed=true;q.httpStatus=xhr?.status;return;
          }
          if(draw!==null&&json.draw!=null&&String(json.draw)!==draw)return;
          if(!request&&(draw===null||String(json.draw)!==draw))return;
          reset();q.pending=false;q.dtCount++;
        });
        doc.on('draw.dt.uniRoomQuery',(event,settings)=>{
          if(!current()||!liveTable(settings?.nTable))return;
          if(settingsRef&&settings!==settingsRef)return;
          q.drawCount++;redraw(settings.nTable);
        });
        doc.on('processing.dt.uniRoomQuery',(event,settings,processing)=>{if(current()&&liveTable(settings?.nTable))q.processing=!!processing;});
      }
      buttons[0].click();clicking=false;return true;})()
      """.replace("ACTION",JSONObject.quote(action)).replace("EXPECTED",expected);}
    private void submit(String action){
        if(!ready||busy||!canQuery||!live(generation))return;try{
            results.removeAllViews();String config=expected().toString();setBusy(true);status.setText("学校正在查询…");int token=++generation;repetitions=0;stableSignature="";
            guard(token,"学校查询未按时返回，请重新连接。");
            // Do not trigger a competing page-length request ahead of the query.
            web.evaluateJavascript(filterScript(),value->{
                if(!live(token))return;
                try{
                    JSONObject snapshot=new JSONObject(value);
                    if("ready".equals(snapshot.optString("state"))&&snapshot.optBoolean("canQuery")&&fields.toString().equals(snapshot.getJSONObject("fields").toString())&&date.equals(snapshot.optString("date"))){
                        captureBaseline(token,config,action);return;
                    }
                }catch(JSONException ignored){}
                setBusy(false);refreshFilters();
            });
        }catch(JSONException e){status.setText("筛选条件不足，未发起查询。");setBusy(false);}
    }
    private void captureBaseline(int token,String config,String action){
        if(!live(token))return;web.evaluateJavascript(tableScript(),before->{
            if(!live(token))return;previousRows="";expectedPage=-1;
            try{
                JSONObject obj=new JSONObject(before);
                JSONArray prior=obj.optJSONArray("rows");
                if(prior!=null)previousRows=prior.toString();
                if(!"query".equals(action)&&obj.optInt("page",-1)>=0)expectedPage=obj.getInt("page")+("next".equals(action)?1:-1);
                if(obj.optBoolean("processing")||(!"query".equals(action)&&
                   (!obj.optBoolean(action)||displayedPage.isBlank()||!displayedPage.equals(obj.optString("signature"))))){
                    status.setText("学校页面正在更新或页码已变化，请重新查询。");setBusy(false);return;
                }
            }catch(Exception ignored){
                if(!"query".equals(action)){status.setText("无法核验当前页，请重新查询。");setBusy(false);return;}
            }
            web.evaluateJavascript(queryScript(config,action),ok->{
                if(!live(token))return;
                if(!"true".equals(ok)){status.setText("官方查询入口或筛选条件未通过核验。");setBusy(false);return;}
                pollResults(token,config,0);
            });
        });
    }
    private static boolean exactFilters(JSONObject actual,String expected){try{JSONObject e=new JSONObject(expected);for(String key:KEYS)if(!actual.has(key)||actual.isNull(key)||!e.getString(key).equals(actual.optString(key)))return false;return e.getString("date").equals(actual.optString("date"));}catch(Exception ignored){return false;}}
    static boolean confirmedResult(JSONObject o,String config,String previous,int expectedPage){
        JSONObject actual=o.optJSONObject("selected");
        String sig=o.optString("signature");
        if(!"table".equals(o.optString("state"))||actual==null||!exactFilters(actual,config)||
           !coherentRows(o)||o.optBoolean("processing")||!o.optBoolean("redrawn")||sig.isBlank())return false;
        if(expectedPage>=0&&expectedPage!=o.optInt("page",-1))return false;
        // A placeholder, missing baseline or repeated result needs a successful response.
        JSONArray rows=o.optJSONArray("rows");
        return o.optBoolean("networkProof")||(!previous.isBlank()&&rows.length()>0&&!rows.toString().equals(previous));
    }
    private void pollResults(int token,String config,int tries){handler.postDelayed(()->{
        if(!live(token))return;web.evaluateJavascript(tableScript(),value->{
            if(!live(token))return;
            try{
                JSONObject o=new JSONObject(value);String sig=o.optString("signature");
                if("failed".equals(o.optString("state"))){
                    int code=o.optInt("httpStatus");
                    if(code==401||code==403||code==429){unavailable(failureMessage(code));return;}
                    status.setText(code>=400?failureMessage(code):"学校页面报告查询失败，请重试。");setBusy(false);return;
                }
                if(confirmedResult(o,config,previousRows,expectedPage)){
                    if(sig.equals(stableSignature))repetitions++;else {stableSignature=sig;repetitions=1;}
                    if(repetitions>=2){displayedPage=sig;showResults(o);setBusy(false);return;}
                }else {stableSignature="";repetitions=0;}
            }catch(Exception ignored){stableSignature="";repetitions=0;}
            if(tries>=28){unavailable("未能确认本次查询返回了新结果，请重新连接后再查。");return;}
            pollResults(token,config,tries+1);
        });
    },350);}
    /** Cross-check visible rows with independently read filter labels; never infer classroom status. */
    static boolean buildingMatches(String room,String building){
        // Ignore layout spacing only. An unverified alias may refer to another building.
        String prefix=building.replaceAll("[\\s　]+","");
        return !prefix.isEmpty()&&room.replaceAll("[\\s　]+","").startsWith(prefix);
    }
    static boolean coherentRows(JSONObject response){
        JSONArray rows=response.optJSONArray("rows");JSONObject labels=response.optJSONObject("labels");
        if(rows==null||labels==null)return false;
        String campus=labels.optString("CampusName"),building=labels.optString("buildName"),type=labels.optString("teachType");
        if(campus.isBlank()||rows.length()>0&&!response.optString("empty").isBlank())return false;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null||!campus.equals(row.optString("campus")))return false;
            if(row.optString("room").isBlank()||row.optString("status").isBlank())return false;
            if(!building.isBlank()&&!building.contains("全部")&&!building.contains("请选择")&&!buildingMatches(row.optString("room"),building))return false;
            if(!type.isBlank()&&!type.contains("全部")&&!type.contains("请选择")&&!type.equals(row.optString("type")))return false;
        }
        return rows.length()>0||!response.optString("empty").isBlank();
    }
    static boolean confirmedFree(JSONObject row){return row!=null&&"空闲".equals(row.optString("status"));}
    private void showResults(JSONObject response){
        results.removeAllViews();JSONArray rows=response.optJSONArray("rows");if(rows==null)return;int free=0;
        for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(!confirmedFree(row))continue;free++;
            LinearLayout item=card(results);item.addView(text(row.optString("room"),20,R.color.ink,true));item.addView(text(row.optString("campus")+" · "+row.optString("type")+" · "+row.optString("seats")+" 座",14,R.color.muted,false));item.addView(text("空闲",14,R.color.secondary,true));
        }
        String empty=response.optString("empty");if(free==0){LinearLayout b=card(results);b.addView(text(empty.isBlank()?"本页没有标记为空闲的教室":"学校未返回教室记录 · "+empty,16,R.color.ink,true));}
        int page=response.optInt("page",-1),pages=response.optInt("pages",-1),total=response.optInt("total",-1);
        if(page>=0&&pages>0&&total>=0){
            results.addView(text("第 "+(page+1)+" / "+pages+" 页 · 当前条件共 "+total+" 条教室记录（含非空闲）",14,R.color.muted,false));
            if((page+1<pages&&!response.optBoolean("next"))||(page>0&&!response.optBoolean("prev")))
                results.addView(text("学校页面还有其他结果，未能识别翻页入口。",14,R.color.muted,false));
        }else if(total<0)results.addView(text("仅核验当前页，未能确认总记录数。",14,R.color.muted,false));
        LinearLayout controls=new LinearLayout(this);if(response.optBoolean("prev"))controls.addView(button("上一页",false,()->submit("prev")),new LinearLayout.LayoutParams(0,-2,1));if(response.optBoolean("next"))controls.addView(button("下一页",false,()->submit("next")),new LinearLayout.LayoutParams(0,-2,1));if(controls.getChildCount()>0)results.addView(controls);
        status.setText((rows.length()==0?"学校页面未提供教室记录":"已核验 · 本页 "+free+" 间空闲教室")+" · "+LocalTime.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ofPattern("HH:mm")));
    }
    @Override protected void onDestroy(){stopped=true;handler.removeCallbacksAndMessages(null);if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}
