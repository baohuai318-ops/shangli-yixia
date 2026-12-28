package org.unione.app;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import static org.unione.app.SyncState.Source;

/** Explicitly opened, native read-only course portal; no background roster or activity harvesting. */
public class CoursePortalActivity extends CardActivity {
    public static class School extends CoursePortalActivity{}
    public static class Chaoxing extends CoursePortalActivity{}
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<?> work;private int generation;private String name,url,term,session,ownerProof,cxScope;private boolean school;private volatile boolean ownerChecked;private String registrarSession,userAgent;
    private LinearLayout items;private TextView subtitle;
    @Override public void onCreate(Bundle saved){super.onCreate(saved);school=this instanceof School;WebProfiles.prepare(school);
        url=getIntent().getStringExtra("courseUrl");name=getIntent().getStringExtra("courseName");term=getIntent().getStringExtra("term");
        ownerProof=school?boundOwner():"";cxScope=school?"":CxNativeDrafts.scope(this);if(!authorized()){finish();return;}session=CoursePortalReader.session(url);if(school){registrarSession=android.webkit.CookieManager.getInstance().getCookie(RegistrarDirect.MENU);userAgent=android.webkit.WebSettings.getDefaultUserAgent(this);}
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(getColor(R.color.paper));
        LinearLayout header=new LinearLayout(this);header.setOrientation(1);header.setPadding(dp(18),dp(12),dp(18),dp(10));root.addView(header);
        TextView back=text("‹  返回",16,R.color.accent);back.setOnClickListener(v->returnToCard());header.addView(back);
        TextView title=text(name,24,R.color.ink);title.setTypeface(null,Typeface.BOLD);title.setPadding(0,dp(12),0,dp(4));header.addView(title);
        subtitle=text(school?"一网畅学 · 课程详情":"学习通 · 课程详情",14,R.color.muted);header.addView(subtitle);
        LinearLayout tabs=new LinearLayout(this);tabs.setOrientation(1);root.addView(tabs);tabs.setPadding(dp(12),0,dp(12),dp(6));
        if(school){tabRow(tabs,new String[]{"课程公告","章节","资源 / 活动"},new String[]{"bulletins","modules","activities"});tabRow(tabs,new String[]{"班级成员"},new String[]{"members"});}
        else tabRow(tabs,new String[]{"课程章节","测验 / 考试"},new String[]{"chapters","exams"});
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));items=new LinearLayout(this);items.setOrientation(1);items.setPadding(dp(14),dp(8),dp(14),dp(24));scroll.addView(items);
        Chrome.install(this,root);open(school?"bulletins":"chapters");
    }
    private String boundOwner(){try{
        android.util.AtomicFile f=new android.util.AtomicFile(new java.io.File(getFilesDir(),RegistrarActivity.CACHE));
        return new JSONObject(new String(f.readFully(),java.nio.charset.StandardCharsets.UTF_8)).optString("verifiedOwner");
    }catch(Exception e){return "";}}
    private boolean authorized(){try{
        android.content.SharedPreferences prefs=getSharedPreferences("platforms",MODE_PRIVATE|MODE_MULTI_PROCESS);
        if(school){if(!RegistrarActivity.readOwnerTransition(this).optString("state").isEmpty()||!prefs.getBoolean("campus-connected",false)||!RegistrarActivity.sameOwner(prefs.getString("campus-owner",""),ownerProof)||!RegistrarActivity.sameOwner(boundOwner(),ownerProof))return false;}
        else if(!prefs.getBoolean("linked-CHAOXING",false)||cxScope==null||cxScope.isBlank()||!CxNativeDrafts.current(this,cxScope))return false;
        if(url==null||name==null||!AcademicTerm.now().key().equals(term))return false;
        if(school?CoursePortalReader.schoolUrl(url,"modules")==null:CoursePortalReader.cxUrl(url,"chapters")==null)return false;
        JSONArray rows=new JSONArray(getSharedPreferences("platforms",MODE_PRIVATE|MODE_MULTI_PROCESS).getString("work-roster-"+(school?Source.USST:Source.CHAOXING).name()+"-"+term,"[]"));int matches=0;
        for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null&&name.equals(row.optString("course"))&&url.equals(row.optString("url")))matches++;}
        return matches==1;
    }catch(Exception e){return false;}}
    private void tabRow(LinearLayout tabs,String[] labels,String[] keys){LinearLayout line=new LinearLayout(this);tabs.addView(line);for(int i=0;i<labels.length;i++){
        TextView b=text(labels[i],14,R.color.accent);b.setGravity(android.view.Gravity.CENTER);b.setPadding(dp(4),dp(11),dp(4),dp(11));b.setBackground(bg(R.color.surface));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),dp(3),dp(3),dp(3));line.addView(b,lp);String key=keys[i];b.setOnClickListener(v->open(key));}}
    private void open(String tab){int token=++generation;if(work!=null)work.cancel(true);items.removeAllViews();items.addView(text("正在读取…",14,R.color.muted));
        work=worker.submit(()->{List<CoursePortalReader.Row> rows=null;try{if(!authorized()||!CoursePortalReader.unchanged(url,session))throw new Exception();if(school){if(!RegistrarDirect.sessionSame(android.webkit.CookieManager.getInstance()::getCookie,registrarSession))throw new Exception();if(!ownerChecked){if(!RegistrarActivity.verifyExistingOwner(this,ownerProof,registrarSession,userAgent))throw new Exception();ownerChecked=true;}}rows=CoursePortalReader.read(school,url,tab,session);}catch(Exception ignored){}List<CoursePortalReader.Row> result=rows;
            runOnUiThread(()->{if(isFinishing()||isDestroyed()||token!=generation)return;items.removeAllViews();if(result==null||!authorized()||!CoursePortalReader.unchanged(url,session)||school&&!RegistrarDirect.sessionSame(android.webkit.CookieManager.getInstance()::getCookie,registrarSession)){items.addView(text("暂未读取到已验证的课程数据",16,R.color.muted));return;}
                if(result.isEmpty()){items.addView(text("暂无内容",16,R.color.muted));return;}for(CoursePortalReader.Row row:result){LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(16),dp(14),dp(16),dp(14));card.setBackground(bg(R.color.surface));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(10);items.addView(card,lp);TextView t=text(row.heading(),16,R.color.ink);t.setTypeface(null,Typeface.BOLD);card.addView(t);
                    if(!row.detail().isBlank()){TextView d=text(row.detail(),14,R.color.muted);d.setPadding(0,dp(6),0,0);d.setTextIsSelectable(true);card.addView(d);}}
            });});}
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);Chrome.type(t,size);t.setTextColor(getColor(color));return t;}
    private GradientDrawable bg(int color){GradientDrawable g=new GradientDrawable();g.setColor(getColor(color));g.setCornerRadius(dp(16));return g;}
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    @Override public void onDestroy(){generation++;if(work!=null)work.cancel(true);worker.shutdownNow();super.onDestroy();}
}
