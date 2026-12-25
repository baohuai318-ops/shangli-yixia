package org.unione.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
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

/** User-confirmed native judgment/subjective submission of verified homework. */
public final class CxSubmitActivity extends Activity {
    private enum Stage { COURSE, LIST, OPENING, FORM, READY, FILLING, SENDING, RECEIPT, STOPPED }
    private Stage stage=Stage.COURSE;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private WebView web;private TextView status,prompt,draftStatus;private Button proceed,retry,clearDraft;
    private LinearLayout questionsPanel;private ScrollView review;
    private final List<AnswerField> fields=new ArrayList<>();
    private final ArrayDeque<Formula> formulaQueue=new ArrayDeque<>();
    private final LinkedHashMap<String,String> keptDrafts=new LinkedHashMap<>();
    private String draftScope="",draftBinding="",draftForm="";
    private boolean draftDirty,buildingFields,draftCleared;
    private final Runnable saveDraftTask=()->flushDraft();
    private boolean allImagesReady,rendering,imagesFailed;private long formStarted;private String lastFormShape="";private int stableFormReads,captureRound;
    private Map<String,String> approvedAnswers=Map.of();
    private long windowStart;
    private static final long FORM_WAIT=12000L,CAPTURE_WAIT=45000L;
    private record AnswerField(String id,String kind,EditText text,RadioGroup choices,int trueId,int falseId){}
    private record Formula(String question,int index,ImageView image,TextView hint){}

    private String source,identity,title,writing,key,workId,termKey,courseId,classId,listHost="",listPath="",receiptUrl="",formHost="",formPath="",questionId="",nonce="";
    private long deadline;private int generation,receiptAttempts;private boolean busy,pending,dialogOpen,receiptCheckScheduled,statusOnly,listNotSubmitted,frameRequested,verifiedOpenForm;
    private Uri sourceUri;
    private boolean recovery,recoveryVerified,providerConfirmed,providerConfirmRequested;
    private long submitClickedAt,providerConfirmedAt;private int postConfirmClear;private boolean formClaimed;
    private static final Set<String> ACTIVE_FORMS=new HashSet<>();
    private String param(Uri u,String... names){
        try{String found="";for(String n:names){List<String> values=u.getQueryParameters(n);if(values.size()>1)return "";if(values.size()==1){if(!found.isEmpty())return "";found=values.get(0);}}return found;}
        catch(Exception ignored){return "";}
    }
    private boolean official(Uri u){return u!=null&&CxWorkRefreshService.official(u)&&u.getFragment()==null;}
    private boolean course(Uri u){
        if(!official(u)||!CxWorkRefreshService.validAuthorizedOrigin(u)||!Objects.equals(sourceUri.getHost(),u.getHost()))return false;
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
        key=i.getStringExtra("submissionKey");termKey=i.getStringExtra("termKey");deadline=i.getLongExtra("deadlineMillis",0);statusOnly=i.getBooleanExtra("statusOnly",false);recovery=i.getBooleanExtra("recovery",false)&&!statusOnly;
        workId=CxSubmitScripts.numericId(identity);sourceUri=Uri.parse(source==null?"":source);courseId=param(sourceUri,"courseid","courseId");classId=param(sourceUri,"clazzid","clazzId","classId");
        ArrayList<String> pictures=i.getStringArrayListExtra("pictures");
        if(state!=null||source==null||!official(sourceUri)||!CxWorkRefreshService.validAuthorizedOrigin(sourceUri)||!courseId.matches("[0-9]+")||
                workId.isEmpty()||title==null||title.isBlank()||title.length()>300||!statusOnly&&writing!=null&&writing.length()>50000||
                key==null||!key.matches("CHAOXING-[0-9a-f]{64}")||!AssignmentActivity.key("CHAOXING",identity).equals(key)||
                termKey==null||!termKey.equals(AcademicTerm.now().key())||!statusOnly&&(pictures!=null&&!pictures.isEmpty()||!journalAllowedAtStart())){
            Toast.makeText(this,"未满足学习通文字提交条件，请重新核实作业。",Toast.LENGTH_LONG).show();finish();return;
        }
        if(!statusOnly){synchronized(ACTIVE_FORMS){if(!ACTIVE_FORMS.add(key)){Toast.makeText(this,"此作业已有一个作答页面。",Toast.LENGTH_LONG).show();finish();return;}formClaimed=true;}}
        if(writing==null)writing="";pending=statusOnly&&"PENDING".equals(SubmissionJournal.state(this,key));if(recovery)setResult(RESULT_CANCELED,new Intent().putExtra("pending",true));
        draftScope=CxNativeDrafts.scope(this);draftBinding=CxNativeDrafts.hash(termKey,courseId,classId,workId,key,title);
        if(draftScope.isBlank()){Toast.makeText(this,"本机草稿存储暂不可用，请重试。",Toast.LENGTH_LONG).show();finish();return;}
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(18),dp(12),dp(18),dp(12));root.setBackgroundColor(getColor(R.color.paper));
        Button back=new Button(this);back.setText("返回");back.setOnClickListener(v->onBackPressed());root.addView(back,-1,-2);
        root.addView(text(title,22,R.color.ink),-1,-2);
        status=text("正在核对学习通作业入口…",15,R.color.muted);root.addView(status,-1,-2);
        review=new ScrollView(this);LinearLayout body=new LinearLayout(this);body.setOrientation(1);
        prompt=text("",15,R.color.ink);body.addView(prompt,-1,-2);
        draftStatus=text("本机草稿自动保存",12,R.color.muted);body.addView(draftStatus,-1,-2);
        clearDraft=new Button(this);clearDraft.setText("清除本机逐题草稿");clearDraft.setVisibility(View.GONE);clearDraft.setOnClickListener(v->clearNativeDraft());body.addView(clearDraft,-1,-2);
        if(statusOnly)draftStatus.setVisibility(View.GONE);
        questionsPanel=new LinearLayout(this);questionsPanel.setOrientation(1);body.addView(questionsPanel,-1,-2);
        retry=new Button(this);retry.setText("重新读取题目和公式图");retry.setVisibility(View.GONE);retry.setOnClickListener(v->retryForm());body.addView(retry,-1,-2);
        review.addView(body);root.addView(review,new LinearLayout.LayoutParams(-1,0,1));
        proceed=new Button(this);proceed.setAllCaps(false);proceed.setText("确认正式提交");proceed.setEnabled(false);proceed.setOnClickListener(v->confirmNative());root.addView(proceed,-1,-2);if(statusOnly)proceed.setVisibility(View.GONE);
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
                    if(!live()||stage!=Stage.SENDING||!form(Uri.parse(url))||!providerPrompt(message)||providerConfirmRequested||providerConfirmed){result.cancel();fail("学习通出现未知确认，未确认交付。");return true;}
                    dialogOpen=true;new AlertDialog.Builder(CxSubmitActivity.this).setTitle("学习通确认").setMessage(message)
                        .setNegativeButton("取消",(d,n)->{dialogOpen=false;result.cancel();fail("已取消交付；请刷新作业核对。");})
                        .setPositiveButton("继续提交",(d,n)->{dialogOpen=false;providerConfirmRequested=true;providerConfirmed=true;providerConfirmedAt=android.os.SystemClock.elapsedRealtime();result.confirm();scheduleReceipt(1800);})
                        .setOnCancelListener(d->{dialogOpen=false;result.cancel();fail("已取消交付；请刷新作业核对。");}).show();return true;
                }
                @Override public boolean onJsAlert(WebView view,String url,String message,JsResult result){
                    if(!live()||stage!=Stage.SENDING||!providerConfirmed||!official(Uri.parse(url))||message==null||message.isBlank()||message.length()>300){result.cancel();fail("出现未识别的学习通提示。");return true;}
                    dialogOpen=true;new AlertDialog.Builder(CxSubmitActivity.this).setTitle("学习通提示").setMessage(message)
                        .setPositiveButton("核对提交状态",(d,n)->{dialogOpen=false;result.confirm();scheduleReceipt(300);})
                        .setOnCancelListener(d->{dialogOpen=false;result.cancel();fail("未确认交付，请刷新作业。");}).show();return true;
                }
                @Override public void onPermissionRequest(PermissionRequest req){req.deny();}
            });
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                    if(!r.isForMainFrame())return false;
                    Uri u=r.getUrl();
                    if(official(u)){
                        if(stage==Stage.COURSE&&(course(u)||list(u))||
                           stage==Stage.LIST&&list(u)||stage==Stage.OPENING&&(list(u)||work(u))||
                           stage==Stage.FORM&&work(u)||stage==Stage.READY&&form(u)||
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
            handler.postDelayed(()->{if(live()&&stage!=Stage.READY&&stage!=Stage.FORM&&(!pending||statusOnly))fail(statusOnly?"未能确认学习通作业列表状态。":"未能验证学习通作业表单，未提交。");},45000);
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
                        new AlertDialog.Builder(this).setTitle("作业已提交").setPositiveButton("完成",(d,n)->finish()).show();return;
                    }
                    if(statusOnly&&"not-submitted".equals(state)){fail("学习通当前显示未提交，可能仍有自动保存的草稿；不会重复写入。");return;}
                    if(statusOnly&&o.optBoolean("matched")){fail("学习通显示的提交状态暂不能确认。");return;}
                    if("not-submitted".equals(state)&&receiptAttempts++<2){handler.postDelayed(()->{if(live()){generation++;busy=false;web.loadUrl(receiptUrl);}},800);return;}
                    if("not-submitted".equals(state)){fail("学习通未确认提交，请检查这一份作业，勿重复交付。");return;}
                    later();return;
                }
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
        if(stage==Stage.FILLING){fail("表单发生变化；请核对状态，勿重复提交。");return;}
        if(stage==Stage.SENDING){
            if(list(u)){if(receiptUrl.isBlank()||!Uri.parse(receiptUrl).equals(u)){if(providerConfirmed){readReceipt();return;}fail("学习通返回了无法核对的作业列表，请检查状态。");return;}stage=Stage.RECEIPT;generation++;busy=false;step();return;}
            if(!form(u)){if(providerConfirmed){scheduleReceipt(1200);return;}fail("尚未确认学习通提交弹窗，请先核对状态。");return;}
            if(providerConfirmed){scheduleReceipt(1800);return;}
            if(!providerConfirmRequested)pollProviderModal();
        }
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
                "missing-or-ambiguous-submit","editor-state-unverified","ambiguous-deadline","question-identity","unstable-form").contains(reason);
    }
    private static String formReason(String why){
        return switch(why){
            case "existing-response" -> "学习通中检测到已有作答。为了避免覆盖，请先检查原作答。";
            case "unsupported-question","unsupported-judgment" -> "该作业包含尚不支持的题型，暂不提交。";
            case "submission-closed" -> "学习通显示作答已截止，无法提交。";
            case "untrusted-route","work-identity","untrusted-form" -> "没有核对到原作业的官方作答表单。";
            case "deadline-invalid","ambiguous-deadline" -> "学校公布的作答时间无法核对，暂不提交。";
            case "too-many-questions","too-many-images" -> "题目或公式图超出本次支持范围，暂不提交。";
            case "judgment-disabled" -> "学习通判断题选项不可用，请重新核对作答状态。";
            case "document-loading","unstable-form","question-count-mismatch","question-type-loading" -> "学习通题目尚未完整加载，请重新读取。";
            case "missing-question-text","title-unverified","question-identity" -> "题目或作业名称尚未完整核对，请重新读取。";
            case "missing-or-ambiguous-editor","ambiguous-editor","editor-state-unverified","ambiguous-judgment","missing-or-ambiguous-submit" -> "作答框、选项或提交按钮尚未就绪，请重新读取。";
            default -> "学习通作答表单未能核验，请重新同步作业。";
        };
    }
    private static String stableShape(JSONObject info,JSONArray questions){
        StringBuilder b=new StringBuilder(info.optString("deadline")).append('|').append(info.optString("start")).append('|').append(info.optString("end"));
        for(int i=0;i<questions.length();i++){
            JSONObject q=questions.optJSONObject(i);if(q==null)return "invalid";
            b.append('\n').append(q.optString("id")).append('|').append(q.optString("kind")).append('|').append(q.optString("editor")).append('|').append(q.optString("prompt"));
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
        if(!shape.equals(draftForm)){keptDrafts.clear();draftForm=shape;}
        CxNativeDrafts.Loaded stored=CxNativeDrafts.load(this,draftScope,key,draftBinding,draftForm);
        boolean priorSaved=stored.exists();
        if(keptDrafts.isEmpty()&&priorSaved)keptDrafts.putAll(stored.values());
        buildingFields=true;draftDirty=false;
        draftStatus.setText(priorSaved&&!keptDrafts.isEmpty()?"已恢复本机逐题草稿":"本机草稿自动保存");
        clearDraft.setVisibility(View.VISIBLE);
        rendering=true;allImagesReady=false;imagesFailed=false;fields.clear();formulaQueue.clear();questionsPanel.removeAllViews();
        final int round=++captureRound;
        handler.postDelayed(()->{
            if(live()&&stage==Stage.READY&&rendering&&round==captureRound){
                rendering=false;allImagesReady=false;imagesFailed=true;formulaQueue.clear();busy=false;generation++;
                status.setText("公式图读取超时，请重新读取后再提交。");retry.setVisibility(View.VISIBLE);proceed.setEnabled(false);
            }
        },CAPTURE_WAIT);
        prompt.setText("逐题填写并核对（共 "+data.length()+" 题）");retry.setVisibility(View.GONE);proceed.setEnabled(false);
        Set<String> seen=new HashSet<>();
        for(int n=0;n<data.length();n++){
            JSONObject q=data.optJSONObject(n);if(q==null){fail("题目资料不完整。");return;}
            String id=q.optString("id"),kind=q.optString("kind");
            if(!id.matches("[0-9]{1,24}")||!seen.add(id)||!Set.of("judge","text").contains(kind)){fail("题目身份不完整。");return;}
            LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(10),dp(10),dp(10),dp(14));
            card.addView(text((n+1)+" · "+("judge".equals(kind)?"判断题":"简答题"),17,R.color.accent),-1,-2);
            String stem=q.optString("prompt");if(!stem.isBlank())card.addView(text(stem,15,R.color.ink),-1,-2);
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
                RadioButton yes=new RadioButton(this);yes.setId(View.generateViewId());yes.setText("A · TRUE（正确）");
                RadioButton no=new RadioButton(this);no.setId(View.generateViewId());no.setText("B · FALSE（错误）");
                options.addView(yes);options.addView(no);card.addView(options,-1,-2);
                AnswerField f=new AnswerField(id,kind,null,options,yes.getId(),no.getId());fields.add(f);
                if("TRUE".equals(retained))options.check(yes.getId());else if("FALSE".equals(retained))options.check(no.getId());
                options.setOnCheckedChangeListener((g,chosen)->{localChanged();refreshReady();});
            }else{
                EditText editor=new EditText(this);editor.setGravity(android.view.Gravity.TOP|android.view.Gravity.START);
                editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                editor.setMinLines(3);editor.setHint("填写本题完整答案");
                if(!retained.isEmpty())editor.setText(retained);else if(!priorSaved&&data.length()==1&&!writing.isBlank())editor.setText(writing);
                card.addView(editor,-1,-2);fields.add(new AnswerField(id,kind,editor,null,0,0));
                editor.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence x,int st,int co,int af){}public void onTextChanged(CharSequence x,int st,int before,int co){localChanged();refreshReady();}public void afterTextChanged(Editable e){}});
            }
            questionsPanel.addView(card,-1,-2);
        }
        buildingFields=false;captureNext();
    }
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
            else answer=f.text().getText().toString();
            if(complete&&(answer.isBlank()||answer.length()>50000||(total+=answer.length())>100000))return null;
            if(!answer.isBlank())answers.put(f.id(),answer);
        }
        return answers;
    }
    private void refreshReady(){
        if(!live()||stage!=Stage.READY||statusOnly)return;
        if(rendering){status.setText("正在显示题目公式图…");proceed.setEnabled(false);return;}
        if(!allImagesReady){status.setText("部分公式图未完整显示，暂不能提交");proceed.setEnabled(false);return;}
        if(!listNotSubmitted||!openNow()||!journalEditable()){status.setText("官方作答状态或截止时间未核验，仅供查看");proceed.setEnabled(false);return;}
        LinkedHashMap<String,String> values=collect(true);
        status.setText(values==null?"请填写全部题目后确认":"已填写全部 "+fields.size()+" 题，请检查后确认");
        proceed.setEnabled(values!=null&&!fields.isEmpty());
    }
    private String draftShape(JSONArray questions){
        ArrayList<String> parts=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(int i=0;i<questions.length();i++){
            JSONObject q=questions.optJSONObject(i);if(q==null)return "";
            String id=q.optString("id"),kind=q.optString("kind");
            if(!id.matches("[0-9]{1,24}")||!ids.add(id)||!Set.of("judge","text").contains(kind))return "";
            JSONArray images=q.optJSONArray("images");parts.add(id);parts.add(kind);parts.add(q.optString("prompt"));parts.add(Integer.toString(images==null?0:images.length()));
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
        if(CxNativeDrafts.save(this,draftScope,key,draftBinding,draftForm,values)){
            draftDirty=false;keptDrafts.clear();keptDrafts.putAll(values);
            if(draftStatus!=null)draftStatus.setText("本机草稿已保存");return true;
        }
        if(draftStatus!=null)draftStatus.setText("本机草稿保存失败，请重试");return false;
    }
    private void clearNativeDraft(){
        if(!live()||statusOnly||pending||fields.isEmpty()||!journalEditable())return;
        new AlertDialog.Builder(this).setMessage("清除这些题目的本机草稿？不会修改学习通上的作答。")
                .setNegativeButton("取消",null).setPositiveButton("清除",(d,n)->{
                    if(!CxNativeDrafts.current(this,draftScope)){fail("账号已变化，请重新打开作业。");return;}
                    buildingFields=true;
                    for(AnswerField f:fields){if(f.text()!=null)f.text().setText("");if(f.choices()!=null)f.choices().clearCheck();}
                    writing="";keptDrafts.clear();buildingFields=false;draftDirty=true;flushDraft();refreshReady();
                }).show();
    }
    private void retryForm(){
        if(!live()||stage!=Stage.READY||busy||!form(current())||pending)return;
        flushDraft();keptDrafts.clear();keptDrafts.putAll(collect(false));rendering=false;formulaQueue.clear();
        proceed.setEnabled(false);retry.setVisibility(View.GONE);status.setText("正在重新读取官方公式图…");stage=Stage.FORM;generation++;captureRound++;resetFormWait();web.reload();

    }
    private void confirmNative(){
        if(!live()||stage!=Stage.READY||!listNotSubmitted||!allImagesReady||collect(true)==null||!openNow()||!form(current())||!journalEditable())return;
        new AlertDialog.Builder(this).setTitle("正式提交到学习通").setMessage((recovery?"上一回状态待确认；已重新核对了官方作业列表和全部空白答题框。确认本次重新作答并提交？\n\n":"")+(deadline==0?"\u5b98\u65b9\u672a\u663e\u793a\u622a\u6b62\u65f6\u95f4\uff0c\u5f53\u524d\u7b54\u9898\u9875\u53ef\u63d0\u4ea4\u3002\n\n":"")+"确认提交全部 "+fields.size()+" 道题的答案？学习通可能在输入过程中自动保存，确认后会开始写入。")
            .setNegativeButton("取消",null).setPositiveButton("确认交付",(d,n)->beginSubmission()).show();
    }
    private void beginSubmission(){
        if(!live()||stage!=Stage.READY||!listNotSubmitted||!allImagesReady||!openNow()||!form(current())||!journalEditable())return;
        LinkedHashMap<String,String> supplied=collect(true);if(supplied==null||supplied.isEmpty())return;
        if(!CxNativeDrafts.current(this,draftScope)){fail("账号已变化，请重新打开作业。");return;}
        draftDirty=true;if(!flushDraft()){fail("本机草稿没有保存成功，暂不提交。");return;}approvedAnswers=Map.copyOf(supplied);
        // Durable guard BEFORE any provider autosave or mutation; never clear it
        // on a failed response merely because final delivery was not observed.
        if(!recovery&&!SubmissionJournal.put(this,key,"PENDING")){fail("无法保存防重复提交记录，未写入学习通。");return;}
        pending=true;setResult(RESULT_CANCELED,new Intent().putExtra("pending",true));
        proceed.setEnabled(false);for(AnswerField f:fields){if(f.text()!=null)f.text().setEnabled(false);if(f.choices()!=null)for(int k=0;k<f.choices().getChildCount();k++)f.choices().getChildAt(k).setEnabled(false);}status.setText("正在填写已确认的答案…");nonce=UUID.randomUUID().toString();stage=Stage.FILLING;
        handler.postDelayed(()->{if(live()&&pending&&!dialogOpen)fail("学习通回执超时，请核对该作业，勿重复提交。");},60000);
        eval(CxSubmitScripts.fillAll(title,identity,formHost,formPath,approvedAnswers,nonce),o->{
            if(!"filled".equals(o.optString("state"))){fail("填写未能核验，请先到学习通核对。");return;}
            if(!openNow()||!form(current())){fail("作业期限或页面已变化，未确认提交。");return;}
            stage=Stage.SENDING;status.setText("正在等待学习通官方确认…");submitClickedAt=android.os.SystemClock.elapsedRealtime();
            eval(CxSubmitScripts.submitAll(title,identity,formHost,formPath,approvedAnswers,nonce),clicked->{
                if(!"awaiting-receipt".equals(clicked.optString("state"))){fail("未能核验交付操作，请核对学习通状态。");return;}
                handler.postDelayed(this::step,250);
            });
        });
    }
    private void pollProviderModal(){
        if(!live()||stage!=Stage.SENDING||dialogOpen||providerConfirmRequested||providerConfirmed||!form(current()))return;
        if(android.os.SystemClock.elapsedRealtime()-submitClickedAt>12000){fail("学习通未显示可核对的提交确认窗口，请先检查作业状态。");return;}
        eval(CxSubmitScripts.modalProbe(title,identity,formHost,formPath,approvedAnswers,nonce),o->{
            String state=o.optString("state");
            if("modal-wait".equals(state)){handler.postDelayed(this::step,300);return;}
            if(!"confirmation-required".equals(state)){fail("学习通显示未答完或未知提示，未确认交付。请核对状态。");return;}
            dialogOpen=true;
            new AlertDialog.Builder(this).setTitle("学习通最终确认")
                    .setMessage("学习通已显示 Submit？。确认交付全部 "+approvedAnswers.size()+" 道题的已核对答案？")
                    .setNegativeButton("取消",(d,n)->{dialogOpen=false;fail("已取消最终交付，请核对官方状态。");})
                    .setPositiveButton("确认提交",(d,n)->{
                        dialogOpen=false;
                        if(!live()||stage!=Stage.SENDING||providerConfirmRequested||!form(current())||!openNow()||!CxNativeDrafts.current(this,draftScope)){fail("作答页或账号已变化，未确认交付。");return;}
                        providerConfirmRequested=true;
                        eval(CxSubmitScripts.confirmAll(title,identity,formHost,formPath,approvedAnswers,nonce),clicked->{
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
        if(!live())return;flushDraft();stage=Stage.STOPPED;handler.removeCallbacksAndMessages(null);if(web!=null)web.stopLoading();
        if(proceed!=null)proceed.setEnabled(false);if(status!=null)status.setText(message);
        setResult(RESULT_CANCELED,new Intent().putExtra("pending",pending||recovery).putExtra("failure",message).putExtra("readOnlyState",statusOnly&&message.startsWith("学习通当前显示未提交")?"NOT_SUBMITTED":"UNKNOWN"));
        new AlertDialog.Builder(this).setMessage(message).setPositiveButton("返回",(d,n)->finish()).show();
    }
    @Override protected void onPause(){flushDraft();super.onPause();}
    @Override public void onBackPressed(){flushDraft();if(pending&&stage!=Stage.STOPPED)fail("交付状态待确认，返回后请核对，勿重复提交。");else finish();}
    @Override protected void onDestroy(){flushDraft();if(formClaimed){synchronized(ACTIVE_FORMS){ACTIVE_FORMS.remove(key);}formClaimed=false;}stage=Stage.STOPPED;handler.removeCallbacksAndMessages(null);if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}