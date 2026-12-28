package org.unione.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static org.unione.app.SyncState.*;

/** Native assignment summary and a clearly local-only draft. No unverified submit endpoint. */
public final class AssignmentActivity extends CardActivity {
    static final String PREFS="assignment-drafts";
    private static final int PICK=601;
    private final List<Uri> pictures=new ArrayList<>();
    private android.content.SharedPreferences drafts;
    private String key;
    private EditText text; private TextView description,statusView; private static final int DETAIL=602;
    private AssignmentPullScroll scroll;
    private final android.os.Handler draftHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable saveDraftTask=this::save;
    private Button clearDraftButton;private View submitFooter;
    private LinearLayout body,attachments,teacherAttachments,draftPanel;private boolean statusRefreshing,statusBackgroundFailed,statusRefreshLaunching;
    static void open(Activity a,View from,Source source,Item item,String cxTermKey){
        launch(a,from,new Intent(a,AssignmentActivity.class)
            .putExtra("source",source.name()).putExtra("identity",item.id())
            .putExtra("course",item.course()).putExtra("title",item.title()).putExtra("detailUrl",item.detailUrl()).putExtra("officialUrl",item.officialUrl())
            .putExtra("deadline",item.deadline()==null?"截止时间未知":
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(AcademicTerm.SHANGHAI).format(item.deadline()))
            .putExtra("termKey",cxTermKey).putExtra("deadlineMillis",item.deadline()==null?0L:item.deadline().toEpochMilli()).putExtra("status",item.submission().name()).putExtra("closed",item.deadline()!=null&&item.deadline().isBefore(java.time.Instant.now())),94);
    }
    static String key(String source,String id){
        try {byte[] b=MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));StringBuilder hex=new StringBuilder(source).append("-");for(byte v:b)hex.append(String.format(Locale.ROOT,"%02x",v&255));return hex.toString();}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    static void clear(Context c,Source source){if(source==Source.CHAOXING)CxNativeDrafts.clearAll(c);SubmissionJournal.clearSource(c,source.name());
        android.content.SharedPreferences p=c.getSharedPreferences(PREFS,MODE_PRIVATE);
        var edit=p.edit();
                Set<Uri> removed=new HashSet<>();
        for(String k:p.getAll().keySet())if(k.startsWith(source.name()+"-")){
            if(k.endsWith("-images"))try{org.json.JSONArray ar=new org.json.JSONArray(p.getString(k,"[]"));for(int i=0;i<ar.length();i++)removed.add(Uri.parse(ar.getString(i)));}catch(Exception ignored){}
            edit.remove(k);
        }
        edit.apply();for(Uri u:removed)releaseIfUnused(c,u);
    }
    static void releaseIfUnused(Context c,Uri target){
        var data=c.getSharedPreferences(PREFS,MODE_PRIVATE);
        for(String k:data.getAll().keySet())if(k.endsWith("-images"))try{
            org.json.JSONArray ar=new org.json.JSONArray(data.getString(k,"[]"));
            for(int i=0;i<ar.length();i++)if(target.toString().equals(ar.getString(i)))return;
        }catch(Exception ignored){}
        try{c.getContentResolver().releasePersistableUriPermission(target,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    TextView line(LinearLayout box,String t,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(t);Chrome.type(v,size);v.setTextColor(getColor(color));
        if(bold)v.setTypeface(null,1);v.setPadding(0,dp(5),0,dp(5));box.addView(v,-1,-2);return v;
    }
    LinearLayout card(){
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(16),dp(16),dp(16),dp(16));
        GradientDrawable shape=new GradientDrawable();shape.setColor(getColor(R.color.surface));shape.setCornerRadius(dp(24));box.setBackground(shape);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);body.addView(box,lp);return box;
    }
    Button button(LinearLayout box,String t,Runnable onClick){
        Button b=AssignmentChrome.button(this);b.setText(t);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);b.setLayoutParams(lp);b.setOnClickListener(v->onClick.run());box.addView(b);return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);Intent i=getIntent();
        String source=i.getStringExtra("source");
        if(source==null||i.getStringExtra("identity")==null){finish();return;}
        key=key(source,i.getStringExtra("identity"));
        drafts=getSharedPreferences(PREFS,MODE_PRIVATE);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(getColor(R.color.paper));
        LinearLayout toolbar=new LinearLayout(this);toolbar.setPadding(dp(8),0,dp(8),0);root.addView(toolbar,-1,-2);
        AssignmentChrome.back(toolbar,this::returnToCard);
        FrameLayout reader=new FrameLayout(this);root.addView(reader,new LinearLayout.LayoutParams(-1,0,1));
        TextView pullHint=new TextView(this);Chrome.type(pullHint,13);pullHint.setTextColor(getColor(R.color.muted));pullHint.setGravity(Gravity.CENTER);pullHint.setVisibility(View.INVISIBLE);
        pullHint.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);reader.addView(pullHint,new FrameLayout.LayoutParams(-1,dp(48),Gravity.TOP));
        scroll=new AssignmentPullScroll(this,pullHint,this::canRefreshStatus,this::pullRefreshStatus);scroll.setId(0x00715002);reader.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(16),dp(2),dp(16),dp(20));scroll.addView(body);
        Chrome.install(this,root);
        LinearLayout info=card();
        line(info,i.getStringExtra("title"),24,R.color.ink,true);
        line(info,i.getStringExtra("course")+" · "+("USST".equals(source)?"一网畅学":"学习通"),14,R.color.muted,false);
        String status=i.getStringExtra("status");boolean closed=i.getBooleanExtra("closed",false);
        statusView=line(info,"PENDING".equals(SubmissionJournal.state(this,key))?"提交结果待确认":"VERIFIED".equals(SubmissionJournal.state(this,key))?"上次已确认提交":"SUBMITTED".equals(status)?"已提交":"NOT_SUBMITTED".equals(status)?"未提交":"提交状态未知",16,R.color.accent,true);
        line(info,i.getStringExtra("deadline"),14,R.color.muted,false);
        description=line(info,"",14,R.color.muted,false);teacherAttachments=new LinearLayout(this);teacherAttachments.setOrientation(1);info.addView(teacherAttachments,-1,-2);
        String detailUrl=i.getStringExtra("detailUrl");
        if(cxEligible(i)){description.setVisibility(View.GONE);}else if((detailUrl!=null&&!detailUrl.isBlank())||("USST".equals(source)?safeSchoolList(i.getStringExtra("officialUrl")):safeCxCourse(i.getStringExtra("officialUrl")))){description.setText("正在读取作业内容…");readDetail();}else description.setText("平台暂未提供正文入口。");
        if("SUBMITTED".equals(status)||"VERIFIED".equals(SubmissionJournal.state(this,key))||closed){
            if(closed&&!"SUBMITTED".equals(status))line(info,"已截止，不在此修改提交。",14,R.color.muted,false);
            if(cxEligible(i))button(info,"查看题目、得分与教师评语",this::openCxReview);
            return;
        }
        if(cxEligible(i))button(info,"查看官方作答/草稿详情",this::openCxReview);
        LinearLayout draft=card();draftPanel=draft;
        line(draft,"本机草稿 · 自动保存",16,R.color.ink,true);
        text=new EditText(this);AssignmentChrome.editor(text);text.setGravity(Gravity.TOP|Gravity.START);text.setMinLines(3);text.setHint("输入作业内容");
        text.setText(drafts.getString(key+"-text",""));draft.addView(text,-1,-2);
        try{org.json.JSONArray arr=new org.json.JSONArray(drafts.getString(key+"-images","[]"));for(int n=0;n<arr.length();n++)pictures.add(Uri.parse(arr.getString(n)));}catch(Exception ignored){}
        attachments=new LinearLayout(this);attachments.setOrientation(1);draft.addView(attachments);renderAttachments();
        LinearLayout tools=new LinearLayout(this);tools.setGravity(Gravity.CENTER_VERTICAL);draft.addView(tools,-1,-2);
        if("USST".equals(source))tools.addView(AssignmentChrome.icon(this,AssignmentChrome.Icon.IMAGE,"添加图片",()->{
            Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(pick,PICK);
        }),dp(48),dp(48));else if("CHAOXING".equals(source))line(draft,
            pictures.isEmpty()?"图片与文件请在对应题目内添加。":"旧版草稿图片不会自动上传，请在对应题目内重新选择。",
            13,R.color.muted,false);
        tools.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        clearDraftButton=AssignmentChrome.icon(this,AssignmentChrome.Icon.TRASH,"清除本机草稿",()->{
            if(!hasDraft())return;
            new AssignmentChrome.Dialog(this).setMessage("清除本机的文字和图片草稿？不会修改学校上的作答。")
                .setNegativeButton("取消",null).setPositiveButton("清除",(dialog,n)->{
                    text.setText("");List<Uri> removed=new ArrayList<>(pictures);pictures.clear();save();for(Uri u:removed)releaseIfUnused(this,u);renderAttachments();
                }).show();
        });
        tools.addView(clearDraftButton,dp(48),dp(48));updateDraftControls();
        text.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){updateDraftControls();draftHandler.removeCallbacks(saveDraftTask);draftHandler.postDelayed(saveDraftTask,250);}
            public void afterTextChanged(android.text.Editable e){}
        });
        if("USST".equals(source)||cxEligible(i)){
            LinearLayout footer=new LinearLayout(this);footer.setPadding(dp(16),0,dp(16),dp(12));root.addView(footer,-1,-2);submitFooter=footer;
            Button submit=AssignmentChrome.button(this);AssignmentChrome.styleButton(submit,true);
            boolean school="USST".equals(source);submit.setText(school?"准备提交到一网畅学":"打开学习通作业");
            submit.setOnClickListener(v->{if(school)prepareSubmission();else openCx(false);});footer.addView(submit,-1,-2);
        }else line(draft,"未核实本学期作业来源，暂仅保留本机草稿。",14,R.color.warning,false);
    }
    private boolean hasDraft(){return text!=null&&(text.getText().length()>0||!pictures.isEmpty());}
    private void updateDraftControls(){if(clearDraftButton!=null)clearDraftButton.setEnabled(hasDraft());}
    private void hideDraftPanel(){if(draftPanel!=null)draftPanel.setVisibility(View.GONE);if(submitFooter!=null)submitFooter.setVisibility(View.GONE);}
    private boolean canRefreshStatus(){
        Intent i=getIntent();String source=i.getStringExtra("source");
        return !statusRefreshing&&!statusRefreshLaunching&&("USST".equals(source)&&safeSchoolList(i.getStringExtra("officialUrl"))||"CHAOXING".equals(source)&&cxEligible(i));
    }
    private void pullRefreshStatus(){
        if(!canRefreshStatus())return;
        if("USST".equals(getIntent().getStringExtra("source")))refreshStatus();
        else{statusRefreshLaunching=true;openCx(true);}
    }
    private void refreshStatus(){
        if(statusRefreshing||statusRefreshLaunching)return;if(statusBackgroundFailed){statusBackgroundFailed=false;statusRefreshLaunching=true;Intent i=getIntent();startActivityForResult(new Intent(this,TaskStatusActivity.class).putExtra("id",i.getStringExtra("identity")).putExtra("title",i.getStringExtra("title")).putExtra("url",i.getStringExtra("officialUrl")),604);return;}statusRefreshing=true;if(scroll!=null)scroll.setBusy(true);
        Intent i=getIntent();
        android.os.ResultReceiver receiver=new android.os.ResultReceiver(new android.os.Handler(android.os.Looper.getMainLooper())){
            @Override protected void onReceiveResult(int code,Bundle result){
                statusRefreshing=false;if(isDestroyed()||isFinishing())return;
                if(scroll!=null)scroll.setBusy(false);
                if(code!=1||result==null||!result.getBoolean("known")||!Objects.equals(i.getStringExtra("identity"),result.getString("id"))||!Objects.equals(i.getStringExtra("title"),result.getString("title"))){statusBackgroundFailed=true;Toast.makeText(AssignmentActivity.this,"暂未确认，可重试",Toast.LENGTH_SHORT).show();return;}
                String raw=result.getString("status"),state=result.getString("submission");
                if("SUBMITTED".equals(state)){SubmissionJournal.put(AssignmentActivity.this,key,"VERIFIED");if(key.startsWith("CHAOXING-"))CxNativeDrafts.clearWork(AssignmentActivity.this,key);statusView.setText("已提交");hideDraftPanel();}
                else if("NOT_SUBMITTED".equals(state)){statusView.setText("学校显示未提交");if("PENDING".equals(SubmissionJournal.state(AssignmentActivity.this,key)))SubmissionJournal.clear(AssignmentActivity.this,key);}else return;
                setResult(RESULT_OK,new Intent().putExtra("taskIdentity",i.getStringExtra("identity")).putExtra("taskSource",i.getStringExtra("source")).putExtra("taskStatus",raw));
                Toast.makeText(AssignmentActivity.this,statusView.getText(),Toast.LENGTH_SHORT).show();
            }
        };
        try{startService(new Intent(this,TaskStatusService.class).putExtra("id",i.getStringExtra("identity")).putExtra("title",i.getStringExtra("title")).putExtra("url",i.getStringExtra("officialUrl")).putExtra("receiver",receiver));}
        catch(Exception e){statusRefreshing=false;if(scroll!=null)scroll.setBusy(false);Toast.makeText(this,"暂时无法刷新",Toast.LENGTH_SHORT).show();}
    }
    private static boolean safeSchoolList(String url){if(url==null)return false;Uri u=Uri.parse(url);return "https".equals(u.getScheme())&&u.getUserInfo()==null&&u.getHost()!=null&&u.getHost().endsWith(".usst.edu.cn")&&u.getPath()!=null&&u.getPath().matches("/course/[0-9]+/homework")&&u.getQuery()==null;}
    private static boolean safeCxCourse(String url){try{return url!=null&&CxWorkRefreshService.validAuthorizedOrigin(Uri.parse(url));}catch(Exception e){return false;}}
    private void readSchoolDetail(){
        Intent i=getIntent();android.os.ResultReceiver receiver=new android.os.ResultReceiver(new android.os.Handler(android.os.Looper.getMainLooper())){
            @Override protected void onReceiveResult(int code,Bundle result){
                if(isDestroyed()||isFinishing()||result==null||!Objects.equals(i.getStringExtra("identity"),result.getString("id"))||!Objects.equals(i.getStringExtra("title"),result.getString("title")))return;
                if(code!=1){description.setText("正文暂未读取，可重试");button(teacherAttachments,"重试读取",()->{teacherAttachments.removeAllViews();description.setText("正在读取作业");readSchoolDetail();});return;}
                String bodyText=result.getString("body",""),files=result.getString("files","[]"),failure=result.getString("failure","");
                description.setText(!bodyText.isBlank()?bodyText:(!failure.isBlank()?failure:""));showTeacherAttachments(files);
                String raw=result.getString("status","");
                if("已交".equals(raw)||"已提交".equals(raw)){SubmissionJournal.put(AssignmentActivity.this,key,"VERIFIED");if(key.startsWith("CHAOXING-"))CxNativeDrafts.clearWork(AssignmentActivity.this,key);statusView.setText("已提交");hideDraftPanel();}
                else if("未交".equals(raw)||"未提交".equals(raw)){statusView.setText("未提交");if("PENDING".equals(SubmissionJournal.state(AssignmentActivity.this,key)))SubmissionJournal.clear(AssignmentActivity.this,key);}
                else return;
                setResult(RESULT_OK,new Intent().putExtra("taskIdentity",i.getStringExtra("identity")).putExtra("taskSource",i.getStringExtra("source")).putExtra("taskStatus",raw));
            }
        };
        try{startService(new Intent(this,SchoolHomeworkDetailService.class).putExtra("id",i.getStringExtra("identity")).putExtra("title",i.getStringExtra("title")).putExtra("url",i.getStringExtra("officialUrl")).putExtra("receiver",receiver));}
        catch(Exception e){description.setText("暂无法读取作业");}
    }
    private void readDetail(){
        Intent i=getIntent();
        if("USST".equals(i.getStringExtra("source"))&&safeSchoolList(i.getStringExtra("officialUrl"))){readSchoolDetail();return;}
        Class<?> target="USST".equals(i.getStringExtra("source"))?TaskReadActivity.School.class:TaskReadActivity.Chaoxing.class;
        String link=i.getStringExtra("detailUrl");boolean list="CHAOXING".equals(i.getStringExtra("source"))?safeCxCourse(i.getStringExtra("officialUrl")):(link==null||link.isBlank())&&safeSchoolList(i.getStringExtra("officialUrl"));if(list)link=i.getStringExtra("officialUrl"); startActivityForResult(new Intent(this,target).putExtra("url",link).putExtra("readList",list).putExtra("title",i.getStringExtra("title")).putExtra("identity",i.getStringExtra("identity")),DETAIL);
    }
    String displayName(Uri uri){
        try(var cursor=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst())return cursor.getString(0);
        }catch(Exception ignored){}
        return "已选择的图片";
    }
    void renderAttachments(){
        attachments.removeAllViews();
        for(Uri u:new ArrayList<>(pictures)){
            attachments.addView(AssignmentChrome.fileRow(this,displayName(u),null,()->{
                pictures.remove(u);save();releaseIfUnused(this,u);renderAttachments();
            }),-1,-2);
        }
        updateDraftControls();
    }
    void save(){
        draftHandler.removeCallbacks(saveDraftTask);
        if(text==null||drafts==null)return;
        org.json.JSONArray arr=new org.json.JSONArray();for(Uri u:pictures)arr.put(u.toString());
        drafts.edit().putString(key+"-text",text.getText().toString()).putString(key+"-images",arr.toString()).apply();
    }
    void add(Uri u){
        if(u==null||!"content".equals(u.getScheme())||pictures.size()>=10||pictures.contains(u))return;
        try{getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);pictures.add(u);}
        catch(SecurityException e){Toast.makeText(this,"无法保留图片访问权限，请重新选择",Toast.LENGTH_SHORT).show();}
    }
    private void prepareSubmission(){String state=SubmissionJournal.state(this,key);if(!state.isBlank()){Toast.makeText(this,"先核对学校状态，避免重复交付",Toast.LENGTH_SHORT).show();refreshStatus();return;}
        if(text==null||text.getText().toString().isBlank()&&pictures.isEmpty()){Toast.makeText(this,"先输入作业内容或选择图片",Toast.LENGTH_SHORT).show();return;}
        save();Intent i=getIntent();String link=i.getStringExtra("detailUrl");boolean list=(link==null||link.isBlank())&&("USST".equals(i.getStringExtra("source"))?safeSchoolList(i.getStringExtra("officialUrl")):safeCxCourse(i.getStringExtra("officialUrl")));
        if(list)link=i.getStringExtra("officialUrl");if(!SchoolSubmitActivity.allowed(link)){Toast.makeText(this,"未找到当前作业的学校授权入口",Toast.LENGTH_LONG).show();return;}
        final String taskLink=link;final ArrayList<String> urls=new ArrayList<>(),names=new ArrayList<>();
        for(Uri u:pictures){urls.add(u.toString());names.add(displayName(u));}
        new AssignmentChrome.Dialog(this).setTitle("准备正式提交").setMessage("将已选择的 "+urls.size()+" 张图片及作业文字加载到学校作业表单。确认交付前不会提交给老师。")
            .setNegativeButton("取消",null).setPositiveButton("继续准备",(d,n)->{
                Intent submit=new Intent(this,SchoolSubmitActivity.class).putExtra("url",taskLink).putExtra("listUrl",i.getStringExtra("officialUrl")).putExtra("title",i.getStringExtra("title")).putExtra("text",text.getText().toString()).putExtra("submissionKey",key).putStringArrayListExtra("pictures",urls).putStringArrayListExtra("names",names);
                startActivityForResult(submit,603);
            }).show();
    }
    private static boolean cxEligible(Intent i){return "CHAOXING".equals(i.getStringExtra("source"))&&AcademicTerm.now().key().equals(i.getStringExtra("termKey"))&&safeCxCourse(i.getStringExtra("officialUrl"));}
    private void openCx(boolean statusOnly){openCx(statusOnly,false);}
    private void openCx(boolean statusOnly,boolean recovery){
        Intent i=getIntent();if(!cxEligible(i)){Toast.makeText(this,"未核实本学期学习通作业来源",Toast.LENGTH_SHORT).show();return;}
        String prior=SubmissionJournal.state(this,key);
        if(!statusOnly&&!prior.isBlank()){
            if("PENDING".equals(prior)&&!recovery){
                new AssignmentChrome.Dialog(this).setTitle("\u6838\u5bf9\u4e0a\u6b21\u4ea4\u4ed8")
                    .setMessage("\u53ea\u6709\u5b98\u65b9\u660e\u786e\u663e\u793a\u672a\u63d0\u4ea4\uff0c\u4e14\u5168\u90e8\u9898\u76ee\u5747\u65e0\u5df2\u6709\u4f5c\u7b54\uff0c\u624d\u80fd\u6062\u590d\u8fd9\u6b21\u4ea4\u4ed8\u3002")
                    .setNegativeButton("\u53d6\u6d88",null).setPositiveButton("\u6838\u5bf9\u5e76\u7ee7\u7eed",(d,n)->openCx(false,true)).show();return;
            }
            if(!"PENDING".equals(prior))statusOnly=true;
        }
        save();Intent submit=new Intent(this,CxSubmitActivity.class).putExtra("listUrl",i.getStringExtra("officialUrl")).putExtra("identity",i.getStringExtra("identity")).putExtra("title",i.getStringExtra("title")).putExtra("text",text==null?"":text.getText().toString()).putExtra("submissionKey",key).putExtra("termKey",i.getStringExtra("termKey")).putExtra("deadlineMillis",i.getLongExtra("deadlineMillis",0L)).putExtra("statusOnly",statusOnly).putExtra("recovery",recovery).putExtra("legacyLocalCount",pictures.size());
        startActivityForResult(submit,603);
    }
    private void openCxReview(){
        Intent i=getIntent();if(!cxEligible(i))return;
        startActivity(new Intent(this,CxSubmitActivity.class).putExtra("listUrl",i.getStringExtra("officialUrl"))
            .putExtra("identity",i.getStringExtra("identity")).putExtra("title",i.getStringExtra("title"))
            .putExtra("submissionKey",key).putExtra("termKey",i.getStringExtra("termKey")).putExtra("reviewOnly",true));
    }
    private void showTeacherAttachments(String json){
        if(teacherAttachments==null)return;
        teacherAttachments.removeAllViews();
        try{
            org.json.JSONArray arr=new org.json.JSONArray(json==null?"[]":json);
            for(int n=0;n<arr.length();n++){
                org.json.JSONObject file=arr.getJSONObject(n);String link=file.optString("url"),name=file.optString("name");
                if(name.isBlank()||name.length()>260||!TaskAttachmentActivity.allowed(link))continue;
                teacherAttachments.addView(AssignmentChrome.fileRow(this,name,()->startActivity(new Intent(this,TaskAttachmentActivity.class).putExtra("url",link).putExtra("name",name)),null),-1,-2);
            }
        }catch(Exception ignored){}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==603||request==604)statusRefreshLaunching=false;
        if(request==604&&result==RESULT_OK&&data!=null){
            Intent i=getIntent();
            if(!Objects.equals(i.getStringExtra("identity"),data.getStringExtra("id"))||!Objects.equals(i.getStringExtra("title"),data.getStringExtra("title")))return;
            if(!data.getBooleanExtra("known",false)){Toast.makeText(this,"状态暂未确认",Toast.LENGTH_SHORT).show();return;}
            String raw=data.getStringExtra("status"),state=data.getStringExtra("submission");
            if("SUBMITTED".equals(state)){SubmissionJournal.put(this,key,"VERIFIED");if(key.startsWith("CHAOXING-"))CxNativeDrafts.clearWork(this,key);statusView.setText("已提交");}
            else if("NOT_SUBMITTED".equals(state)){statusView.setText("学校显示未提交");}
            else return;
            setResult(RESULT_OK,new Intent().putExtra("taskIdentity",i.getStringExtra("identity")).putExtra("taskSource",i.getStringExtra("source")).putExtra("taskStatus",raw));
            Toast.makeText(this,statusView.getText(),Toast.LENGTH_SHORT).show();if("SUBMITTED".equals(state))finish();return;
        }
        if(request==603&&result==RESULT_OK&&data!=null&&data.getBooleanExtra("submitted",false)){
            setResult(RESULT_OK,new Intent().putExtra("taskIdentity",getIntent().getStringExtra("identity")).putExtra("taskSource",getIntent().getStringExtra("source")).putExtra("taskStatus","已提交"));Toast.makeText(this,"作业已提交",Toast.LENGTH_SHORT).show();finish();return;
        }
        if(request==603){
            boolean pending=(data!=null&&data.getBooleanExtra("pending",false))||"PENDING".equals(SubmissionJournal.state(this,key));
            if(pending)statusView.setText("提交结果待确认");
            else if(data!=null&&"NOT_SUBMITTED".equals(data.getStringExtra("readOnlyState"))){statusView.setText("未提交");Intent i=getIntent();setResult(RESULT_OK,new Intent().putExtra("taskIdentity",i.getStringExtra("identity")).putExtra("taskSource",i.getStringExtra("source")).putExtra("taskStatus","未提交"));}
            return;
        }
        if(request==DETAIL){if(result==RESULT_OK&&data!=null&&description!=null){String body=data.getStringExtra("body");description.setText(body!=null&&!body.isBlank()?body:data.getStringExtra("failure"));showTeacherAttachments(data.getStringExtra("files"));}else if(description!=null)description.setText("正文暂未读取");return;}
        if(request!=PICK||result!=RESULT_OK||data==null||attachments==null)return;
        ClipData list=data.getClipData();
        if(list!=null)for(int j=0;j<list.getItemCount();j++)add(list.getItemAt(j).getUri());else add(data.getData());
        renderAttachments();save();
    }
    @Override protected void onPause(){save();super.onPause();}
}