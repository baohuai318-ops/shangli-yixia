package org.unione.app;
import android.app.Activity;
import android.content.Intent;
import android.os.*;
import android.net.Uri;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;

public class TaskReadActivity extends Activity {
    public static class School extends TaskReadActivity{}
    public static class Chaoxing extends TaskReadActivity{}
    private WebView web;private String expected,host;
    private final Handler handler=new Handler(Looper.getMainLooper());private int visits;private boolean school,finished,readList,clicked;
    private TextView status;
    private boolean allowed(Uri u){
        String h=u.getHost();return "https".equals(u.getScheme())&&u.getUserInfo()==null&&h!=null&&
            (h.equals(host)||school&&h.endsWith(".usst.edu.cn")||!school&&h.endsWith(".chaoxing.com"));
    }
    @Override public void onCreate(Bundle b){
       super.onCreate(b);school=this instanceof School;readList=getIntent().getBooleanExtra("readList",false);
       String url=getIntent().getStringExtra("url");expected=getIntent().getStringExtra("title");
       Uri u=Uri.parse(url==null?"":url);host=u.getHost();
       if(host==null||!(school?host.endsWith(".usst.edu.cn"):host.endsWith(".chaoxing.com"))||!allowed(u)){finish();return;}
       WebProfiles.prepare(school);
       LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setGravity(Gravity.CENTER);root.setBackgroundColor(getColor(R.color.paper));
       status=new TextView(this);status.setText("正在读取作业正文…");status.setTextColor(getColor(R.color.ink));status.setTextSize(18);root.addView(status);
       Button back=ButtonChrome.create(this,"取消",ButtonChrome.Role.TINT);back.setOnClickListener(v->finish());root.addView(back,-2,-2);
       web=new WebView(this);web.setAlpha(0f);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
       WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
       CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,!school);s.setCacheMode(WebSettings.LOAD_NO_CACHE);s.setSupportMultipleWindows(false);if(!school){java.util.regex.Matcher chrome=java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(s.getUserAgentString());if(chrome.find()){s.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "+chrome.group()+" Safari/537.36");s.setUseWideViewPort(true);}}
       web.setWebViewClient(new WebViewClient(){
           public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){if(!r.isForMainFrame())return false;return !allowed(r.getUrl());}
           public void onPageFinished(WebView v,String url){poll(++visits,0);}
           public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())complete("", "作业正文暂无法加载。");}
       });
       Chrome.install(this,root);
       web.loadUrl(u.toString());handler.postDelayed(()->complete("","正文读取超时，请稍后重试。"),45000);
    }
    private void poll(int n,int attempt){
        handler.postDelayed(()->{
            if(finished||isDestroyed()||n!=visits)return;
            if(web.getUrl()==null||!allowed(Uri.parse(web.getUrl())))return;
            if(CampusSignIn.officialForm(web.getUrl())||web.getUrl().contains("passport.chaoxing.com")){complete("","学习平台需要重新登录；请在账号管理重新认证。");return;}
            if(!school&&readList&&!clicked){
                web.evaluateJavascript(CxTaskNavigation.step(expected,getIntent().getStringExtra("identity")),value->{
                    if(finished)return;
                    try{
                        JSONObject result=new JSONObject(value);String state=result.optString("state");
                        if("opened-task".equals(state))clicked=true;
                        if(state.startsWith("ambiguous")||state.startsWith("blocked")){complete("","无法确认作业详情入口");return;}
                    }catch(Exception ignored){}
                    if(visits==n&&attempt<45)poll(n,attempt+1);
                    else if(visits==n)complete("","未找到对应作业详情");
                });return;
            }
            String js="""
                (() => {
                  const expected=EXPECTED;
                  const body=document.body?.innerText||'';
                  if(!body.replace(/\\s+/g,"").includes(expected.replace(/\\s+/g,"")))return null;
                  const homework=document.querySelector(".homework-bd .activity-title.homework");
                  const sameTitle=homework&&(homework.innerText||"").replace(/\\s+/g,"")===expected.replace(/\\s+/g,"");
                  if(sameTitle){
                    const visible=e=>e.getClientRects().length&&getComputedStyle(e).visibility!=="hidden";
                    const fileRows=[...document.querySelectorAll(".homework-activity .attachment-row")].filter(visible);
                    const files=fileRows.map(e=>{
                      const name=(e.querySelector(".file-name")?.innerText||"").trim();
                      const ext=(e.querySelector(".file-extension")?.innerText||"").trim();
                      const link=[...e.querySelectorAll("a[href]")].find(a=>a.querySelector(".font-table-edit-download"));
                      if(!name||!link)return null;
                      try{const u=new URL(link.getAttribute("href"),location.origin);if(u.origin!=="https://1906.usst.edu.cn"||!/^\\/api\\/uploads\\/reference\\/[0-9]+\\/blob$/.test(u.pathname)||u.search||u.hash||u.username||u.password)return null;return {name:name+(name.endsWith(ext)?"":ext),url:u.href};}catch(e){return null;}
                    }).filter(Boolean).slice(0,30);
                    const blocks=[...document.querySelectorAll(".homework-activity .activity-attribute:not(.grey-bg)")].filter(visible).filter(e=>!e.querySelector(".attachments-wrapper"));
                    const bodyText=blocks.map(e=>(e.innerText||"").trim()).filter(Boolean).join("\\n\\n");
                    if(files.length||bodyText)return {text:bodyText||(files.length?"老师提供了 "+files.length+" 份作业附件。":""),files};
                  }
                   const selectors=['.questionLi .mark_name .qtContent','.questionLi .qtContent','.homework-description','.homework-content','.assignment-description','.assignment-content','.work-content','.question-content','.task-description','#workContent','.work_question','#workQuestion'];
                  const visible=e=>e.getClientRects().length&&getComputedStyle(e).visibility!=='hidden';
                  const rows=[];
                  for(const selector of selectors){
                    for(const e of document.querySelectorAll(selector))if(visible(e)&&!rows.some(x=>x.contains(e)||e.contains(x)))rows.push(e);
                  }
                  if(!rows.length&&READ_LIST){const titles=[...document.querySelectorAll(".homework-section .list-item .shorten-title")].filter(e=>visible(e)&&(e.innerText||"").replace(/\\s+/g,"")===expected.replace(/\\s+/g,""));if(titles.length===1){const t=titles[0],a=t.closest("a");if(a&&a.getAttribute("target")==="_blank")a.target="_self";t.click();return {clicked:true};}}
                  const text=rows.map(e=>e.innerText?.trim()).filter(Boolean).join('\\n\\n');
                  return text?{text:text.slice(0,20000)}:null;
                })()
                """.replace("EXPECTED",JSONObject.quote(expected==null?"":expected)).replace("READ_LIST",school&&readList&&!clicked?"true":"false");
            web.evaluateJavascript(js,value->{
                if(finished||visits!=n)return;
                try{if(value!=null&&!value.equals("null")){JSONObject result=new JSONObject(value);if(result.optBoolean("clicked"))clicked=true;String text=result.optString("text");if(!text.isBlank()){complete(text,"",result.optJSONArray("files"));return;}}}catch(Exception ignored){}
                if(attempt<35)poll(n,attempt+1);else complete("","暂未读取到平台正文，请稍后重试。");
            });
        },550);
    }
    private void complete(String body,String failure){complete(body,failure,null);}
    private void complete(String body,String failure,JSONArray files){
        if(finished||isFinishing()||isDestroyed())return;finished=true;handler.removeCallbacksAndMessages(null);
        setResult(RESULT_OK,new Intent().putExtra("body",body).putExtra("failure",failure).putExtra("files",files==null?"[]":files.toString()));finish();
    }
    @Override protected void onDestroy(){finished=true;handler.removeCallbacksAndMessages(null);if(web!=null){web.stopLoading();web.destroy();}super.onDestroy();}
}