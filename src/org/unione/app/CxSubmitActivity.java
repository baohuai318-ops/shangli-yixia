package org.unione.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import org.json.JSONObject;
import org.json.JSONArray;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.util.Base64;
import android.text.TextWatcher;
import android.text.Editable;
import java.util.*;
import java.util.function.Consumer;

/** User-confirmed native text, judgment, choice and blank submission of verified homework. */
public final class CxSubmitActivity extends Activity {
    private enum Stage { COURSE, LIST, OPENING, FORM, READY, UPLOADING, FILLING, SENDING, RECEIPT, STOPPED }
    private Stage stage=Stage.COURSE;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WebView web;private TextView status,prompt,draftStatus;private Button proceed,retry,clearDraft;
    private LinearLayout questionsPanel;private ScrollView review;
    private final List<AnswerField> fields=new ArrayList<>();
    private final List<View> questionCards=new ArrayList<>();
    private TextView questionPosition;
    private Button previousQuestion,nextQuestion;
    private int visibleQuestion;
    private final ArrayDeque<Formula> formulaQueue=new ArrayDeque<>();
    private final LinkedHashMap<String,String> keptDrafts=new LinkedHashMap<>();
    private String draftScope="",draftBinding="",draftForm="";
    private boolean draftDirty,buildingFields,draftCleared;
    private final Runnable saveDraftTask=()->flushDraft();
    private boolean allImagesReady,rendering,imagesFailed;private long formStarted;private String lastFormShape="";private int stableFormReads,captureRound;
    private Map<String,String> approvedAnswers=Map.of();
    private final Map<String,List<CxAttachmentUpload.Input>> selectedAttachments=new LinkedHashMap<>();
    private final Map<String,LinearLayout> attachmentRows=new LinkedHashMap<>();
    private final Map<String,Button> attachmentButtons=new LinkedHashMap<>(),cameraButtons=new LinkedHashMap<>();
    private static final int PICK_ATTACHMENT=721,PICK_PHOTO=722;
    private Uri pendingPhoto;private boolean processingPhoto;
    private String pickingQuestion="",approvedUploadJson="{}";
    private volatile boolean uploadCanceled;
    private Thread uploadThread;
    private long windowStart;
    private static final long FORM_WAIT=12000L,CAPTURE_WAIT=45000L;
    private record AnswerField(String id,String kind,EditText text,RadioGroup choices,int trueId,int falseId,
                               Map<String,CompoundButton> options,JSONArray choiceMeta,List<EditText> blanks,JSONArray blankIds){
        AnswerField(String id,String kind,EditText text,RadioGroup choices,int trueId,int falseId){
            this(id,kind,text,choices,trueId,falseId,Map.of(),null,List.of(),null);
        }
    }
    private static final Set<String> KINDS=Set.of("judge","text","single","multi","blank");
    private record Formula(String question,int index,ImageView image,TextView hint){}

    private String source,identity,title,writing,key,workId,termKey,courseId,classId,listHost="",listPath="",receiptUrl="",formHost="",formPath="",questionId="",nonce="";
    private long deadline;private int generation,receiptAttempts;private boolean busy,pending,dialogOpen,receiptCheckScheduled,statusOnly,listNotSubmitted,frameRequested,verifiedOpenForm;
    private Uri sourceUri;
    private boolean recovery,recoveryVerified,providerConfirmed,providerConfirmRequested,reviewOnly;
    private String reviewHost="",reviewState="",reviewStatus="";private int reviewLinks;
    private long submitClickedAt,providerConfirmedAt;private int postConfirmClear;private boolean formClaimed;
    private static final Set<String> ACTIVE_FORMS=new HashSet<>();
    private String param(Uri u,String... names){
        try{String found="";for(String n:names){List<String> values=u.getQueryParameters(n);if(values.size()>1)return "";if(values.size()==1){if(!found.isEmpty())return "";found=values.get(0);}}return found;}
        catch(Exception ignored){return "";}
    }
    private boolean official(Uri u){return u!=null&&CxWorkRefreshService.official(u)&&u.getFragment()==null;}
    private boolean course(Uri u){
        if(!official(u)||!CxWorkRefreshService.validAuthorizedOrigin(u))return false;
        if(CxWorkRefreshService.validLegacyOrigin(source)&&CxDirectWorkList.courseReadRedirect(source,u.toString()))return true;
        if(!Objects.equals(sourceUri.getHost(),u.getHost()))return false;
        if(sourceUri.equals(u))return true;
        if(CxWorkRefreshService.legacyRedirectMatches(source,u.toString()))return true;
        return CxWorkRefreshService.validCourse(u)&&courseId.equals(param(u,"courseid","courseId"))&&
                (classId.isEmpty()||classId.equals(param(u,"clazzid","clazzId","classId")));
    }
    private boolean list(Uri u){return official(u)&&!listHost.isBlank()&&"/mooc2/work/list".equals(listPath)&&listHost.equals(u.getHost())&&listPath.equals(u.getEncodedPath());}
    private boolean work(Uri u){
        if(!official(u)||u.getEncodedPath()==null||!Set.of("/mooc-ans/mooc2/work/task","/mooc-ans/mooc2/work/dowork").contains(u.getEncodedPath())||!workId.equals(param(u,"workId")))return false;
        String c=param(u,"courseid","courseId"),cl=param(u,"clazzid","clazzId","classId");
        return (c.isEmpty()||courseId.equals(c))&&(cl.isEmpty()||classId.isEmpty()||classId.equals(cl));
    }
    private boolean reviewWork(Uri u){
        if(!official(u)||reviewHost.isEmpty()||!reviewHost.equals(u.getHost())||!CxReviewScripts.allowedPath(u.getEncodedPath())||
           !workId.equals(param(u,"workId"))||!param(u,"workid").isEmpty())return false;
        String c=param(u,"courseid","courseId"),cl=param(u,"clazzid","clazzId","classId");
        return (c.isEmpty()||courseId.equals(c))&&(cl.isEmpty()||classId.isEmpty()||classId.equals(cl));
    }
    private boolean form(Uri u){return work(u)&&formHost.equals(u.getHost())&&formPath.equals(u.getEncodedPath());}
    private Uri current(){return Uri.parse(web==null||web.getUrl()==null?"":web.getUrl());}
    private boolean live(){return stage!=Stage.STOPPED&&!isFinishing()&&!isDestroyed();}
    private boolean openNow(){return termKey.equals(AcademicTerm.now().key())&&((windowStart==0||System.currentTimeMillis()>=windowStart)&&(deadline>System.currentTimeMillis()||deadline==0&&verifiedOpenForm));}
    private boolean journalAllowedAtStart(){
        String state=SubmissionJournal.state(this,key);return recovery?"PENDING".equals(state):state.isEmpty();
    }
    private boolean journalEditable(){
        String state=SubmissionJournal.state(this,key);return recovery?recoveryVerified&&"PENDING".equals(state):state.isEmpty();
    }
    private static boolean providerPrompt(String message){return "Submit?".equals(message)||"Submit？".equals(message);}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size,int color){TextView tv=new TextView(this);tv.setText(value);tv.setTextSize(size);tv.setTextColor(getColor(color));tv.setPadding(0,dp(7),0,dp(7));return tv;}

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        Intent i=getIntent();source=i.getStringExtra("listUrl");if(source==null||source.isBlank())source=i.getStringExtra("officialUrl");if(source==null||source.isBlank())source=i.getStringExtra("url");identity=i.getStringExtra("identity");title=i.getStringExtra("title");writing=i.getStringExtra("text");
        key=i.getStringExtra("submissionKey");termKey=i.getStringExtra("termKey");deadline=i.getLongExtra("deadlineMillis",0);reviewOnly=i.getBooleanExtra("reviewOnly",false);statusOnly=i.getBooleanExtra("statusOnly",false)&&!reviewOnly;recovery=i.getBooleanExtra("recovery",false)&&!statusOnly&&!reviewOnly;
        workId=CxSubmitScripts.numericId(identity);sourceUri=Uri.parse(source==null?"":source);courseId=param(sourceUri,"courseid","courseId");classId=param(sourceUri,"clazzid","clazzId","classId");
        ArrayList<String> pictures=i.getStringArrayListExtra("pictures");
        if(state!=null||source==null||!official(sourceUri)||!CxWorkRefreshService.validAuthorizedOrigin(sourceUri)||!courseId.matches("[0-9]+")||
                workId.isEmpty()||title==null||title.isBlank()||title.length()>300||!statusOnly&&writing!=null&&writing.length()>50000||
                key==null||!key.matches("CHAOXING-[0-9a-f]{64}")||!AssignmentActivity.key("CHAOXING",identity).equals(key)||
                termKey==null||!termKey.equals(AcademicTerm.now().key())||!statusOnly&&!reviewOnly&&(pictures!=null&&!pictures.isEmpty()||!journalAllowedAtStart())){
            Toast.makeText(this,"未满足学习通文字提交条件，请重新核实作业。",Toast.LENGTH_LONG).show();finish();return;
        }
        if(!statusOnly&&!reviewOnly){synchronized(ACTIVE_FORMS){if(!ACTIVE_FORMS.add(key)){Toast.makeText(this,"此作业已有一个作答页面。",Toast.LENGTH_LONG).show();finish();return;}formClaimed=true;}}
        if(writing==null)writing="";pending=statusOnly&&"PENDING".equals(SubmissionJournal.state(this,key));if(recovery)setResult(RESULT_CANCELED,new Intent().putExtra("pending",true));
        draftScope=CxNativeDrafts.scope(this);draftBinding=CxNativeDrafts.hash(termKey,courseId,classId,workId,key,title);
        if(draftScope.isBlank()){Toast.makeText(this,"本机草稿存储暂不可用，请重试。",Toast.LENGTH_LONG).show();finish();return;}
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(18),dp(12),dp(18),dp(12));root.setBackgroundColor(getColor(R.color.paper));
        AssignmentChrome.back(root,this::onBackPressed);
        root.addView(text(title,22,R.color.ink),-1,-2);
        int legacyLocalCount=i.getIntExtra("legacyLocalCount",0);
        if(!statusOnly&&!reviewOnly&&legacyLocalCount>0)root.addView(text("旧版的 "+Math.min(legacyLocalCount,10)+" 张本机草稿图片不会自动提交；请在对应题目重新选择附件。",12,R.color.muted),-1,-2);
        status=text("正在核对学习通作业入口…",15,R.color.muted);root.addView(status,-1,-2);
        review=new ScrollView(this);LinearLayout body=new LinearLayout(this);body.setOrientation(1);
        prompt=text("",15,R.color.ink);body.addView(prompt,-1,-2);
        LinearLayout draftTools=new LinearLayout(this);draftTools.setGravity(android.view.Gravity.CENTER_VERTICAL);
        draftStatus=text("本机草稿自动保存",12,R.color.muted);draftTools.addView(draftStatus,new LinearLayout.LayoutParams(0,-2,1));
        clearDraft=AssignmentChrome.icon(this,AssignmentChrome.Icon.TRASH,"清除本机逐题草稿",this::clearNativeDraft);
        clearDraft.setVisibility(View.GONE);draftTools.addView(clearDraft,dp(48),dp(48));body.addView(draftTools,-1,-2);
        if(statusOnly||reviewOnly)draftStatus.setVisibility(View.GONE);
        questionsPanel=new LinearLayout(this);questionsPanel.setOrientation(1);body.addView(questionsPanel,-1,-2);
        retry=AssignmentChrome.button(this);retry.setText("重新读取题目和公式图");retry.setVisibility(View.GONE);retry.setOnClickListener(v->retryForm());body.addView(retry,-1,-2);
        review.addView(body);root.addView(review,new LinearLayout.LayoutParams(-1,0,1));
        proceed=AssignmentChrome.button(this);proceed.setAllCaps(false);proceed.setText("确认正式提交");AssignmentChrome.styleButton(proceed,true);proceed.setEnabled(false);proceed.setOnClickListener(v->confirmNative());root.addView(proceed,-1,-2);if(statusOnly||reviewOnly)proceed.setVisibility(View.GONE);
        try{
            WebProfiles.prepare(false);
            web=new WebView(this);web.setAlpha(1f);web.setFocusable(false);web.setClickable(false);web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

            web.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY));
            WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);s.setCacheMode(WebSettings.LOAD_NO_CACHE);s.setUseWideViewPort(true);
            java.util.regex.Matcher chrome=java.util.regex.Pattern.compile("Chrome/[0-9.]+").matcher(s.getUserAgentString());
            if(chrome.find())s.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "+chrome.group()+" Safari/537.36");
            CookieManager.getInstance().setAcceptCookie(true);CookieManager.getInstance().setAcceptThirdPartyCookies(web,true);
            web.setWebChromeClient(new WebChromeClient(){
                @Override public boolean onJsConfirm(WebView view,String url,String message,JsResult result){
                    if(!live()||stage!=Stage.SENDING||!form(Uri.parse(url))||!providerPrompt(message)||providerConfirmRequested||providerConfirmed||!openNow()||!CxNativeDrafts.current(CxSubmitActivity.this,draftScope)||!"PENDING".equals(SubmissionJournal.state(CxSubmitActivity.this,key))){result.cancel();fail("学习通出现未知确认，未确认交付。");return true;}
                    dialogOpen=true;new AssignmentChrome.Dialog(CxSubmitActivity.this).setTitle("学习通确认").setMessage(message)
                        .setNegativeButton("取消",(d,n)->{dialogOpen=false;result.cancel();fail("已取消交付；请刷新作业核对。");})
                        .setPositiveButton("继续提交",(d,n)->{dialogOpen=false;if(!live()||stage!=Stage.SENDING||!form(current())||!openNow()||!CxNativeDrafts.current(CxSubmitActivity.this,draftScope)||!"PENDING".equals(SubmissionJournal.state(CxSubmitActivity.this,key))){result.cancel();fail("作答页或账号已变化，未确认交付。");return;}providerConfirmRequested=true;providerConfirmed=true;providerConfirmedAt=android.os.SystemClock.elapsedRealtime();result.confirm();scheduleReceipt(1800);})
                        .setOnCancelListener(d->{dialogOpen=false;result.cancel();fail("已取消交付；请刷新作业核对。");}).show();return true;
                }
                @Override public boolean onJsAlert(WebView view,String url,String message,JsResult result){
                    if(!live()||stage!=Stage.SENDING||!providerConfirmed||!official(Uri.parse(url))||message==null||message.isBlank()||message.length()>300){result.cancel();fail("出现未识别的学习通提示。");return true;}
                    dialogOpen=true;new AssignmentChrome.Dialog(CxSubmitActivity.this).setTitle("学习通提示").setMessage(message)
                        .setPositiveButton("核对提交状态",(d,n)->{dialogOpen=false;result.confirm();scheduleReceipt(300);})
                        .setOnCancelListener(d->{dialogOpen=false;result.cancel();fail("未确认交付，请刷新作业。");}).show();return true;
                }
                @Override public void onPermissionRequest(PermissionRequest req){req.deny();}
            });
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                    if(v==web){
                        web=null;generation++;busy=false;WebRendererRecovery.dispose(v);
                        fail(pending||providerConfirmRequested?"学习通页面中断，提交状态待核对，请勿重复提交。":"学习通页面暂时中断，请重新打开作业。");
                    }else WebRendererRecovery.dispose(v);
                    return true;
                }
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                    if(!r.isForMainFrame())return false;
                    Uri u=r.getUrl();
                    if(official(u)){
                        if(stage==Stage.COURSE&&(course(u)||list(u))||
                           stage==Stage.LIST&&list(u)||stage==Stage.OPENING&&(list(u)||work(u)||reviewOnly&&reviewWork(u))||
                           stage==Stage.FORM&&work(u)||stage==Stage.READY&&form(u)||stage==Stage.UPLOADING&&form(u)||
                           stage==Stage.FILLING&&form(u)||
                           stage==Stage.SENDING&&(work(u)||list(u)||course(u))||
                           stage==Stage.RECEIPT&&list(u))return false;
                        if(stage==Stage.SENDING&&providerConfirmRequested){
                            String nextPath=u.getEncodedPath()==null?"":u.getEncodedPath().toLowerCase(Locale.ROOT);
                            if(nextPath.matches(".*(?:verify|captcha|verification|auth|login).*")){fail("学习通要求额外认证或验证，请在官方渠道检查提交状态。");return true;}
                            // Provider may return a different result page after a
                            // confirmed click. Do not follow it; only our exact
                            // previously observed list can supply a receipt.
                            if(providerConfirmed)scheduleReceipt(800);
                            return true;
                        }
                    }
                    fail("学习通授权页面已变化，请重新同步后再试。");return true;
                }
                @Override public void onPageFinished(WebView v,String url){if(live()){busy=false;generation++;step();}}
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())fail("学习通页面读取失败。");}
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame())fail("学习通返回错误。");}
            });
            FrameLayout overlay=new FrameLayout(this);overlay.addView(web,new FrameLayout.LayoutParams(-1,-1));overlay.addView(root,new FrameLayout.LayoutParams(-1,-1));Chrome.install(this,overlay);web.loadUrl(source);handler.postDelayed(this::step,400);
            handler.postDelayed(()->{if(live()&&stage!=Stage.READY&&stage!=Stage.FORM&&(!pending||statusOnly))fail(reviewOnly?"作业详情暂未完整读取，请稍后重试。":statusOnly?"未能确认学习通作业列表状态。":"未能验证学习通作业表单，未提交。");},45000);
        }catch(Exception e){fail("无法打开学习通授权页面。");}
    }

    private void eval(String script,Consumer<JSONObject> result){
        if(!live()||busy||web==null)return;busy=true;int token=generation;
        web.evaluateJavascript(script,value->{
            if(!live()||token!=generation)return;busy=false;
            try{result.accept(new JSONObject(value));}catch(Exception e){later();}
        });
    }
    private void later(){if(live())handler.postDelayed(this::step,350);}
    private void step(){
        if(!live()||busy||web==null||dialogOpen)return;
        Uri u=current();if(u.getHost()==null){later();return;}
        if(!official(u)){fail("学习通需要重新登录，未确认交付。");return;}
        if(stage==Stage.COURSE){
            if(list(u)){stage=Stage.LIST;step();return;}
            if(!course(u)){fail("未到达已核验课程。");return;}
            if(!CxWorkRefreshService.validCourse(u)||frameRequested){later();return;}
            eval(CxWorkRefreshService.courseStepScript(),o->{
                String state=o.optString("state");
                if("blocked".equals(state)){fail("未能确认唯一作业入口。");return;}
                if("frame".equals(state)){
                    listHost=o.optString("host");listPath=o.optString("path");
                    Uri frame=Uri.parse("https://"+listHost+listPath);
                    if(!official(frame)||!"/mooc2/work/list".equals(listPath)||!listHost.equals(frame.getHost())||!listPath.equals(frame.getEncodedPath())||CxWorkRefreshService.validCourse(frame)){fail("课程作业来源未核验。");return;}
                    // Existing helper only follows the currently visible same-page frame.
                    if(!live()||web==null)return;
                    frameRequested=true; web.evaluateJavascript(CxWorkRefreshService.openFrameScript(listHost,listPath),opened->{if(live()){if(!"true".equals(opened))frameRequested=false;later();}});return;
                }
                later();
            });return;
        }
        if(stage==Stage.LIST||stage==Stage.RECEIPT){
            if(!list(u)){later();return;}
            eval(CxSubmitScripts.status(title,identity,listHost,listPath),o->{
                String state=o.optString("state");
                if(stage==Stage.RECEIPT||statusOnly){
                    if("submitted".equals(state)){
                        if(!CxNativeDrafts.current(this,draftScope)){fail("账号已变化，请重新核对提交状态。");return;}
                        if(!SubmissionJournal.put(this,key,"VERIFIED")){fail("学习通已返回状态，但本地回执无法保存。");return;}
                        draftCleared=true;draftDirty=false;keptDrafts.clear();CxNativeDrafts.clearWork(this,draftScope,key);
                        stage=Stage.STOPPED;pending=false;handler.removeCallbacksAndMessages(null);status.setText("学习通已确认提交");proceed.setEnabled(false);
                        setResult(RESULT_OK,new Intent().putExtra("submitted",true).putExtra("status",o.optString("status")));
                        DetailMotion.confirmed(this,!statusOnly&&!recovery);return;
                    }
                    if(statusOnly&&"draft".equals(state)){fail("学习通当前显示已暂存草稿，尚未正式提交。");return;}
                    if(statusOnly&&"not-submitted".equals(state)){fail("学习通当前显示未提交，可能仍有自动保存的草稿；不会重复写入。");return;}
                    if(statusOnly&&o.optBoolean("matched")){fail("学习通显示的提交状态暂不能确认。");return;}
                    if("not-submitted".equals(state)&&receiptAttempts++<2){handler.postDelayed(()->{if(live()){generation++;busy=false;web.loadUrl(receiptUrl);}},800);return;}
                    if("not-submitted".equals(state)){fail("学习通未确认提交，请检查这一份作业，勿重复交付。");return;}
                    later();return;
                }
                if(reviewOnly){
                    if(!o.optBoolean("matched")){later();return;}
                    Uri route=Uri.parse(o.optString("route"));
                    if(!work(route)||!CxNativeDrafts.current(this,draftScope)){fail("未能核对本人的作业详情入口。");return;}
                    reviewHost=route.getHost();reviewState=state;reviewStatus=o.optString("status");receiptUrl=u.toString();stage=Stage.OPENING;
                    web.loadUrl(route.toString());later();return;
                }
                if("draft".equals(state)){fail("学习通显示已暂存草稿，尚未正式提交。为避免覆盖已有作答，请查看官方草稿详情。");return;}
                if("submitted".equals(state)){if(CxNativeDrafts.current(this,draftScope))CxNativeDrafts.clearWork(this,draftScope,key);draftCleared=true;fail("学习通已显示提交，不会覆盖已有作业。");return;}
                if(!o.optBoolean("matched")){later();return;}
                listNotSubmitted="not-submitted".equals(state);observeDeadline(o.optString("deadline"));
                receiptUrl=u.toString();stage=Stage.OPENING;
                Uri route=Uri.parse(o.optString("route"));
                if(!listNotSubmitted||!work(route)){fail("\u65e0\u6cd5\u6838\u5bf9\u4f5c\u4e1a\u5165\u53e3\u3002");return;}
                web.loadUrl(route.toString());later();
            });return;
        }
        if(stage==Stage.OPENING){
            if(list(u)){later();return;}
            if(reviewOnly){
                if(!reviewWork(u)||!CxNativeDrafts.current(this,draftScope)){fail("作业详情来源或账号已变化。");return;}
                eval(CxReviewScripts.inspect(title,identity,u.getHost(),u.getEncodedPath(),reviewState,reviewStatus),o->{
                    if(!live()||stage!=Stage.OPENING)return;
                    String found=o.optString("state");
                    if("ready".equals(found)){showReview(o);return;}
                    if("link".equals(found)){
                        Uri next=Uri.parse(o.optString("url"));
                        if(!reviewWork(next)||reviewLinks++>=3){fail("作业详情链接未能核对。");return;}
                        generation++;web.loadUrl(next.toString());later();return;
                    }
                    if("blocked".equals(found)||"too-many".equals(found)){fail("官方详情无法完整核验，请稍后重试。");return;}
                    later();
                });return;
            }
            if(!work(u)){fail("未能核对作业身份。");return;}
            if(!"/mooc-ans/mooc2/work/dowork".equals(u.getEncodedPath())){later();return;} formHost=u.getHost();formPath=u.getEncodedPath();stage=Stage.FORM;resetFormWait();
        }
        if(stage==Stage.FORM){
            if(!form(u)){fail("作业表单来源已改变。");return;}
            if(formStarted==0)resetFormWait();
            eval(CxSubmitScripts.inspect(title,identity,formHost,formPath),o->{
                if(stage!=Stage.FORM)return;
                String state=o.optString("state"),reason=o.optString("reason");
                long age=android.os.SystemClock.elapsedRealtime()-formStarted;
                if("blocked".equals(state)){
                    if(transientFormReason(reason)){
                        stableFormReads=0;lastFormShape="";
                        if(age<FORM_WAIT){status.setText("正在等待学习通完整作答页…");handler.postDelayed(this::step,450);return;}
                        showFormProblem(reason);return;
                    }
                    fail(formReason(reason));return;
                }
                if("ready".equals(state)||"review".equals(state)){
                    JSONArray questions=o.optJSONArray("questions");
                    if(questions==null||questions.length()==0||questions.length()>40){if(age<FORM_WAIT){later();return;}showFormProblem("question-count-mismatch");return;}
                    String shape=stableShape(o,questions);
                    if(shape.equals(lastFormShape))stableFormReads++;else{lastFormShape=shape;stableFormReads=1;}
                    if(stableFormReads<2){if(age<FORM_WAIT){handler.postDelayed(this::step,450);return;}showFormProblem("unstable-form");return;}
                    // A complete stable review with missing pixels gets time to
                    // finish loading. After the deadline we may show the real
                    // questions but keep the write action disabled.
                    if("review".equals(state)&&age<FORM_WAIT){handler.postDelayed(this::step,650);return;}
                    observeDeadline(o.optString("deadline"));
                    if(!observeWindow(o.optString("start"),o.optString("end"))){fail("学习通公布的作答时间范围未能核验。");return;}
                    verifiedOpenForm="ready".equals(state);recoveryVerified=recovery&&listNotSubmitted&&"PENDING".equals(SubmissionJournal.state(this,key));stage=Stage.READY;showQuestions(questions);return;
                }
                if(age>=FORM_WAIT){showFormProblem("document-loading");return;}
                later();
            });return;
        }
        if(stage==Stage.UPLOADING){fail("上传期间作答页发生变化，未确认交付。");return;}
        if(stage==Stage.FILLING){fail("表单发生变化；请核对状态，勿重复提交。");return;}
        if(stage==Stage.SENDING){
            if(list(u)){if(receiptUrl.isBlank()||!Uri.parse(receiptUrl).equals(u)){if(providerConfirmed){readReceipt();return;}fail("学习通返回了无法核对的作业列表，请检查状态。");return;}stage=Stage.RECEIPT;generation++;busy=false;step();return;}
            if(!form(u)){if(providerConfirmed){scheduleReceipt(1200);return;}fail("尚未确认学习通提交弹窗，请先核对状态。");return;}
            if(providerConfirmed){scheduleReceipt(1800);return;}
            if(!providerConfirmRequested)pollProviderModal();
        }
    }

    private void showReview(JSONObject data){
        if(!live()||!reviewOnly||!reviewWork(current())||!CxNativeDrafts.current(this,draftScope)){fail("账号或作业已变化，未读取详情。");return;}
        stage=Stage.READY;handler.removeCallbacksAndMessages(null);questionsPanel.removeAllViews();questionCards.clear();proceed.setVisibility(View.GONE);
        String label=reviewStatus.isBlank()?"状态未核验":reviewStatus;
        status.setText("学习通作业 · "+label);prompt.setText("官方详情（仅查看）");
        if(data.optBoolean("draft"))questionsPanel.addView(text("学习通显示已有暂存草稿，尚未正式提交。",14,R.color.accent),-1,-2);
        else if(!"submitted".equals(reviewState)&&data.optBoolean("existing"))questionsPanel.addView(text("作答页显示已有内容；不代表已正式提交。",14,R.color.accent),-1,-2);
        String score=data.optString("score");if(!score.isBlank())questionsPanel.addView(text("作业得分 "+score,22,R.color.accent),-1,-2);
        else if("submitted".equals(reviewState))questionsPanel.addView(text(data.optBoolean("scoreAmbiguous")?"本页得分存在歧义，未确认总分。":"本页未读取到官方总分。",14,R.color.muted),-1,-2);
        String feedback=data.optString("feedback");if(!feedback.isBlank()){TextView comment=text("教师评语：\n"+feedback,16,R.color.ink);comment.setTextIsSelectable(true);questionsPanel.addView(comment,-1,-2);}
        JSONArray questions=data.optJSONArray("questions");
        if(questions!=null&&questions.length()>0)beginQuestionNavigation();
        for(int i=0;questions!=null&&i<questions.length();i++){
            JSONObject q=questions.optJSONObject(i);if(q==null)continue;
            LinearLayout card=new LinearLayout(this);card.setOrientation(1);AssignmentChrome.card(card);
            card.addView(text((i+1)+" · "+q.optString("kind"),17,R.color.accent),-1,-2);
            String stem=q.optString("prompt");if(!stem.isBlank()){TextView tv=text(stem,15,R.color.ink);tv.setTextIsSelectable(true);card.addView(tv,-1,-2);addCopyPrompt(card,stem,q.optJSONArray("options"));}
            JSONArray choices=q.optJSONArray("options");for(int j=0;choices!=null&&j<choices.length();j++){JSONObject c=choices.optJSONObject(j);if(c!=null)card.addView(text(c.optString("letter")+". "+c.optString("text"),14,R.color.ink),-1,-2);}
            if(q.optInt("images")>0)card.addView(text("官方题干含 "+q.optInt("images")+" 张图片；本次只读文本未包含图片。",12,R.color.muted),-1,-2);
            String answer=q.optString("myAnswer");if(!answer.isBlank()){TextView tv=text("我的作答：\n"+answer,14,R.color.ink);tv.setTextIsSelectable(true);card.addView(tv,-1,-2);}
            String earned=q.optString("score");if(!earned.isBlank())card.addView(text("本题得分 "+earned,14,R.color.accent),-1,-2);
            String comment=q.optString("feedback");if(!comment.isBlank()){TextView tv=text("教师批语：\n"+comment,14,R.color.ink);tv.setTextIsSelectable(true);card.addView(tv,-1,-2);}
            questionsPanel.addView(card,-1,-2);questionCards.add(card);
        }
        finishQuestionNavigation();
        if(data.optBoolean("limited")){
            int count=data.optInt("totalQuestions"),loaded=questions==null?0:questions.length();
            questionsPanel.addView(text(count>0?"已读取 "+loaded+" / "+count+" 题；尚有题目未完整核验。":"部分题目结构未能核验，仅展示已读取内容。",13,R.color.muted),-1,-2);
        }
        if(data.optBoolean("explicitAction"))questionsPanel.addView(text("官方页面显示撤回或重交入口，但学习通撤回接口尚未验证；本页不会编辑或撤回任何已交作业。",13,R.color.muted),-1,-2);
    }
    private void resetFormWait(){
        formStarted=android.os.SystemClock.elapsedRealtime();lastFormShape="";stableFormReads=0;
        final long start=formStarted;
        handler.postDelayed(()->{
            if(live()&&stage==Stage.FORM&&formStarted==start){
                // Also handles a stuck WebView Javascript callback.
                busy=false;generation++;showFormProblem("document-loading");
            }
        },FORM_WAIT+1500);
    }
    static boolean transientFormReason(String reason){
        return Set.of("title-unverified","document-loading","question-count-mismatch","question-type-loading",
                "missing-question-text","missing-or-ambiguous-editor","ambiguous-editor","ambiguous-judgment",
                "missing-or-ambiguous-submit","editor-state-unverified","ambiguous-deadline","question-identity","unstable-form","ambiguous-choice","ambiguous-blanks").contains(reason);
    }
    private static String formReason(String why){
        return switch(why){
            case "existing-response" -> "学习通中检测到已有作答。为了避免覆盖，请先检查原作答。";
            case "unsupported-question" -> "本页出现未识别的题型标记，暂不能确认完整作答。";
            case "unsupported-judgment","unsupported-choice" -> "本页选项结构或内容尚未完整识别，暂不能确认作答。";
            case "submission-closed" -> "学习通显示作答已截止，无法提交。";
            case "untrusted-route","work-identity","untrusted-form" -> "没有核对到原作业的官方作答表单。";
            case "deadline-invalid","ambiguous-deadline" -> "学校公布的作答时间无法核对，暂不提交。";
            case "attachment-invalid","attachment-unsupported" -> "附件信息或学习通富文本作答框未能核对，暂不提交。";
            case "too-many-questions","too-many-images" -> "题目或公式图超出本次支持范围，暂不提交。";
            case "judgment-disabled","choice-disabled" -> "学习通题目选项不可用，请重新核对作答状态。";
            case "document-loading","unstable-form","question-count-mismatch","question-type-loading" -> "学习通题目尚未完整加载，请重新读取。";
            case "missing-question-text","title-unverified","question-identity" -> "题目或作业名称尚未完整核对，请重新读取。";
            case "missing-or-ambiguous-editor","ambiguous-editor","editor-state-unverified","ambiguous-judgment","ambiguous-choice","ambiguous-blanks","missing-or-ambiguous-submit" -> "作答框、选项或提交按钮尚未就绪，请重新读取。";
            default -> "学习通作答表单未能核验，请重新同步作业。";
        };
    }
    private static String stableShape(JSONObject info,JSONArray questions){
        StringBuilder b=new StringBuilder(info.optString("deadline")).append('|').append(info.optString("start")).append('|').append(info.optString("end"));
        for(int i=0;i<questions.length();i++){
            JSONObject q=questions.optJSONObject(i);if(q==null)return "invalid";
            b.append('\n').append(q.optString("id")).append('|').append(q.optString("kind")).append('|').append(q.optString("editor")).append('|').append(q.optString("prompt")).append('|').append(q.optJSONArray("choices")).append('|').append(q.optJSONArray("blankIds")).append('|').append(q.optBoolean("attachmentCapable"));
            JSONArray images=q.optJSONArray("images");if(images!=null)for(int j=0;j<images.length();j++){
                JSONObject img=images.optJSONObject(j);if(img==null)return "invalid";
                b.append('|').append(img.optInt("index",-1)).append(':').append(img.optBoolean("loaded"));
            }
        }
        return b.toString();
    }
    private void showFormProblem(String reason){
        if(!live())return;
        stage=Stage.READY;verifiedOpenForm=false;rendering=false;allImagesReady=false;imagesFailed=true;
        busy=false;generation++;status.setText(formReason(reason));proceed.setEnabled(false);retry.setVisibility(View.VISIBLE);
    }
    private void observeDeadline(String raw){try{if(raw!=null&&raw.matches("20[0-9]{2}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}")){long found=java.time.LocalDateTime.parse(raw,java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT)).atZone(AcademicTerm.SHANGHAI).toInstant().toEpochMilli();if(deadline<=0||found<deadline)deadline=found;}}catch(Exception ignored){}}

    private boolean observeWindow(String start,String end){
        if(start.isBlank()&&end.isBlank())return true;
        if(!start.matches("[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}")||!end.matches("[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}"))return false;
        try{
            AcademicTerm term=AcademicTerm.now();
            long a=termTime(term,start),b=termTime(term,end);
            if(a>=b)return false;
            windowStart=a;if(deadline<=0||b<deadline)deadline=b;
            return true;
        }catch(Exception ignored){return false;}
    }
    static long termTime(AcademicTerm term,String value){
        int month=Integer.parseInt(value.substring(0,2)),year=month>=9?term.year():term.year()+1;
        java.time.LocalDateTime t=java.time.LocalDateTime.parse(year+"-"+value,
                java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT));
        if(!AcademicTerm.at(t.toLocalDate()).equals(term))throw new IllegalArgumentException("outside semester");
        return t.atZone(AcademicTerm.SHANGHAI).toInstant().toEpochMilli();
    }
    private void showQuestions(JSONArray data){
        if(!CxNativeDrafts.current(this,draftScope)){fail("账号已变化，请重新打开作业。");return;}
        String shape=draftShape(data);
        if(shape.isBlank()){fail("题目身份不完整，无法保存本机草稿。");return;}
        if(!shape.equals(draftForm)){keptDrafts.clear();discardSelectedPhotos();selectedAttachments.clear();draftForm=shape;}
        CxNativeDrafts.Loaded stored=CxNativeDrafts.load(this,draftScope,key,draftBinding,draftForm);
        boolean priorSaved=stored.exists();
        if(keptDrafts.isEmpty()&&priorSaved)keptDrafts.putAll(stored.values());
        buildingFields=true;draftDirty=false;
        draftStatus.setText(priorSaved&&!keptDrafts.isEmpty()?"已恢复本机逐题草稿":"本机草稿自动保存");
        clearDraft.setVisibility(View.VISIBLE);
        rendering=true;allImagesReady=false;imagesFailed=false;fields.clear();formulaQueue.clear();attachmentRows.clear();attachmentButtons.clear();cameraButtons.clear();questionsPanel.removeAllViews();questionCards.clear();
        final int round=++captureRound;
        handler.postDelayed(()->{
            if(live()&&stage==Stage.READY&&rendering&&round==captureRound){
                rendering=false;allImagesReady=false;imagesFailed=true;formulaQueue.clear();busy=false;generation++;
                status.setText("公式图读取超时，请重新读取后再提交。");retry.setVisibility(View.VISIBLE);proceed.setEnabled(false);
            }
        },CAPTURE_WAIT);
        prompt.setText("逐题填写并核对（共 "+data.length()+" 题）");retry.setVisibility(View.GONE);proceed.setEnabled(false);
        beginQuestionNavigation();
        Set<String> seen=new HashSet<>();
        for(int n=0;n<data.length();n++){
            JSONObject q=data.optJSONObject(n);if(q==null){fail("题目资料不完整。");return;}
            String id=q.optString("id"),kind=q.optString("kind");
            if(!id.matches("[0-9]{1,24}")||!seen.add(id)||!KINDS.contains(kind)){fail("题目身份不完整。");return;}
            LinearLayout card=new LinearLayout(this);card.setOrientation(1);AssignmentChrome.card(card);
            card.addView(text((n+1)+" · "+switch(kind){case "judge"->"判断题";case "single"->"单选题";case "multi"->"多选题";case "blank"->"填空题";default->"简答题";},17,R.color.accent),-1,-2);
            String stem=q.optString("prompt");if(!stem.isBlank()){TextView stemView=text(stem,15,R.color.ink);stemView.setTextIsSelectable(true);card.addView(stemView,-1,-2);addCopyPrompt(card,stem,q.optJSONArray("choices"));}
            JSONArray images=q.optJSONArray("images");
            for(int j=0;images!=null&&j<images.length();j++){
                JSONObject img=images.optJSONObject(j);if(img==null){imagesFailed=true;continue;}
                TextView hint=text("公式图加载中…",13,R.color.muted);card.addView(hint,-1,-2);
                ImageView preview=new ImageView(this);preview.setAdjustViewBounds(true);preview.setContentDescription("第 "+(n+1)+" 题公式图 "+(j+1));card.addView(preview,-1,-2);
                if(!img.optBoolean("loaded")){hint.setText("公式图未加载，请重新读取。");imagesFailed=true;continue;}
                String pixels=img.optString("data");
                Bitmap bitmap=decodeImage(pixels);
                if(bitmap!=null&&nonblank(bitmap)){preview.setImageBitmap(bitmap);hint.setVisibility(View.GONE);}
                else{if(bitmap!=null)bitmap.recycle();formulaQueue.add(new Formula(id,img.optInt("index",-1),preview,hint));}
            }
            String retained=keptDrafts.getOrDefault(id,"");
            if("judge".equals(kind)){
                RadioGroup options=new RadioGroup(this);options.setOrientation(RadioGroup.VERTICAL);
                RadioButton yes=new RadioButton(this);AssignmentChrome.option(yes);yes.setId(View.generateViewId());yes.setText("A · TRUE（正确）");
                RadioButton no=new RadioButton(this);AssignmentChrome.option(no);no.setId(View.generateViewId());no.setText("B · FALSE（错误）");
                options.addView(yes);options.addView(no);card.addView(options,-1,-2);
                AnswerField f=new AnswerField(id,kind,null,options,yes.getId(),no.getId());fields.add(f);
                if("TRUE".equals(retained))options.check(yes.getId());else if("FALSE".equals(retained))options.check(no.getId());
                options.setOnCheckedChangeListener((g,chosen)->{localChanged();refreshReady();});
            }else if("single".equals(kind)||"multi".equals(kind)){
                JSONArray choices=q.optJSONArray("choices");
                if(choices==null||choices.length()<2||choices.length()>10){fail("选项未能核对，请重新读取。");return;}
                RadioGroup single="single".equals(kind)?new RadioGroup(this):null;
                LinearLayout options=single!=null?single:new LinearLayout(this);options.setOrientation(1);
                LinkedHashMap<String,CompoundButton> entries=new LinkedHashMap<>();
                JSONArray meta=new JSONArray();
                for(int z=0;z<choices.length();z++){
                    JSONObject option=choices.optJSONObject(z);String letter=option==null?"":option.optString("letter"),label=option==null?"":option.optString("text");
                    if(!letter.equals(String.valueOf((char)('A'+z)))||label.isBlank()||label.length()>4000){fail("选项身份未能核对。");return;}
                    try{meta.put(new JSONObject().put("letter",letter).put("text",label));}catch(Exception e){fail("选项格式无效。");return;}
                    CompoundButton b=single!=null?new RadioButton(this):new CheckBox(this);AssignmentChrome.option(b);b.setId(View.generateViewId());b.setText(letter+" · "+label);
                    options.addView(b,-1,-2);entries.put(letter,b);
                }
                card.addView(options,-1,-2);
                AnswerField f=new AnswerField(id,kind,null,single,0,0,entries,meta,List.of(),null);fields.add(f);
                if(!retained.isEmpty())try{
                    JSONObject saved=new JSONObject(retained);String selected=saved.optString("selected");
                    if(meta.toString().equals(saved.optJSONArray("choices").toString()))for(var e:entries.entrySet())if(selected.contains(e.getKey()))e.getValue().setChecked(true);
                }catch(Exception ignored){}
                for(CompoundButton b:entries.values())b.setOnCheckedChangeListener((view,checked)->{localChanged();refreshReady();});
            }else if("blank".equals(kind)){
                JSONArray ids=q.optJSONArray("blankIds");
                if(ids==null||ids.length()<1||ids.length()>20){fail("填空框未能核对。");return;}
                List<EditText> editors=new ArrayList<>();Set<String> names=new HashSet<>();JSONArray savedValues=null;
                if(!retained.isEmpty())try{JSONObject saved=new JSONObject(retained);if(ids.toString().equals(saved.optJSONArray("ids").toString()))savedValues=saved.optJSONArray("values");}catch(Exception ignored){}
                for(int z=0;z<ids.length();z++){
                    String name=ids.optString(z);if(!name.matches("(?i)answer"+id+"(?:[_-][0-9]{1,2})?")||!names.add(name)){fail("填空框身份未能核对。");return;}
                    EditText editor=new EditText(this);AssignmentChrome.editor(editor);editor.setSingleLine(true);editor.setHint("第 "+(z+1)+" 空");
                    if(savedValues!=null)editor.setText(savedValues.optString(z));else if(!priorSaved&&data.length()==1&&ids.length()==1&&!writing.isBlank())editor.setText(writing);
                    card.addView(editor,-1,-2);editors.add(editor);
                    editor.addTextChangedListener(watcher());
                }
                fields.add(new AnswerField(id,kind,null,null,0,0,Map.of(),null,editors,ids));
            }else{
                EditText editor=new EditText(this);AssignmentChrome.editor(editor);editor.setGravity(android.view.Gravity.TOP|android.view.Gravity.START);
                editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                editor.setMinLines(3);editor.setHint("填写本题完整答案");
                if(!retained.isEmpty())editor.setText(retained);else if(!priorSaved&&data.length()==1&&!writing.isBlank())editor.setText(writing);
                card.addView(editor,-1,-2);fields.add(new AnswerField(id,kind,editor,null,0,0));
                editor.addTextChangedListener(watcher());
                if(q.optBoolean("attachmentCapable")){
                    if(!recovery&&CxAttachmentUpload.sessionMatches(current().toString())){
                        LinearLayout rows=new LinearLayout(this);rows.setOrientation(1);card.addView(rows,-1,-2);attachmentRows.put(id,rows);
                        LinearLayout tools=new LinearLayout(this);tools.setGravity(android.view.Gravity.CENTER_VERTICAL);card.addView(tools,-1,-2);
                        Button pick=AssignmentChrome.icon(this,AssignmentChrome.Icon.FILE,"添加附件（图片 / 文件）",()->pickAttachment(id));tools.addView(pick,dp(48),dp(48));attachmentButtons.put(id,pick);
                        Button camera=AssignmentChrome.icon(this,AssignmentChrome.Icon.CAMERA,"拍照添加",()->takePhoto(id));tools.addView(camera,dp(48),dp(48));cameraButtons.put(id,camera);
                        renderAttachments(id);
                    }else{
                        discardQuestionPhotos(id);selectedAttachments.remove(id);card.addView(text(recovery?"上次交付待核对，为防止重复上传，恢复作答时不启用附件。":"附件需要已授权的学习通网盘会话；当前仅支持文字。",12,R.color.muted),-1,-2);
                    }
                }else{discardQuestionPhotos(id);selectedAttachments.remove(id);}
            }
            questionsPanel.addView(card,-1,-2);questionCards.add(card);
        }
        finishQuestionNavigation();buildingFields=false;captureNext();
    }
    private void beginQuestionNavigation(){
        LinearLayout nav=new LinearLayout(this);nav.setGravity(android.view.Gravity.CENTER_VERTICAL);
        previousQuestion=AssignmentChrome.button(this);previousQuestion.setText("上一题");previousQuestion.setOnClickListener(v->chooseQuestion(visibleQuestion-1));
        nextQuestion=AssignmentChrome.button(this);nextQuestion.setText("下一题");nextQuestion.setOnClickListener(v->chooseQuestion(visibleQuestion+1));
        Button answerCard=AssignmentChrome.button(this);answerCard.setText("答题卡");answerCard.setOnClickListener(v->openAnswerCard());
        nav.addView(previousQuestion,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams middle=new LinearLayout.LayoutParams(0,-2,1);middle.setMargins(dp(6),0,dp(6),0);nav.addView(answerCard,middle);nav.addView(nextQuestion,new LinearLayout.LayoutParams(0,-2,1));
        questionPosition=text("",13,R.color.muted);questionPosition.setGravity(android.view.Gravity.CENTER);
        questionsPanel.addView(nav,-1,-2);questionsPanel.addView(questionPosition,-1,-2);
    }
    private void finishQuestionNavigation(){
        if(!questionCards.isEmpty())chooseQuestion(0);
    }
    private void chooseQuestion(int index){
        if(index<0||index>=questionCards.size())return;
        visibleQuestion=index;
        for(int i=0;i<questionCards.size();i++)questionCards.get(i).setVisibility(i==index?View.VISIBLE:View.GONE);
        if(questionPosition!=null)questionPosition.setText("第 "+(index+1)+" / "+questionCards.size()+" 题");
        previousQuestion.setEnabled(index>0);nextQuestion.setEnabled(index<questionCards.size()-1);
        if(review!=null)review.post(()->review.scrollTo(0,0));
    }
    private void openAnswerCard(){
        if(questionCards.isEmpty())return;
        String[] labels=new String[questionCards.size()];
        Map<String,String> drafted=reviewOnly?Map.of():collect(false);
        for(int i=0;i<labels.length;i++){
            String indicator="";
            if(!reviewOnly&&i<fields.size()){
                AnswerField f=fields.get(i);
                boolean complete;
                if("blank".equals(f.kind()))complete=f.blanks().stream().allMatch(e->!e.getText().toString().isBlank());
                else complete=drafted!=null&&drafted.containsKey(f.id())||!selectedAttachments.getOrDefault(f.id(),List.of()).isEmpty();
                indicator=complete?" · 已作答":" · 未作答";
            }
            labels[i]="第 "+(i+1)+" 题"+indicator;
        }
        new AssignmentChrome.Dialog(this).setTitle("答题卡").setSingleChoiceItems(labels,visibleQuestion,(dialog,index)->{dialog.dismiss();chooseQuestion(index);}).setNegativeButton("取消",null).show();
    }
    private void addCopyPrompt(LinearLayout card,String stem,JSONArray choices){
        Button copy=AssignmentChrome.icon(this,AssignmentChrome.Icon.COPY,"复制题干文字",()->{
            StringBuilder plain=new StringBuilder(stem);
            for(int i=0;choices!=null&&i<choices.length();i++){JSONObject c=choices.optJSONObject(i);if(c!=null&&!c.optString("text").isBlank())plain.append("\n").append(c.optString("letter")).append(". ").append(c.optString("text"));}
            ClipboardManager clip=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clip!=null){clip.setPrimaryClip(ClipData.newPlainText("作业题干",plain.toString()));Toast.makeText(this,"已复制文字（不包含公式图片）",Toast.LENGTH_SHORT).show();}
        });card.addView(copy,dp(48),dp(48));
    }
    private int attachmentCount(){int n=0;for(List<CxAttachmentUpload.Input> files:selectedAttachments.values())n+=files.size();return n;}
    private void pickAttachment(String question){
        if(!live()||stage!=Stage.READY||pending||recovery||processingPhoto||!journalEditable()||!form(current())||!attachmentRows.containsKey(question))return;
        if(attachmentCount()>=CxAttachmentPolicy.MAX_FILES){Toast.makeText(this,"每份作业最多选择 3 个附件（每个 ≤5MB）",Toast.LENGTH_SHORT).show();return;}
        pickingQuestion=question;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/jpeg","image/png","image/webp","application/pdf","application/msword","application/vnd.openxmlformats-officedocument.wordprocessingml.document","application/vnd.ms-powerpoint","application/vnd.openxmlformats-officedocument.presentationml.presentation","application/vnd.ms-excel","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","text/plain"});
        try{startActivityForResult(intent,PICK_ATTACHMENT);}catch(Exception e){pickingQuestion="";Toast.makeText(this,"设备文件选择器不可用。",Toast.LENGTH_SHORT).show();}
    }
    private void takePhoto(String question){
        if(!live()||stage!=Stage.READY||pending||recovery||processingPhoto||!journalEditable()||!form(current())||!attachmentRows.containsKey(question)||pendingPhoto!=null)return;
        if(attachmentCount()>=CxAttachmentPolicy.MAX_FILES){Toast.makeText(this,"每份作业最多选择 3 个附件",Toast.LENGTH_SHORT).show();return;}
        try{
            Uri uri=CxPhotoProvider.create(this);pendingPhoto=uri;pickingQuestion=question;
            Intent camera=new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT,uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            camera.setClipData(ClipData.newRawUri("作业拍照",uri));
            startActivityForResult(camera,PICK_PHOTO);
        }catch(Exception e){CxPhotoProvider.delete(this,pendingPhoto);pendingPhoto=null;pickingQuestion="";Toast.makeText(this,"无法打开拍照，可选择本地文件。",Toast.LENGTH_LONG).show();}
    }
    private void discardQuestionPhotos(String question){
        for(CxAttachmentUpload.Input f:selectedAttachments.getOrDefault(question,List.of()))CxPhotoProvider.delete(this,f.uri());
    }
    private void discardSelectedPhotos(){for(String id:new ArrayList<>(selectedAttachments.keySet()))discardQuestionPhotos(id);}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PICK_PHOTO){
            Uri uri=pendingPhoto;String q=pickingQuestion;pickingQuestion="";
            if(uri==null)return;
            try{revokeUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}catch(Exception ignored){}
            if(result!=RESULT_OK||!live()||stage!=Stage.READY||pending||!attachmentRows.containsKey(q)){
                CxPhotoProvider.delete(this,uri);pendingPhoto=null;return;
            }
            processingPhoto=true;refreshReady();
            new Thread(()->{
                long size=-1;try{size=CxPhotoProvider.normalize(this,uri);}catch(Exception ignored){}
                long readySize=size;handler.post(()->{
                    processingPhoto=false;pendingPhoto=null;
                    if(!live()||stage!=Stage.READY||pending||!form(current())||!attachmentRows.containsKey(q)||attachmentCount()>=CxAttachmentPolicy.MAX_FILES||!CxAttachmentPolicy.validSize(readySize)){
                        CxPhotoProvider.delete(this,uri);if(live())Toast.makeText(this,"照片未能完整处理，请重拍或选择本地文件。",Toast.LENGTH_LONG).show();
                    }else{
                        selectedAttachments.computeIfAbsent(q,k->new ArrayList<>()).add(new CxAttachmentUpload.Input(uri,"拍照作答-"+(attachmentCount()+1)+".jpg",readySize));renderAttachments(q);
                    }
                    refreshReady();
                });
            },"cx-local-photo-normalize").start();return;
        }
        if(request!=PICK_ATTACHMENT)return;String q=pickingQuestion;pickingQuestion="";
        if(result!=RESULT_OK||data==null||!live()||stage!=Stage.READY||pending||!journalEditable()||!form(current())||!attachmentRows.containsKey(q)||attachmentCount()>=CxAttachmentPolicy.MAX_FILES)return;
        Uri uri=data.getData();String name="";long size=-1;
        if(uri==null||!"content".equals(uri.getScheme()))return;
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(c!=null&&c.moveToFirst()){int n=c.getColumnIndex(OpenableColumns.DISPLAY_NAME),z=c.getColumnIndex(OpenableColumns.SIZE);if(n>=0)name=c.getString(n);if(z>=0&&!c.isNull(z))size=c.getLong(z);}
        }catch(Exception ignored){}
        if(CxAttachmentPolicy.extension(name).isEmpty()||!CxAttachmentPolicy.validSize(size)){
            Toast.makeText(this,"请选择支持的图片、文档或文本文件，每个最大 5MB。",Toast.LENGTH_LONG).show();return;
        }
        List<CxAttachmentUpload.Input> items=selectedAttachments.computeIfAbsent(q,k->new ArrayList<>());
        for(CxAttachmentUpload.Input f:items)if(f.uri().equals(uri)){Toast.makeText(this,"已选择此文件。",Toast.LENGTH_SHORT).show();return;}
        items.add(new CxAttachmentUpload.Input(uri,name,size));renderAttachments(q);refreshReady();
    }
    private void renderAttachments(String id){
        LinearLayout rows=attachmentRows.get(id);if(rows==null)return;rows.removeAllViews();
        for(CxAttachmentUpload.Input file:new ArrayList<>(selectedAttachments.getOrDefault(id,List.of()))){
            LinearLayout row=AssignmentChrome.fileRow(this,file.name()+" · "+CxAttachmentPolicy.sizeText(file.size()),null,()->{
                if(stage!=Stage.READY||pending)return;List<CxAttachmentUpload.Input> items=selectedAttachments.get(id);if(items!=null){items.remove(file);CxPhotoProvider.delete(this,file.uri());if(items.isEmpty())selectedAttachments.remove(id);}renderAttachments(id);refreshReady();
            });rows.addView(row,-1,-2);
        }
        if(!selectedAttachments.getOrDefault(id,List.of()).isEmpty())rows.addView(text("附件确认后上传；退出需重新选择。",12,R.color.muted),-1,-2);
    }
    private TextWatcher watcher(){return new TextWatcher(){
        public void beforeTextChanged(CharSequence x,int st,int co,int af){}
        public void onTextChanged(CharSequence x,int st,int before,int co){localChanged();refreshReady();}
        public void afterTextChanged(Editable e){}
    };}
    private Bitmap decodeImage(String data){
        if(data==null||data.isBlank()||data.length()>200000)return null;
        try{byte[] b=Base64.decode(data,Base64.DEFAULT);BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(b,0,b.length,o);
            if(o.outWidth<=0||o.outHeight<=0||o.outWidth>1000||o.outHeight>600)return null;return BitmapFactory.decodeByteArray(b,0,b.length);}
        catch(Exception ignored){return null;}
    }
    private boolean nonblank(Bitmap b){
        if(b==null||b.getWidth()<2||b.getHeight()<2)return false;
        int first=0;boolean got=false;
        int sx=Math.max(1,b.getWidth()/200),sy=Math.max(1,b.getHeight()/120);
        for(int y=0;y<b.getHeight();y+=sy)for(int x=0;x<b.getWidth();x+=sx){
            int color=b.getPixel(x,y);if((color>>>24)<32)continue;
            int r=(color>>16)&255,g=(color>>8)&255,bl=color&255;
            if(!got){first=(r+g+bl)/3;got=true;}else if(Math.abs(first-(r+g+bl)/3)>30)return true;
        }return false;
    }
    private void captureNext(){
        if(!live()||stage!=Stage.READY||!rendering)return;
        Formula job=formulaQueue.poll();
        if(job==null){rendering=false;allImagesReady=!imagesFailed;retry.setVisibility(imagesFailed?View.VISIBLE:View.GONE);refreshReady();return;}
        if(job.index()<0||!form(current())){markImageFailure(job);captureNext();return;}
        eval(CxSubmitScripts.imageFit(title,identity,formHost,formPath,job.question(),job.index()),fit->{
            if(!"fit".equals(fit.optString("state"))){markImageFailure(job);captureNext();return;}
            handler.postDelayed(()->{
                if(!live()||stage!=Stage.READY||!rendering||!form(current()))return;
                eval(CxSubmitScripts.imageMeasure(title,identity,formHost,formPath,job.question(),job.index()),fresh->{
                    Bitmap screenshot=null,crop=null;
                    try{
                        if(!"image".equals(fresh.optString("state")))throw new IllegalStateException();
                        double ratio=web.getWidth()/fresh.optDouble("viewWidth",0),ratioY=web.getHeight()/fresh.optDouble("viewHeight",0);
                        if(!Double.isFinite(ratio)||!Double.isFinite(ratioY)||ratio<=0||ratioY<=0||ratio>8||Math.abs(ratio-ratioY)>0.2)throw new IllegalStateException();
                        int x=(int)Math.round(fresh.optDouble("left",-1)*ratio),y=(int)Math.round(fresh.optDouble("top",-1)*ratioY);
                        int w=(int)Math.round(fresh.optDouble("width",0)*ratio),h=(int)Math.round(fresh.optDouble("height",0)*ratioY);
                        int vw=web.getWidth(),vh=web.getHeight();
                        if(x<0||y<0||w<2||h<2||x+w>vw||y+h>vh||(long)vw*vh>6000000)throw new IllegalStateException();
                        screenshot=Bitmap.createBitmap(vw,vh,Bitmap.Config.ARGB_8888);web.draw(new Canvas(screenshot));
                        crop=Bitmap.createBitmap(screenshot,x,y,w,h);
                        if(!nonblank(crop))throw new IllegalStateException();
                        job.image().setImageBitmap(crop);job.hint().setVisibility(View.GONE);if(crop==screenshot)screenshot=null;crop=null;
                    }catch(Exception ignored){markImageFailure(job);}
                    finally{if(crop!=null&&crop!=screenshot)crop.recycle();if(screenshot!=null)screenshot.recycle();}
                    eval(CxSubmitScripts.imageRestore(title,identity,formHost,formPath,job.question(),job.index()),restored->{
                        if(!"restored".equals(restored.optString("state"))){markImageFailure(job);formulaQueue.clear();}captureNext();
                    });
                });
            },600);
        });
    }
    private void markImageFailure(Formula job){imagesFailed=true;job.hint().setText("公式图暂无法完整显示，请重新读取。");}
    private LinkedHashMap<String,String> collect(boolean complete){
        LinkedHashMap<String,String> answers=new LinkedHashMap<>();int total=0;
        for(AnswerField f:fields){
            String answer;
            if("judge".equals(f.kind())){int selected=f.choices().getCheckedRadioButtonId();answer=selected==f.trueId()?"TRUE":selected==f.falseId()?"FALSE":"";}
            else if("single".equals(f.kind())||"multi".equals(f.kind())){
                StringBuilder selected=new StringBuilder();for(var e:f.options().entrySet())if(e.getValue().isChecked())selected.append(e.getKey());
                if(complete&&(selected.length()==0||"single".equals(f.kind())&&selected.length()!=1))return null;
                try{answer=selected.length()==0?"":new JSONObject().put("choices",f.choiceMeta()).put("selected",selected.toString()).toString();}catch(Exception e){return null;}
            }else if("blank".equals(f.kind())){
                JSONArray values=new JSONArray();boolean any=false;
                for(EditText editor:f.blanks()){String value=editor.getText().toString();if(value.length()>8000||complete&&value.isBlank())return null;any|=!value.isBlank();values.put(value);}
                try{answer=any?new JSONObject().put("ids",f.blankIds()).put("values",values).toString():"";}catch(Exception e){return null;}
            }else answer=f.text().getText().toString();
            boolean hasAttachments="text".equals(f.kind())&&!selectedAttachments.getOrDefault(f.id(),List.of()).isEmpty();
            if(complete&&(answer.isBlank()&&!hasAttachments||answer.length()>50000||(total+=answer.length())>100000))return null;
            if(!answer.isBlank()||complete&&hasAttachments)answers.put(f.id(),answer);
        }
        return answers;
    }
    private void refreshReady(){
        if(!live()||stage!=Stage.READY||statusOnly)return;
        if(processingPhoto){status.setText("正在处理本机照片…");proceed.setEnabled(false);return;}
        if(rendering){status.setText("正在显示题目公式图…");proceed.setEnabled(false);return;}
        if(!allImagesReady){status.setText("部分公式图未完整显示，暂不能提交");proceed.setEnabled(false);return;}
        if(!listNotSubmitted||!openNow()||!journalEditable()){status.setText("官方作答状态或截止时间未核验，仅供查看");proceed.setEnabled(false);return;}
        LinkedHashMap<String,String> values=collect(true);
        status.setText(values==null?"请填写全部题目后确认":"已填写全部 "+fields.size()+" 题"+(attachmentCount()>0?"，含 "+attachmentCount()+" 个附件":"")+"，请检查后确认");
        proceed.setEnabled(values!=null&&!fields.isEmpty());
    }
    private String draftShape(JSONArray questions){
        ArrayList<String> parts=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(int i=0;i<questions.length();i++){
            JSONObject q=questions.optJSONObject(i);if(q==null)return "";
            String id=q.optString("id"),kind=q.optString("kind");
            if(!id.matches("[0-9]{1,24}")||!ids.add(id)||!KINDS.contains(kind))return "";
            JSONArray images=q.optJSONArray("images");parts.add(id);parts.add(kind);parts.add(q.optString("prompt"));parts.add(Integer.toString(images==null?0:images.length()));if(q.optJSONArray("choices")!=null)parts.add(q.optJSONArray("choices").toString());if(q.optJSONArray("blankIds")!=null)parts.add(q.optJSONArray("blankIds").toString());
        }
        return CxNativeDrafts.hash(parts.toArray(new String[0]));
    }
    private void localChanged(){
        if(buildingFields||draftCleared||pending||statusOnly||draftForm.isBlank())return;
        draftDirty=true;handler.removeCallbacks(saveDraftTask);handler.postDelayed(saveDraftTask,250);
    }
    private boolean flushDraft(){
        handler.removeCallbacks(saveDraftTask);
        if(!draftDirty)return true;
        if(statusOnly||draftCleared||pending||draftForm.isBlank()||fields.isEmpty()||
                !journalEditable()||!CxNativeDrafts.current(this,draftScope))return false;
        LinkedHashMap<String,String> values=collect(false);
        if(values!=null&&CxNativeDrafts.save(this,draftScope,key,draftBinding,draftForm,values)){
            draftDirty=false;keptDrafts.clear();keptDrafts.putAll(values);
            if(draftStatus!=null)draftStatus.setText("本机草稿已保存");return true;
        }
        if(draftStatus!=null)draftStatus.setText("本机草稿保存失败，请重试");return false;
    }
    private void clearNativeDraft(){
        if(!live()||statusOnly||pending||fields.isEmpty()||!journalEditable())return;
        Map<String,String> local=collect(false);
        if(local!=null&&local.isEmpty()&&keptDrafts.isEmpty()&&writing.isEmpty()&&attachmentCount()==0){
            boolean nonempty=false;for(AnswerField f:fields){if(f.text()!=null&&f.text().length()>0)nonempty=true;for(EditText e:f.blanks())if(e.length()>0)nonempty=true;}
            if(!nonempty)return;
        }
        new AssignmentChrome.Dialog(this).setMessage("清除这些题目的本机草稿？不会修改学习通上的作答。")
                .setNegativeButton("取消",null).setPositiveButton("清除",(d,n)->{
                    if(!CxNativeDrafts.current(this,draftScope)){fail("账号已变化，请重新打开作业。");return;}
                    buildingFields=true;
                    for(AnswerField f:fields){if(f.text()!=null)f.text().setText("");if(f.choices()!=null)f.choices().clearCheck();for(CompoundButton b:f.options().values())b.setChecked(false);for(EditText e:f.blanks())e.setText("");}
                    writing="";keptDrafts.clear();discardSelectedPhotos();selectedAttachments.clear();for(String id:attachmentRows.keySet())renderAttachments(id);buildingFields=false;draftDirty=true;flushDraft();refreshReady();
                }).show();
    }
    private void retryForm(){
        if(!live()||stage!=Stage.READY||busy||!form(current())||pending||processingPhoto)return;
        flushDraft();keptDrafts.clear();Map<String,String> currentAnswers=collect(false);if(currentAnswers!=null)keptDrafts.putAll(currentAnswers);rendering=false;formulaQueue.clear();
        proceed.setEnabled(false);retry.setVisibility(View.GONE);status.setText("正在重新读取官方公式图…");stage=Stage.FORM;generation++;captureRound++;resetFormWait();web.reload();

    }
    private void confirmNative(){
        if(!live()||stage!=Stage.READY||processingPhoto||!listNotSubmitted||!allImagesReady||collect(true)==null||!openNow()||!form(current())||!journalEditable())return;
        new AssignmentChrome.Dialog(this).setTitle("正式提交到学习通").setMessage((recovery?"上一回状态待确认；已重新核对了官方作业列表和全部空白答题框。确认本次重新作答并提交？\n\n":"")+(deadline==0?"\u5b98\u65b9\u672a\u663e\u793a\u622a\u6b62\u65f6\u95f4\uff0c\u5f53\u524d\u7b54\u9898\u9875\u53ef\u63d0\u4ea4\u3002\n\n":"")+"确认提交全部 "+fields.size()+" 道题的答案？"+(attachmentCount()>0?"\n将先把 "+attachmentCount()+" 个您选择的附件上传至学习通网盘，再写入原作业。":"")+"\n学习通可能在输入过程中自动保存，确认后会开始写入。")
            .setNegativeButton("取消",null).setPositiveButton("确认交付",(d,n)->beginSubmission()).show();
    }
    private void beginSubmission(){
        if(!live()||stage!=Stage.READY||processingPhoto||!listNotSubmitted||!allImagesReady||!openNow()||!form(current())||!journalEditable())return;
        LinkedHashMap<String,String> supplied=collect(true);if(supplied==null||supplied.isEmpty())return;
        if(!CxNativeDrafts.current(this,draftScope)){fail("账号已变化，请重新打开作业。");return;}
        draftDirty=true;if(!flushDraft()){fail("本机草稿没有保存成功，暂不提交。");return;}approvedAnswers=Map.copyOf(supplied);
        // Durable guard BEFORE any provider autosave or mutation; never clear it
        // on a failed response merely because final delivery was not observed.
        if(!recovery&&!SubmissionJournal.put(this,key,"PENDING")){fail("无法保存防重复提交记录，未写入学习通。");return;}
        pending=true;setResult(RESULT_CANCELED,new Intent().putExtra("pending",true));
        proceed.setEnabled(false);for(AnswerField f:fields){if(f.text()!=null)f.text().setEnabled(false);if(f.choices()!=null)for(int k=0;k<f.choices().getChildCount();k++)f.choices().getChildAt(k).setEnabled(false);for(CompoundButton b:f.options().values())b.setEnabled(false);for(EditText e:f.blanks())e.setEnabled(false);}for(Button b:attachmentButtons.values())b.setEnabled(false);for(Button b:cameraButtons.values())b.setEnabled(false);
        nonce=UUID.randomUUID().toString();approvedUploadJson="{}";
        if(attachmentCount()>0){
            if(recovery){fail("上次交付待核对，为防止重复上传，暂不提交附件。");return;}
            stage=Stage.UPLOADING;status.setText("正在向学习通网盘上传已确认附件…");
            uploadCanceled=false;String formUrl=current().toString();
            Map<String,List<CxAttachmentUpload.Input>> files=new LinkedHashMap<>();for(var e:selectedAttachments.entrySet())files.put(e.getKey(),List.copyOf(e.getValue()));
            handler.postDelayed(()->{if(live()&&stage==Stage.UPLOADING)fail("附件上传回执超时，未确认交付，请核对官方网盘和作业。");},180000);
            uploadThread=new Thread(()->{
                try{
                    JSONObject uploaded=new JSONObject();int finished=0;int total=files.values().stream().mapToInt(List::size).sum();
                    for(var entry:files.entrySet()){
                        JSONArray ids=new JSONArray();
                        for(CxAttachmentUpload.Input file:entry.getValue()){
                            if(uploadCanceled)throw new java.io.IOException("cancelled");
                            CxAttachmentUpload.Uploaded item=CxAttachmentUpload.upload(this,file,formUrl,()->!uploadCanceled&&CxNativeDrafts.current(this,draftScope)&&"PENDING".equals(SubmissionJournal.state(this,key)));
                            ids.put(item.json());int n=++finished;handler.post(()->{if(live()&&stage==Stage.UPLOADING)status.setText("学习通网盘已确认 "+n+"/"+total+" 个附件，尚未提交作业");});
                        }
                        uploaded.put(entry.getKey(),ids);
                    }
                    String json=uploaded.toString();handler.post(()->{
                        if(!live()||stage!=Stage.UPLOADING||uploadCanceled)return;
                        if(!openNow()||!form(current())||!CxNativeDrafts.current(this,draftScope)||!"PENDING".equals(SubmissionJournal.state(this,key))){fail("附件已上传，但作答页或账号已变化，未提交作业。");return;}
                        approvedUploadJson=json;fillApproved();
                    });
                }catch(Exception e){handler.post(()->{if(live()&&stage==Stage.UPLOADING)fail("学习通网盘附件上传未核验；未正式提交作业。请检查网盘及作业状态，勿重复上传。");});}
            },"cx-user-attachment-upload");uploadThread.start();
        }else fillApproved();
    }
    private void fillApproved(){
        if(!live()||!openNow()||!form(current())||!CxNativeDrafts.current(this,draftScope)||!"PENDING".equals(SubmissionJournal.state(this,key))){fail("作答页或账号已变化，未交付作业。");return;}
        status.setText("正在填写已确认的答案…");stage=Stage.FILLING;
        handler.postDelayed(()->{if(live()&&pending&&!dialogOpen)fail("学习通回执超时，请核对该作业，勿重复提交。");},60000);
        eval(CxSubmitScripts.fillAll(title,identity,formHost,formPath,approvedAnswers,nonce,approvedUploadJson),o->{
            if(!"filled".equals(o.optString("state"))){fail("填写未能核验，请先到学习通核对。");return;}
            if(!openNow()||!form(current())||!CxNativeDrafts.current(this,draftScope)||!"PENDING".equals(SubmissionJournal.state(this,key))){fail("作业期限、页面或账号已变化，未确认提交。");return;}
            stage=Stage.SENDING;status.setText("正在等待学习通官方确认…");submitClickedAt=android.os.SystemClock.elapsedRealtime();
            eval(CxSubmitScripts.submitAll(title,identity,formHost,formPath,approvedAnswers,nonce,approvedUploadJson),clicked->{
                if(!"awaiting-receipt".equals(clicked.optString("state"))){fail("未能核验交付操作，请核对学习通状态。");return;}
                handler.postDelayed(this::step,250);
            });
        });
    }
    private void pollProviderModal(){
        if(!live()||stage!=Stage.SENDING||dialogOpen||providerConfirmRequested||providerConfirmed||!form(current()))return;
        if(android.os.SystemClock.elapsedRealtime()-submitClickedAt>12000){fail("学习通未显示可核对的提交确认窗口，请先检查作业状态。");return;}
        eval(CxSubmitScripts.modalProbe(title,identity,formHost,formPath,approvedAnswers,nonce,approvedUploadJson),o->{
            String state=o.optString("state");
            if("modal-wait".equals(state)){handler.postDelayed(this::step,300);return;}
            if(!"confirmation-required".equals(state)){fail("学习通显示未答完或未知提示，未确认交付。请核对状态。");return;}
            dialogOpen=true;
            new AssignmentChrome.Dialog(this).setTitle("学习通最终确认")
                    .setMessage("学习通已显示 Submit？。确认交付全部 "+approvedAnswers.size()+" 道题的已核对答案？")
                    .setNegativeButton("取消",(d,n)->{dialogOpen=false;fail("已取消最终交付，请核对官方状态。");})
                    .setPositiveButton("确认提交",(d,n)->{
                        dialogOpen=false;
                        if(!live()||stage!=Stage.SENDING||providerConfirmRequested||!form(current())||!openNow()||!CxNativeDrafts.current(this,draftScope)||!"PENDING".equals(SubmissionJournal.state(this,key))){fail("作答页或账号已变化，未确认交付。");return;}
                        providerConfirmRequested=true;
                        eval(CxSubmitScripts.confirmAll(title,identity,formHost,formPath,approvedAnswers,nonce,approvedUploadJson),clicked->{
                            if(!"awaiting-receipt".equals(clicked.optString("state"))){fail("学习通最终确认未能核验，勿重复提交。");return;}
                            providerConfirmed=true;providerConfirmedAt=android.os.SystemClock.elapsedRealtime();status.setText("已确认交付，正在核对学习通回执…");scheduleReceipt(2200);
                        });
                        handler.postDelayed(()->{if(live()&&stage==Stage.SENDING&&!providerConfirmed)fail("最终确认回执尚未核验，请检查官方状态。");},12000);
                    }).setOnCancelListener(d->{dialogOpen=false;fail("已取消最终交付，请核对官方状态。");}).show();
        });
    }
    private void scheduleReceipt(long delay){
        if(!live()||stage!=Stage.SENDING||!providerConfirmed||receiptCheckScheduled||dialogOpen)return;
        receiptCheckScheduled=true;handler.postDelayed(()->{
            receiptCheckScheduled=false;if(!live()||stage!=Stage.SENDING||!providerConfirmed||dialogOpen)return;
            Uri u=current();
            if(list(u)){step();return;}
            if(!form(u)){readReceipt();return;}
            long age=android.os.SystemClock.elapsedRealtime()-providerConfirmedAt;
            if(age>12000){fail("学习通最终提交窗口仍未结束，可能需要额外验证，请先查看官方状态。");return;}
            eval(CxSubmitScripts.completionProbe(title,identity,formHost,formPath),o->{
                String state=o.optString("state");
                if("verification-required".equals(state)||"unknown-overlay".equals(state)){fail("学习通要求额外验证或出现未知提示，未核验提交。请在官方渠道检查。");return;}
                if("overlay-active".equals(state)){postConfirmClear=0;scheduleReceipt(400);return;}
                if(!"clear".equals(state)){fail("学习通最终交付状态尚未核验，请检查官方作业。");return;}
                if(++postConfirmClear<2||android.os.SystemClock.elapsedRealtime()-providerConfirmedAt<2000){scheduleReceipt(500);return;}
                readReceipt();
            });
        },delay);
    }
    private void readReceipt(){
        if(!live()||!providerConfirmed||dialogOpen)return;
        if(receiptUrl.isBlank()||!list(Uri.parse(receiptUrl))){fail("未能确认原始作业列表。");return;}
        stage=Stage.RECEIPT;generation++;busy=false;web.loadUrl(receiptUrl);handler.postDelayed(this::step,650);
    }
    private void fail(String message){
        if(!live())return;uploadCanceled=true;flushDraft();stage=Stage.STOPPED;handler.removeCallbacksAndMessages(null);if(web!=null)web.stopLoading();
        if(proceed!=null)proceed.setEnabled(false);if(status!=null)status.setText(message);
        setResult(RESULT_CANCELED,new Intent().putExtra("pending",pending||recovery).putExtra("failure",message).putExtra("readOnlyState",statusOnly&&message.startsWith("学习通当前显示未提交")?"NOT_SUBMITTED":"UNKNOWN"));
        new AssignmentChrome.Dialog(this).setMessage(message).setPositiveButton("返回",(d,n)->finish()).show();
    }
    @Override protected void onPause(){flushDraft();super.onPause();}
    @Override public void onBackPressed(){flushDraft();if(pending&&stage!=Stage.STOPPED)fail("交付状态待确认，返回后请核对，勿重复提交。");else finish();}
    @Override protected void onDestroy(){uploadCanceled=true;if(uploadThread!=null)uploadThread.interrupt();CxPhotoProvider.delete(this,pendingPhoto);discardSelectedPhotos();flushDraft();if(formClaimed){synchronized(ACTIVE_FORMS){ACTIVE_FORMS.remove(key);}formClaimed=false;}stage=Stage.STOPPED;handler.removeCallbacksAndMessages(null);if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}