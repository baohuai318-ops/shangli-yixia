package org.unione.app;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import org.json.*;
import java.util.*;

/** User-driven school form automation. Never submits until the user confirms the native review. */
public final class SchoolSubmitActivity extends Activity {
    private WebView web;private TextView status;private Button send;private final Handler handler=new Handler(Looper.getMainLooper());
    private String wanted,writing,submissionKey,listUrl;private long submittedAt;private boolean checkingList,lookupPartial;private int lookupPage=1,lookupMatches,lookupTries;private String lookupStatus="";private ArrayList<String> pictures,names;private final ArrayList<Uri> imageUris=new ArrayList<>();
    private final Set<String> done=new HashSet<>();private int generation,attempts;private boolean ready,sending,stopped,chooserUsed,confirmationOffered;
    static boolean allowed(String url){try{Uri u=Uri.parse(url==null?"":url);return "https".equals(u.getScheme())&&"1906.usst.edu.cn".equals(u.getHost())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getPath()!=null&&u.getPath().matches("/course/[0-9]+/(homework|learning-activity|activity|activities)(/[^/]+)?");}catch(Exception e){return false;}}
    private boolean safeList(String url){return allowed(url)&&Uri.parse(url).getPath().matches("/course/[0-9]+/homework")&&Uri.parse(url).getQuery()==null;}
    private boolean official(Uri u){return "https".equals(u.getScheme())&&u.getUserInfo()==null&&"1906.usst.edu.cn".equals(u.getHost())&&(u.getPort()==-1||u.getPort()==443);}
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private Button action(String t,Runnable r){Button b=AssignmentChrome.button(this);b.setText(t);b.setOnClickListener(v->r.run());return b;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);Intent i=getIntent();String source=i.getStringExtra("url");wanted=i.getStringExtra("title");listUrl=i.getStringExtra("listUrl");if(!safeList(listUrl))listUrl=safeList(source)?source:null;writing=i.getStringExtra("text");submissionKey=i.getStringExtra("submissionKey");pictures=i.getStringArrayListExtra("pictures");names=i.getStringArrayListExtra("names");
        if(writing==null)writing="";if(pictures==null)pictures=new ArrayList<>();if(names==null)names=new ArrayList<>();
        if(submissionKey==null||!submissionKey.matches("USST-[0-9a-f]{64}")||!SubmissionJournal.state(this,submissionKey).isEmpty()||!allowed(source)||wanted==null||wanted.isBlank()||wanted.length()>300||writing.length()>50000||pictures.size()!=names.size()||pictures.size()>10||writing.isBlank()&&pictures.isEmpty()){finish();return;}
        for(String raw:pictures){Uri u=Uri.parse(raw);String type=getContentResolver().getType(u);if(!"content".equals(u.getScheme())||type==null||!type.startsWith("image/")){finish();return;}imageUris.add(u);}
        WebProfiles.prepare(true);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(16),dp(16),dp(16),dp(16));root.setBackgroundColor(getColor(R.color.paper));
        root.addView(action("‹ 返回",()->{if(sending)Toast.makeText(this,"正在等待学校回执",Toast.LENGTH_SHORT).show();else finish();}),-1,-2);
        TextView title=new TextView(this);title.setText(wanted);Chrome.type(title,24);title.setTextColor(getColor(R.color.ink));title.setPadding(0,dp(18),0,dp(8));root.addView(title);
        status=new TextView(this);status.setText("正在核对学校作业表单…");status.setTextSize(16);status.setTextColor(getColor(R.color.ink));status.setPadding(0,dp(12),0,dp(12));root.addView(status);
        TextView review=new TextView(this);review.setText("本次文字 "+writing.codePointCount(0,writing.length())+" 字 · "+pictures.size()+" 张图片");review.setTextColor(getColor(R.color.muted));root.addView(review);
        send=action("正式交付作业",this::confirm);AssignmentChrome.styleButton(send,true);send.setEnabled(false);root.addView(send,-1,-2);
        web=new WebView(this);web.setAlpha(0f);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        WebSettings settings=web.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);settings.setAllowFileAccess(false);settings.setAllowContentAccess(true);settings.setSupportMultipleWindows(false);settings.setCacheMode(WebSettings.LOAD_NO_CACHE);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebChromeClient(new WebChromeClient(){
            public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> cb,FileChooserParams params){
                if(stopped||sending||chooserUsed||imageUris.isEmpty()||!official(Uri.parse(view.getUrl()==null?"":view.getUrl()))||!done.contains("local")){cb.onReceiveValue(null);return true;}
                if(imageUris.size()>1&&params.getMode()!=FileChooserParams.MODE_OPEN_MULTIPLE){cb.onReceiveValue(null);fail("平台文件选择器未支持多选；没有交付作业。");return true;}
                chooserUsed=true;cb.onReceiveValue(imageUris.toArray(new Uri[0]));status.setText("正在等候学校确认附件上传…");return true;
            }
            public void onPermissionRequest(PermissionRequest request){request.deny();}
        });
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                if(v==web){web=null;generation++;WebRendererRecovery.dispose(v);
                    fail(sending?"学校作业页面中断，提交状态待核对，请勿重复交付。":"学校作业页面暂时中断，请重新打开作业。");
                }else WebRendererRecovery.dispose(v);
                return true;
            }
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){if(!r.isForMainFrame())return false;if(!official(r.getUrl())){fail("学校作业会话需要重新认证；未交付。");return true;}return false;}
            public void onPageFinished(WebView v,String url){if(!official(Uri.parse(url))){fail("未到达学校作业页面。");return;}poll(++generation);}
            public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError error){if(r.isForMainFrame())fail("学校作业页面读取失败；未确认交付。");}
            public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse error){if(r.isForMainFrame())fail("学校作业页面返回错误；未确认交付。");}
        });
        Chrome.install(this,root);web.loadUrl(source);handler.postDelayed(()->{if(!ready&&!sending&&!stopped)fail("准备作业表单超时；未交付。请重新同步后再试。");},150000);
    }
    private void poll(int visit){
        handler.postDelayed(()->{
            if(stopped||isDestroyed()||isFinishing()||visit!=generation||ready&&!sending)return;
            if(sending&&submittedAt>0&&android.os.SystemClock.elapsedRealtime()-submittedAt>22000&&!confirmationOffered){fail("交付结果待确认，可返回刷新这一份作业，请勿重复提交。");return;}
            if(++attempts>200){fail(sending?"未能确认学校回执，请先刷新任务状态，不要重复交付。":"未能验证作业表单；没有交付。");return;}
            if(checkingList){
                web.evaluateJavascript(SchoolHomeworkApi.readScript(listUrl,lookupPage),value->{
                    if(stopped||visit!=generation)return;
                    try{
                        JSONObject observation=new JSONObject(value);
                        if("page".equals(observation.optString("state"))){
                            JSONArray rows=observation.optJSONArray("rows");lookupPartial|=observation.optBoolean("partial")||rows==null;
                            if(rows!=null)for(int i=0;i<rows.length();i++){
                                JSONObject row=rows.optJSONObject(i);if(row!=null&&wanted.trim().equals(row.optString("title").trim())){lookupMatches++;lookupStatus=row.optString("status");}
                            }
                            if(observation.optBoolean("hasMore")&&!observation.isNull("nextPage")){
                                lookupPage=observation.getInt("nextPage");web.loadUrl(SchoolHomeworkApi.requestUrl(listUrl,lookupPage));return;
                            }
                            if(!lookupPartial&&lookupMatches==1&&"已交".equals(lookupStatus)){verifiedReceipt();return;}
                            if(lookupTries++<1){lookupPage=1;lookupMatches=0;lookupPartial=false;lookupStatus="";handler.postDelayed(()->{if(!stopped)web.loadUrl(SchoolHomeworkApi.requestUrl(listUrl,1));},700);return;}
                            fail("学校尚未确认提交，请刷新这份作业，勿重复提交。");return;
                        }
                    }catch(Exception ignored){}
                    poll(visit);
                });return;
            }
            String config;try{config=new JSONObject().put("wanted",wanted).put("writing",writing).put("names",new JSONArray(names)).put("done",new JSONArray(done)).put("sending",sending).put("chosen",chooserUsed).toString();}catch(JSONException e){fail("无法准备提交。");return;} final String script=SCRIPT.replace("SUBMISSION_CONFIG",config);
            web.evaluateJavascript(script,value->{
                if(stopped||visit!=generation)return;
                try{
                    JSONObject obj=new JSONObject(value);String state=obj.optString("state");String note=obj.optString("note");
                    if("receipt".equals(state)&&sending){verifiedReceipt();return;}
                    if("confirm-no-upload".equals(state)&&sending&&!done.contains("no-upload-confirm")&&!confirmationOffered){
                        done.add("no-upload-confirm");confirmationOffered=true;confirmSchool();return;
                    }
                    if("confirm".equals(state)&&sending&&!confirmationOffered){confirmationOffered=true;send.setText("确认学校交付");send.setEnabled(true);status.setText("学校还有一次交付确认，请核对后确认。");return;}
                    if(sending&&!checkingList&&!confirmationOffered&&submittedAt>0&&android.os.SystemClock.elapsedRealtime()-submittedAt>3000&&listUrl!=null){
                    checkingList=true;status.setText("正在核对这份作业状态");web.loadUrl(SchoolHomeworkApi.requestUrl(listUrl,1));return;
                }
                if("blocked".equals(state)){fail(note.isBlank()?"无法验证学校表单；未确认交付。":note);return;}
                    if("ready".equals(state)&&!sending){ready=true;send.setEnabled(true);status.setText("已核对作业标题、文字及附件。请确认正式交付。");return;}
                    if("action".equals(state))done.add(obj.optString("action"));
                    if(!note.isBlank())status.setText(note);
                }catch(Exception ignored){}
                poll(visit);
            });
        },650);
    }
    private static final String SCRIPT="""
       (() => {
         const config=SUBMISSION_CONFIG;const {wanted,writing,names,sending,chosen}=config,done=new Set(config.done);
         const norm=s=>(s||"").replace(/\\s+/g,"").trim(),visible=e=>e&&e.getClientRects().length&&getComputedStyle(e).visibility!=="hidden"&&!e.closest(".ng-hide");
         const content=s=>(s||"").replace(/\\r\\n?/g,"\\n").replace(/\\u00a0/g," ");
         const exact=(scope,selector,label)=>[...scope.querySelectorAll(selector)].filter(e=>visible(e)&&(e.innerText||"").trim()===label&&!e.disabled&&!e.classList.contains("disabled"));
         const action=(e,key,note)=>{e.click();return {state:"action",action:key,note};};
         const title=document.querySelector(".homework-bd .activity-title.homework");
         if(!title||norm(title.innerText)!==norm(wanted)){
           if(sending){
             const matched=[...document.querySelectorAll(".homework-section .list-item")].filter(e=>visible(e)&&norm(e.querySelector(".shorten-title")?.innerText)===norm(wanted));
             if(matched.length===1){
               const state=norm(matched[0].children[2]?.querySelector(".detail")?.innerText);
               if(["已交","已提交","Submitted"].includes(state))return {state:"receipt"};
             }
             return {state:"wait",note:"正在等候学校回执…"};
           }
           const titles=[...document.querySelectorAll(".homework-section .list-item .shorten-title")].filter(e=>visible(e)&&norm(e.innerText)===norm(wanted));
           if(titles.length===1&&!done.has("task"))return action(titles[0],"task","正在打开当前作业…");
           return {state:"wait",note:"正在核对当前作业标题…"};
         }
         if(sending){
           const noUpload=document.querySelector("#no-upload-popup.reveal-modal.open");
           if(noUpload&&visible(noUpload)&&names.length===0&&(noUpload.innerText||"").includes("确认提交")&&exact(noUpload,"button","提交").length===1)return {state:"confirm-no-upload"};
           const confirmation=[...document.querySelectorAll(".confirmation-popup.open,.confirmation-popup[aria-hidden=false]")].filter(visible).find(e=>/确认|确定/.test(e.innerText||"")&&/交付|提交/.test(e.innerText||""));
           if(confirmation)return {state:"confirm"};
           const prompts=[...document.querySelectorAll(".homework-bd .section-prompt-message")].filter(visible).map(e=>(e.innerText||"").trim());
           const openEditor=[...document.querySelectorAll(".reveal-modal.open .simditor-body[contenteditable=true]")].some(visible);
           if(!openEditor&&!document.querySelector("#no-upload-popup.reveal-modal.open")&&prompts.some(p=>/^(?:已提交|已交付|提交成功|交付成功|作业已经交付|作业已提交)(?:\\s*[（(][^）)]*[）)])?$/.test(p)))return {state:"receipt"};
           return {state:"wait",note:"正在等待学校正式交付回执…"};
         }
         const editors=[...document.querySelectorAll(".reveal-modal.open:not(.file-select) .simditor-body[contenteditable=true]")].filter(visible);
         if(editors.length!==1){
           const write=exact(document,".submit-homework","写作业");
           if(write.length===1&&!done.has("editor"))return action(write[0],"editor","正在打开学校作业编辑器…");
           const tab=exact(document,".activity-detail-tabs a,.activity-detail-tabs span,.activity-detail-tabs li","我的作业");
           if(tab.length&&!done.has("tab"))return action(tab.find(e=>e.tagName==="A")||tab.at(-1),"tab","正在读取个人作业状态…");
           return {state:"wait",note:"正在验证学校作业可交付状态…"};
         }
         const editor=editors[0],dialog=editor.closest(".reveal-modal.open");
         if(!done.has("text")){
           if(content(editor.innerText)&&content(editor.innerText)!==content(writing))return {state:"blocked",note:"学校已有不同的草稿，已停止以免覆盖它。"};
           if(writing){editor.focus();let inserted=false;try{inserted=document.execCommand("insertText",false,writing);}catch(ignored){}if(!inserted&&!content(editor.innerText))editor.innerText=writing;editor.dispatchEvent(new InputEvent("input",{bubbles:true,inputType:"insertText",data:writing}));editor.dispatchEvent(new Event("change",{bubbles:true}));editor.dispatchEvent(new KeyboardEvent("keyup",{bubbles:true}));editor.blur();}
           return {state:"action",action:"text",note:"正在校验作业文字…"};
         }
         if(content(editor.innerText)!==content(writing))return {state:"blocked",note:"学校编辑器未确认文字内容，没有交付。"};
         if(names.length){
           const fileNameList=scope=>[...scope.querySelectorAll(".attachment-row,.file-name,.file-name-wrapper,.upload-file-name,.file-item")].filter(visible).map(e=>norm(e.innerText));
           const matched=(hay,name)=>hay.some(t=>t===norm(name)||t.includes(norm(name)));
           const attached=names.every(n=>matched(fileNameList(dialog),n));
           if(!attached){
             const fileModal=[...document.querySelectorAll(".file-select.open")].filter(visible)[0];
             if(!fileModal){
               const add=exact(dialog,"button,a","添加文件");
               if(add.length===1&&!done.has("add"))return action(add[0],"add","正在准备学校附件选择器…");
               return {state:"wait",note:"等待学校确认附件已添加…"};
             }
             if(!done.has("local")){
               const local=exact(fileModal,"a,button","本地上传");if(local.length===1)return action(local[0],"local","正在准备本地上传…");
             }
             if(!chosen&&!done.has("picker")){
               const picker=exact(fileModal,".upload-select-area,a,button","上传");if(picker.length===1)return action(picker[0],"picker","正在上传你选择的图片…");
             }
             if(chosen){
               const text=fileModal.innerText||"";
               if(/上传失败|上传错误/.test(text))return {state:"blocked",note:"学校报告附件上传失败。没有交付作业。"};
               const fileVisible=names.every(n=>norm(text).includes(norm(n)));
               if(fileVisible&&!/上传中|正在上传|上传进度/.test(text)){
                 const controls=[...fileModal.querySelectorAll("button,a")].filter(e=>visible(e)&&!e.disabled&&/^(确定|确认|添加|插入|选择文件|完成)$/.test((e.innerText||"").trim()));
                 if(controls.length===1&&!done.has("file-confirm"))return action(controls[0],"file-confirm","正在将附件加入作业…");
               }
             }
             return {state:"wait",note:"等待学校确认全部图片附件，未交付…"};
           }
         }
         const send=exact(dialog,"button,a","交付作业");
         if(send.length===1)return {state:"ready"};
         return {state:"wait",note:"学校暂未允许正式交付。"};
       })()
       """;
    private void confirm(){
        if(stopped)return;
        if(sending&&confirmationOffered){new AssignmentChrome.Dialog(this).setTitle("确认交付").setMessage("学校请求再次确认这次作业交付。").setNegativeButton("取消",null).setPositiveButton("正式确认",(d,n)->confirmSchool()).show();return;}
        if(!ready||sending)return;
        new AssignmentChrome.Dialog(this).setTitle("交付作业").setMessage("现在将实际向老师交付此作业。确认内容与附件无误后继续。").setNegativeButton("再检查",null).setPositiveButton("正式交付",(d,n)->sendNow()).show();
    }
    private void sendNow(){
        if(!ready||sending||stopped)return;if(!SubmissionJournal.put(this,submissionKey,"PENDING")){fail("无法记录交付状态，已停止。");return;}sending=true;submittedAt=android.os.SystemClock.elapsedRealtime();ready=false;send.setEnabled(false);status.setText("正在向学校交付作业，请等待回执…");
        String js="""
            (()=>{const config=FINAL_CONFIG,norm=s=>(s||"").replace(/\\s+/g,""),ct=s=>(s||"").replace(/\\r\\n?/g,"\\n").replace(/\\u00a0/g," ");const v=e=>e&&e.getClientRects().length&&!e.closest(".ng-hide");const title=document.querySelector(".homework-bd .activity-title.homework");if(!title||norm(title.innerText)!==norm(config.expected))return false;const editors=[...document.querySelectorAll(".reveal-modal.open:not(.file-select) .simditor-body[contenteditable=true]")].filter(v);if(editors.length!==1||ct(editors[0].innerText)!==ct(config.writing))return false;const box=editors[0].closest(".reveal-modal.open");const attached=[...box.querySelectorAll(".attachment-row,.file-name,.file-name-wrapper,.upload-file-name,.file-item")].filter(v).map(e=>norm(e.innerText));if(!config.names.every(n=>attached.some(t=>t===norm(n)||t.includes(norm(n)))))return false;const es=[...box.querySelectorAll("button")].filter(e=>v(e)&&!e.disabled&&(e.innerText||"").trim()==="交付作业");if(es.length!==1)return false;es[0].click();return true;})()
            """;try{js=js.replace("FINAL_CONFIG",new JSONObject().put("expected",wanted).put("writing",writing).put("names",new JSONArray(names)).toString());}catch(JSONException e){fail("交付数据核验失败。");return;}
        web.evaluateJavascript(js,val->{if("false".equals(val)){SubmissionJournal.clear(this,submissionKey);fail("学校交付按钮未通过验证，没有交付。");return;}if(!"true".equals(val)){fail("未能确认学校是否接受交付，请先刷新任务状态，不要重复提交。");return;}attempts=0;poll(++generation);});
    }
    private void confirmSchool(){
        send.setEnabled(false);String js="""
           (()=>{const v=e=>e&&e.getClientRects().length&&!e.closest(".ng-hide");
             const ct=s=>(s||"").replace(/\\r\\n?/g,"\\n").replace(/\\u00a0/g," ");
             const expectedTitle=document.querySelector(".homework-bd .activity-title.homework");
             const editor=document.querySelector("#submit-popup .simditor-body[contenteditable=true]");
             if(!expectedTitle||!editor||expectedTitle.innerText.replace(/\\s+/g,"")!==EXPECTED.replace(/\\s+/g,"")||ct(editor.innerText)!==ct(WRITING))return false;
             const noUpload=document.querySelector("#no-upload-popup.reveal-modal.open");
             if(NO_UPLOAD&&v(noUpload)&&(noUpload.innerText||"").includes("确认提交")){
               const buttons=[...noUpload.querySelectorAll("button")].filter(e=>v(e)&&!e.disabled&&(e.innerText||"").trim()==="提交");
               if(buttons.length!==1)return false;buttons[0].click();return true;
             }
             if(NO_UPLOAD)return false;
             const dialog=[...document.querySelectorAll(".confirmation-popup.open,.confirmation-popup[aria-hidden=false]")].filter(v).find(e=>/确认|确定/.test(e.innerText||"")&&/交付|提交/.test(e.innerText||""));
             if(!dialog)return false;const yes=[...dialog.querySelectorAll("button,a")].filter(e=>v(e)&&!e.disabled&&/^(确认|确定|交付作业|提交作业)$/.test((e.innerText||"").trim()));if(yes.length!==1)return false;yes[0].click();return true;
           })()
           """.replace("NO_UPLOAD",names.isEmpty()&&done.contains("no-upload-confirm")?"true":"false").replace("EXPECTED",JSONObject.quote(wanted)).replace("WRITING",JSONObject.quote(writing));
        web.evaluateJavascript(js,val->{if(!"true".equals(val)){fail("未能确认学校交付确认框，请先刷新作业状态。");return;}confirmationOffered=false;submittedAt=android.os.SystemClock.elapsedRealtime();attempts=0;poll(++generation);});
    }
    private void verifiedReceipt(){
        if(stopped)return;stopped=true;SubmissionJournal.put(this,submissionKey,"VERIFIED");status.setText("学校已确认作业交付");setResult(RESULT_OK,new Intent().putExtra("submitted",true));send.setEnabled(false);
        new AssignmentChrome.Dialog(this).setTitle("作业已提交").setPositiveButton("完成",(d,n)->finish()).show();
    }
    private void fail(String note){if(stopped)return;stopped=true;ready=false;send.setEnabled(false);status.setText(note);handler.removeCallbacksAndMessages(null);}
    @Override protected void onDestroy(){stopped=true;handler.removeCallbacksAndMessages(null);if(web!=null){web.stopLoading();web.destroy();}super.onDestroy();}
}