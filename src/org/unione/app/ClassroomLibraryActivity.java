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
    private WebView web;private boolean stopped,busy,ready;private int generation;
    private JSONObject fields;private String date="",oldSignature="",stableSignature="",pendingFilterKey="",pendingFilterValue="";
    private int repetitions;private final Set<String> upgraded=new HashSet<>();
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
        results=column();content.addView(results);
    }
    private static boolean school(Uri u){String h=u.getHost();return "https".equals(u.getScheme())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&("lapp.usst.edu.cn".equals(h)||"ehall.usst.edu.cn".equals(h)||"ids6.usst.edu.cn".equals(h));}
    static boolean roomPage(Uri u){return school(u)&&"lapp.usst.edu.cn".equals(u.getHost())&&PATH.equals(u.getPath());}
    private static boolean allowed(Uri u){return school(u)&&(!"lapp.usst.edu.cn".equals(u.getHost())||roomPage(u));}
    private void connect(){
        if(stopped||web==null)return;
        ready=false;busy=true;pendingFilterKey="";pendingFilterValue="";status.setText("正在核对校园授权…");
        WebSettings settings=web.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);settings.setSupportMultipleWindows(false);settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){
                if(!request.isForMainFrame())return false;Uri u=request.getUrl();
                if(allowed(u)&&"GET".equals(request.getMethod()))return false;
                if("http".equals(u.getScheme())&&"ehall.usst.edu.cn".equals(u.getHost())&&u.getUserInfo()==null&&u.getPath()!=null&&u.getPath().startsWith("/amp-auth-adapter/")&&"GET".equals(request.getMethod())){
                    String next=u.buildUpon().scheme("https").build().toString();if(upgraded.add(next)){v.loadUrl(next);return true;}
                }
                unavailable("校园服务要求其他授权或页面发生变化，未继续查询。");return true;
            }
            @Override public void onPageFinished(WebView v,String url){
                if(stopped)return;Uri u=Uri.parse(url==null?"":url);
                if(roomPage(u)){if(!ready){int token=++generation;pollFilters(token,0,null,0);}return;}
                if(allowed(u)){
                    int token=generation;handler.postDelayed(()->{if(!stopped&&token==generation&&!roomPage(Uri.parse(web.getUrl()==null?"":web.getUrl())))unavailable("校园登录未完成，请在账号管理重新同步校园认证后重试。");},3500);
                }else unavailable("未进入指定空教室服务。");
            }
            @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())unavailable("校园服务暂不可达，请重试。");}
            @Override public void onReceivedHttpError(WebView w,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame())unavailable("校园查询暂不可用（HTTP "+e.getStatusCode()+"）。");}
        });
        web.loadUrl(ROOM);
        int token=generation;handler.postDelayed(()->{if(!stopped&&!ready&&token==generation)unavailable("校园授权或查询页面读取超时。");},18000);
    }
    private void unavailable(String message){
        if(stopped)return;++generation;busy=false;ready=false;status.setText(message);form.removeAllViews();
        form.addView(text("未获得可核验的教室数据",16,R.color.ink,true));form.addView(button("重试连接",false,this::connect));
        if(query!=null)query.setEnabled(false);
    }
    static String filterScript(){return """
      (()=>{const names=['CampusName','buildName','floorNum','teachType','zyjc'];
      const vis=e=>e&&e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden'&&!e.closest('.ng-hide');
      const text=e=>(e?.innerText||e?.textContent||'').trim();
      const fields={};for(const name of names){
        const nodes=[...document.querySelectorAll('select[name="'+name+'"]')].filter(vis);
        if(nodes.length!==1)return {state:'wait'};
        const e=nodes[0];const options=[...e.options].filter(o=>!o.disabled).map(o=>({value:o.value,label:text(o)}));
        if(options.length>200)return {state:'blocked'};
        fields[name]={selected:e.value,options};
      }
      const dates=[...document.querySelectorAll('input#test1')].filter(vis);
      const actions=[...document.querySelectorAll('button,input[type=button],input[type=submit],a')].filter(e=>vis(e)&&!e.disabled&&text(e).concat(e.tagName==='INPUT'?e.value:'')==='查询');
      if(dates.length!==1||actions.length!==1)return {state:'wait'};
      return {state:'ready',fields,date:dates[0].value};})()
      """;}
    private boolean live(int token){return !stopped&&token==generation&&web!=null&&roomPage(Uri.parse(web.getUrl()==null?"":web.getUrl()));}
    private void pollFilters(int token,int attempt,String prev,int repeat){handler.postDelayed(()->{
        if(!live(token))return;
        web.evaluateJavascript(filterScript(),value->{
            if(!live(token))return;
            try{
                JSONObject obj=new JSONObject(value);
                if("blocked".equals(obj.optString("state"))){unavailable("校园筛选结构超出可安全读取范围。");return;}
                JSONObject found=obj.optJSONObject("fields");String signature=found==null?"":found.toString()+"/"+obj.optString("date");
                int n=!signature.isBlank()&&signature.equals(prev)?repeat+1:1;
                boolean changedConfirmed=pendingFilterKey.isBlank()||("date".equals(pendingFilterKey)?pendingFilterValue.equals(obj.optString("date")):found!=null&&found.optJSONObject(pendingFilterKey)!=null&&pendingFilterValue.equals(found.optJSONObject(pendingFilterKey).optString("selected")));
                                boolean dependentReady=true;
                if("CampusName".equals(pendingFilterKey)){
                    JSONObject prior=fields==null?null:fields.optJSONObject("buildName"),current=found==null?null:found.optJSONObject("buildName");
                    JSONArray oldOptions=prior==null?null:prior.optJSONArray("options"),newOptions=current==null?null:current.optJSONArray("options");
                    dependentReady=oldOptions!=null&&newOptions!=null&&newOptions.length()>0&&!oldOptions.toString().equals(newOptions.toString());
                }else if("buildName".equals(pendingFilterKey)||"floorNum".equals(pendingFilterKey))dependentReady=attempt>=5;
                if("ready".equals(obj.optString("state"))&&found!=null&&n>=2&&changedConfirmed&&dependentReady){
                    fields=found;date=obj.optString("date");pendingFilterKey="";pendingFilterValue="";ready=true;busy=false;renderFilters();status.setText("已连接校园查询 · 请选择条件");return;
                }
                if(attempt>=18){unavailable("未能核验官方查询筛选条件。");return;}
                pollFilters(token,attempt+1,signature,n);
            }catch(Exception e){if(attempt>=18)unavailable("未能读取校园查询条件。");else pollFilters(token,attempt+1,null,0);}
        });
    },350);}
    private record Option(String value,String label){@Override public String toString(){return label;}}
    private void renderFilters(){
        form.removeAllViews();inputs.clear();
        for(int k=0;k<KEYS.length;k++){
            String key=KEYS[k];JSONObject fld=fields.optJSONObject(key);JSONArray arr=fld==null?null:fld.optJSONArray("options");
            form.addView(text(LABELS[k],14,R.color.muted,true));ArrayList<Option> options=new ArrayList<>();int selected=0;
            if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject o=arr.optJSONObject(i);if(o==null)continue;Option option=new Option(o.optString("value"),o.optString("label"));if(option.value.equals(fld.optString("selected")))selected=options.size();options.add(option);}
            Spinner spinner=new Spinner(this);spinner.setBackground(shape(R.color.paper,14));ArrayAdapter<Option> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,options);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(adapter);if(!options.isEmpty())spinner.setSelection(selected,false);
            spinner.setEnabled(!options.isEmpty());form.addView(spinner,-1,dp(48));inputs.add(spinner);space(form,5);
            spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(AdapterView<?> p){}
                public void onItemSelected(AdapterView<?> p,View v,int pos,long id){
                    if(busy||!ready||!spinner.isAttachedToWindow()||pos<0||pos>=options.size())return;Option choice=options.get(pos);
                    JSONObject current=fields.optJSONObject(key);if(current!=null&&!choice.value.equals(current.optString("selected")))change(key,choice.value);
                }
            });
        }
        form.addView(text("查询日期",14,R.color.muted,true));Button choose=button(date.isBlank()?"选择日期":date,false,this::pickDate);form.addView(choose,-1,-2);inputs.add(choose);space(form,8);
        query=button("查询空教室",true,()->submit("query"));form.addView(query,-1,-2);query.setEnabled(ready&&!busy&&!date.isBlank());
    }
    private void pickDate(){LocalDate now=LocalDate.now(ZoneId.of("Asia/Shanghai"));try{now=LocalDate.parse(date);}catch(Exception ignored){}
        new DatePickerDialog(this,(picker,y,m,d)->change("date",LocalDate.of(y,m+1,d).toString()),now.getYear(),now.getMonthValue()-1,now.getDayOfMonth()).show();}
    static String changeScript(String name,String value){return """
      (()=>{const name=NAME,value=VALUE;if(name==='date'){
        const e=document.getElementById('test1');if(!e||e.tagName!=='INPUT'||!/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(value))return false;
        e.value=value;e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));return e.value===value;
      }
      if(!['CampusName','buildName','floorNum','teachType','zyjc'].includes(name))return false;
      const nodes=[...document.querySelectorAll('select[name="'+name+'"]')];if(nodes.length!==1)return false;
      const e=nodes[0];if(![...e.options].some(o=>!o.disabled&&o.value===value))return false;
      e.value=value;e.dispatchEvent(new Event('change',{bubbles:true}));return e.value===value;})()
      """.replace("NAME",JSONObject.quote(name)).replace("VALUE",JSONObject.quote(value));}
    private void setBusy(boolean value){busy=value;for(View v:inputs)v.setEnabled(!value);if(query!=null)query.setEnabled(!value&&ready&&!date.isBlank());}
    private void change(String key,String value){
        if(!ready||busy||!live(generation))return;pendingFilterKey=key;pendingFilterValue=value;setBusy(true);status.setText("正在更新筛选条件…");results.removeAllViews();int token=++generation;
        web.evaluateJavascript(changeScript(key,value),ok->{if(!live(token))return;
            if(!"true".equals(ok)){status.setText("筛选更新未确认，请重试。");pendingFilterKey="";pendingFilterValue="";setBusy(false);renderFilters();return;}
            handler.postDelayed(()->pollFilters(token,0,null,0),1100);
        });
    }
    private JSONObject expected()throws JSONException{JSONObject e=new JSONObject().put("date",date);for(String key:KEYS)e.put(key,fields.getJSONObject(key).getString("selected"));return e;}
    /** Exact observed DataTables table headers, plus active filter values; never infer availability. */
    static String tableScript(){return """
      (()=>{const vis=e=>e&&e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden'&&!e.closest('.ng-hide');
      const text=e=>(e?.innerText||e?.textContent||'').trim();const expected=['序号','校区','教室名称','教室类别','座位数','考试座位数','使用状态'];
      const tables=[...document.querySelectorAll('table')].filter(t=>{const th=[...t.querySelectorAll('thead tr:first-child > th,thead tr:first-child > td')];return /^tablelist[0-9]+-table$/.test(t.id)&&!!t.tBodies.length&&vis(t)&&th.length===8&&expected.every((label,i)=>text(th[i+1])===label);});
      if(tables.length!==1)return {state:'wait',reason:'table-count',tableCount:tables.length};
      const table=tables[0],rows=[];let empty='';for(const row of [...table.querySelectorAll('tbody tr')].filter(vis)){
        const cells=[...row.querySelectorAll('td')];if(cells.length===1&&cells[0].classList.contains('dataTables_empty')){empty=text(cells[0]);continue;}
        if(cells.length!==8||!text(cells[2])||!text(cells[3])||!text(cells[7]))return {state:'wait'};
        rows.push({campus:text(cells[2]),room:text(cells[3]),type:text(cells[4]),seats:text(cells[5]),exam:text(cells[6]),status:text(cells[7])});
      }
      const pager=label=>[...document.querySelectorAll('a,button')].some(e=>vis(e)&&text(e)===label&&!e.disabled&&!e.closest('.disabled,[aria-disabled=true]'));
      const selected={},labels={};for(const name of ['CampusName','buildName','floorNum','teachType','zyjc']){const e=document.querySelector('select[name="'+name+'"]');if(!e)return {state:'wait',reason:'filter-missing'};selected[name]=e.value;labels[name]=text(e.options[e.selectedIndex]);}
      selected.date=document.getElementById('test1')?.value||'';
      const q=window.__uniOneRoomQuery;
      const processing=!!q?.processing||[...document.querySelectorAll('.dataTables_processing')].some(e=>vis(e)&&getComputedStyle(e).display!=='none');
      const redraw=!!q?Math.max(q.drawAt||0,q.mutationAt||0):0;const networkProof=!!q&&!processing&&(q.dtAt>0&&redraw>=q.dtAt||q.ajaxCount>0&&q.ajaxStartAt>0&&redraw>=q.ajaxStartAt);
      return {state:'table',rows,empty,selected,labels,processing,networkProof,
        ajaxCount:q?.ajaxCount||0,dtCount:q?.dtCount||0,drawCount:q?.drawCount||0,mutations:q?.mutations||0,
        prev:pager('上页'),next:pager('下页'),signature:JSON.stringify([rows,empty])};})()
      """;}
    static String queryScript(String expected,String action){return """
      (()=>{const expected=EXPECTED,action=ACTION;
      const vis=e=>e&&e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden'&&!e.closest('.ng-hide');
      const text=e=>(e?.innerText||e?.textContent||'').trim();
      for(const name of ['CampusName','buildName','floorNum','teachType','zyjc']){
        const nodes=[...document.querySelectorAll('select[name="'+name+'"]')].filter(vis);if(nodes.length!==1||nodes[0].value!==expected[name])return false;
      }
      const date=document.getElementById('test1');if(!date||date.value!==expected.date)return false;
      const label=action==='query'?'查询':action==='next'?'下页':action==='prev'?'上页':'';
      const buttons=[...document.querySelectorAll('button,input[type=button],input[type=submit],a')].filter(e=>vis(e)&&!e.disabled&&!e.closest('.disabled,[aria-disabled=true]')&&(e.tagName==='INPUT'?e.value:text(e))===label);
      if(!label||buttons.length!==1)return false;
      // Observe only this user-initiated query; never alter official request payloads.
      const before=window.__uniOneRoomQuery;if(before?.observer)before.observer.disconnect();
      const liveTable=t=>{if(!t||t.tagName!=='TABLE'||!/^tablelist[0-9]+-table$/.test(t.id)||!t.tBodies.length)return false;const h=[...t.querySelectorAll('thead tr:first-child > th,thead tr:first-child > td')];
         const names=['序号','校区','教室名称','教室类别','座位数','考试座位数','使用状态'];return h.length===8&&names.every((x,i)=>text(h[i+1])===x);};
      const q={dtAt:0,ajaxStartAt:0,drawAt:0,mutationAt:0,ajaxCount:0,dtCount:0,drawCount:0,mutations:0,processing:false};
      window.__uniOneRoomQuery=q;
      const asElement=node=>node?.nodeType===1?node:node?.parentElement;
      const inside=node=>{const e=asElement(node);return !!e&&liveTable(e.closest?.('table'));};
      const contains=node=>{const e=asElement(node);return !!e&&(liveTable(e)||[...(e.querySelectorAll?.('table')||[])].some(liveTable));};
      q.observer=new MutationObserver(records=>{
        if(window.__uniOneRoomQuery!==q)return;
        if(records.some(r=>inside(r.target)||[...r.addedNodes,...r.removedNodes].some(n=>inside(n)||contains(n)))){q.mutations++;q.mutationAt=Date.now();}
      });
      q.observer.observe(document.body,{childList:true,subtree:true,characterData:true});
      const jq=window.jQuery;
      if(jq){
        const doc=jq(document),requests=new WeakMap(),draws=new Set();
        doc.off('.uniRoomQuery');
        doc.on('ajaxSend.uniRoomQuery',(event,xhr,settings)=>{
          if(window.__uniOneRoomQuery!==q)return;
          try{const u=new URL(settings.url,location.href);if(u.origin===location.origin&&!u.username&&!u.password)requests.set(xhr,Date.now());}catch(e){}
        });
        doc.on('ajaxComplete.uniRoomQuery',(event,xhr)=>{
          if(window.__uniOneRoomQuery!==q||!requests.has(xhr)||xhr.status<200||xhr.status>=300)return;
          q.ajaxCount++;q.ajaxStartAt=Math.max(q.ajaxStartAt,requests.get(xhr)||0);
        });
        doc.on('preXhr.dt.uniRoomQuery',(event,settings,data)=>{
          if(window.__uniOneRoomQuery!==q||!liveTable(settings?.nTable))return;
          if(data&&Number.isFinite(Number(data.draw)))draws.add(Number(data.draw));
        });
        doc.on('xhr.dt.uniRoomQuery',(event,settings,json,xhr)=>{
          if(window.__uniOneRoomQuery!==q||!liveTable(settings?.nTable)||!json||!xhr||xhr.status<200||xhr.status>=300)return;
          if(requests.has(xhr)||Number.isFinite(Number(json.draw))&&draws.has(Number(json.draw))){q.dtCount++;q.dtAt=Date.now();}
        });
        doc.on('draw.dt.uniRoomQuery',(event,settings)=>{if(window.__uniOneRoomQuery===q&&liveTable(settings?.nTable)){q.drawCount++;q.drawAt=Date.now();}});
        doc.on('processing.dt.uniRoomQuery',(event,settings,processing)=>{if(window.__uniOneRoomQuery===q&&liveTable(settings?.nTable))q.processing=!!processing;});
      }
      buttons[0].click();return true;})()
      """.replace("ACTION",JSONObject.quote(action)).replace("EXPECTED",expected);}
    static String pageSizeScript(){return """
      (()=>{const nodes=[...document.querySelectorAll('select[name]')].filter(e=>/^tablelist.*-table_length$/.test(e.name)&&e.getClientRects().length&&[...e.options].some(o=>o.value==='100'));
        if(nodes.length!==1)return false;nodes[0].value='100';nodes[0].dispatchEvent(new Event('change',{bubbles:true}));return true;})()
      """;}
    private void submit(String action){
        if(!ready||busy||!live(generation))return;try{
            String config=expected().toString();setBusy(true);status.setText("学校正在查询…");int token=++generation;repetitions=0;stableSignature="";
            // Before a new query, request the largest observed result display size, then capture baseline.
            if("query".equals(action))web.evaluateJavascript(pageSizeScript(),ignored->{if(live(token))handler.postDelayed(()->captureBaseline(token,config,action),500);});
            else captureBaseline(token,config,action);
        }catch(JSONException e){status.setText("筛选条件不足，未发起查询。");setBusy(false);}
    }
    private void captureBaseline(int token,String config,String action){
        if(!live(token))return;web.evaluateJavascript(tableScript(),before->{
            if(!live(token))return;oldSignature="";
            try{JSONObject obj=new JSONObject(before);oldSignature=obj.optString("signature");}catch(Exception ignored){}
            web.evaluateJavascript(queryScript(config,action),ok->{
                if(!live(token))return;
                if(!"true".equals(ok)){status.setText("官方查询入口或筛选条件未通过核验。");setBusy(false);return;}
                handler.postDelayed(()->pollResults(token,config,0),750);
            });
        });
    }
    private boolean exactFilters(JSONObject actual,String expected){try{JSONObject e=new JSONObject(expected);for(String key:KEYS)if(!e.getString(key).equals(actual.optString(key)))return false;return e.getString("date").equals(actual.optString("date"));}catch(Exception ignored){return false;}}
    private void pollResults(int token,String config,int tries){handler.postDelayed(()->{
        if(!live(token))return;web.evaluateJavascript(tableScript(),value->{
            if(!live(token))return;
            try{
                JSONObject o=new JSONObject(value);JSONObject actual=o.optJSONObject("selected");String sig=o.optString("signature");
                boolean sameFilters=actual!=null&&exactFilters(actual,config),sameRows=sig.equals(oldSignature),proof=o.optBoolean("networkProof"),coherent=coherentRows(o);
                if("table".equals(o.optString("state"))&&sameFilters&&coherent&&!o.optBoolean("processing")&&!sig.isBlank()&&(!sameRows||proof)){
                    if(sig.equals(stableSignature))repetitions++;else {stableSignature=sig;repetitions=1;}
                    if(repetitions>=2){showResults(o);setBusy(false);return;}
                }else {stableSignature="";repetitions=0;}
            }catch(Exception ignored){}
            if(tries>=28){status.setText("未能确认本次新查询结果，保留已核验的数据。请重试或调整筛选条件。");setBusy(false);return;}
            pollResults(token,config,tries+1);
        });
    },350);}
    /** Cross-check visible rows with independently read filter labels; never infer classroom status. */
    private boolean coherentRows(JSONObject response){
        JSONArray rows=response.optJSONArray("rows");JSONObject labels=response.optJSONObject("labels");
        if(rows==null||labels==null)return false;
        String campus=labels.optString("CampusName"),building=labels.optString("buildName"),type=labels.optString("teachType");
        if(campus.isBlank())return false;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null||!campus.equals(row.optString("campus")))return false;
            if(!building.isBlank()&&!building.contains("全部")&&!building.contains("请选择")&&!row.optString("room").startsWith(building))return false;
            if(!type.isBlank()&&!type.contains("全部")&&!type.contains("请选择")&&!type.equals(row.optString("type")))return false;
        }
        return rows.length()>0||!response.optString("empty").isBlank();
    }
    private void showResults(JSONObject response){
        results.removeAllViews();JSONArray rows=response.optJSONArray("rows");if(rows==null)return;int free=0;
        for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null||!"空闲".equals(row.optString("status")))continue;free++;
            LinearLayout item=card(results);item.addView(text(row.optString("room"),20,R.color.ink,true));item.addView(text(row.optString("campus")+" · "+row.optString("type")+" · "+row.optString("seats")+" 座",14,R.color.muted,false));item.addView(text("空闲",14,R.color.secondary,true));
        }
        String empty=response.optString("empty");if(free==0){LinearLayout b=card(results);b.addView(text(empty.isBlank()?"本页没有标记为空闲的教室":empty,16,R.color.ink,true));}
        LinearLayout controls=new LinearLayout(this);if(response.optBoolean("prev"))controls.addView(button("上一页",false,()->submit("prev")),new LinearLayout.LayoutParams(0,-2,1));if(response.optBoolean("next"))controls.addView(button("下一页",false,()->submit("next")),new LinearLayout.LayoutParams(0,-2,1));if(controls.getChildCount()>0)results.addView(controls);
        status.setText("已核验 · 本页 "+free+" 间空闲教室 · "+LocalTime.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ofPattern("HH:mm")));
    }
    @Override protected void onDestroy(){stopped=true;handler.removeCallbacksAndMessages(null);if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}
