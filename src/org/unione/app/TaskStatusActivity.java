package org.unione.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import org.json.JSONObject;

/** A fast, read-only refresh of one USST homework row, not a full course sync. */
public final class TaskStatusActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final long TIMEOUT_MS = 12000;
    private WebView web;
    private String taskId, expectedTitle, expectedPath;
    private TextView statusView;
    private boolean done;
    private int generation;

    static String submissionFor(String raw) {
        String status = raw == null ? "" : raw.trim();
        return switch (status) {
            case "已交", "已提交", "已交付", "Submitted" -> "SUBMITTED";
            case "未交", "未提交", "待提交", "Not submitted", "Unsubmitted", "To be submitted" -> "NOT_SUBMITTED";
            default -> "UNKNOWN";
        };
    }

    static boolean validHomeworkUrl(Uri uri) {
        String path=uri.getEncodedPath();
        return "https".equals(uri.getScheme()) && "1906.usst.edu.cn".equals(uri.getHost())
                && uri.getUserInfo()==null && (uri.getPort()==-1 || uri.getPort()==443)
                && uri.getEncodedQuery()==null && uri.getEncodedFragment()==null
                && path!=null && path.matches("/course/[0-9]+/homework/?");
    }

    private boolean isExpectedPage(Uri uri) {
        return validHomeworkUrl(uri) && normalizedPath(uri.getEncodedPath()).equals(expectedPath);
    }

    private static String normalizedPath(String path) {
        return path.endsWith("/") ? path.substring(0,path.length()-1) : path;
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        taskId=getIntent().getStringExtra("id");
        expectedTitle=getIntent().getStringExtra("title");
        final String source=getIntent().getStringExtra("url");
        Uri uri=Uri.parse(source==null?"":source);
        if(taskId==null||taskId.isBlank()||expectedTitle==null||expectedTitle.isBlank()||!validHomeworkUrl(uri)){
            complete("","无效的作业来源，未读取平台状态。");
            return;
        }
        expectedPath=normalizedPath(uri.getEncodedPath());
        WebProfiles.prepare(true);

        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(getColor(R.color.paper));
        root.setClickable(true);
        int pad=(int)(24*getResources().getDisplayMetrics().density);
        root.setPadding(pad,pad,pad,pad);
        ProgressBar spinner=new ProgressBar(this);
        root.addView(spinner,-2,-2);
        TextView title=new TextView(this);
        title.setGravity(Gravity.CENTER);
        title.setText(expectedTitle);
        title.setTextSize(19);
        title.setTextColor(getColor(R.color.ink));
        title.setPadding(0,pad,0,pad/2);
        root.addView(title,-1,-2);
        statusView=new TextView(this);
        statusView.setGravity(Gravity.CENTER);
        statusView.setTextColor(getColor(R.color.ink));
        statusView.setTextSize(15);
        statusView.setText("正在核对学校作业状态…");
        root.addView(statusView,-1,-2);
        Button back=new Button(this);
        back.setText("取消");
        back.setOnClickListener(v->finish());
        root.addView(back,-2,-2);
        web=new WebView(this);
        web.setAlpha(0f);
        web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        // Give the read-only document its normal full viewport. A 1px WebView can
        // trigger the site's responsive empty/hide states and miss real rows.
        FrameLayout layers=new FrameLayout(this);
        layers.setBackgroundColor(getColor(R.color.paper));
        layers.addView(web,new FrameLayout.LayoutParams(-1,-1));
        layers.addView(root,new FrameLayout.LayoutParams(-1,-1));
        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest request){
                if(!request.isForMainFrame())return false;
                if(isExpectedPage(request.getUrl()))return false;
                complete("","学校会话可能失效，未确认作业状态，请重新登录。");
                return true;
            }
            @Override public void onPageFinished(WebView v,String url){
                if(done)return;
                if(!isExpectedPage(Uri.parse(url))){complete("","学校未返回指定课程的作业列表。");return;}
                poll(++generation);
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest request,WebResourceError error){
                if(request.isForMainFrame())complete("","作业列表无法载入，状态未知。");
            }
        });
        Chrome.install(this,layers);
        handler.postDelayed(()->complete("","单项状态刷新超时，未确认提交结果。"),TIMEOUT_MS);
        web.loadUrl(uri.toString());
    }

    static String readRowScript(String title) {
        return """
            (()=>{
              const expected=EXPECTED;
              const trim=x=>(x||'').trim();
              const visible=e=>!!e&&e.getClientRects().length>0&&getComputedStyle(e).visibility!=='hidden'&&getComputedStyle(e).display!=='none';
              const rows=[...document.querySelectorAll('.homework-section .list-item')].filter(visible);
              const matches=rows.filter(row=>{const t=row.querySelector('.shorten-title');return visible(t)&&trim(t.innerText)===trim(expected);});
              if(matches.length===0)return {state:'wait'};
              if(matches.length!==1)return {state:'ambiguous'};
              const detail=matches[0].children[2]?.querySelector('.detail');
              if(!visible(detail))return {state:'wait'};
              const status=trim(detail.innerText);
              return status?{state:'match',status}: {state:'wait'};
            })()
            """.replace("EXPECTED",JSONObject.quote(title==null?"":title));
    }

    private void poll(int token){
        handler.postDelayed(()->{
            if(done||isDestroyed()||token!=generation||web==null)return;
            String url=web.getUrl();
            if(url==null||!isExpectedPage(Uri.parse(url))){complete("","学校会话已改变，状态未知。");return;}
            web.evaluateJavascript(readRowScript(expectedTitle),value->{
                if(done||isDestroyed()||token!=generation)return;
                try{
                    JSONObject result=new JSONObject(value);
                    String state=result.optString("state");
                    if("match".equals(state)){
                        String status=result.optString("status");
                        if(!status.isBlank()){
                            complete(status,"UNKNOWN".equals(submissionFor(status))?"平台返回未识别的状态，未确认提交结果。":"");
                            return;
                        }
                    }
                    if("ambiguous".equals(state)){
                        complete("","同名作业不唯一，无法安全确认指定作业状态。");
                        return;
                    }
                }catch(Exception ignored){}
                poll(token);
            });
        },300);
    }

    /** Unknown results are explicit, and must never overwrite a verified state. */
    private void complete(String raw,String failure){
        if(done||isFinishing()||isDestroyed())return;
        done=true;
        handler.removeCallbacksAndMessages(null);
        String submission=submissionFor(raw);
        if(statusView!=null)statusView.setText("UNKNOWN".equals(submission)?"提交状态未知":"SUBMITTED".equals(submission)?"学校已确认提交":"学校显示尚未提交");
        Intent result=new Intent().putExtra("id",taskId).putExtra("title",expectedTitle)
                .putExtra("status",raw).putExtra("submission",submission)
                .putExtra("known",!"UNKNOWN".equals(submission)).putExtra("failure",failure);
        setResult(RESULT_OK,result);
        finish();
    }

    @Override protected void onDestroy(){
        done=true;
        handler.removeCallbacksAndMessages(null);
        if(web!=null){web.stopLoading();web.destroy();web=null;}
        super.onDestroy();
    }
}
