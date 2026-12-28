package org.unione.app;

import android.app.*;
import android.os.Bundle;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.text.*;
import org.json.*;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

public class CampusAnnouncementActivity extends Activity {
  private static final int INK=0xff252632, MUTED=0xff737786, RED=0xffa83c47, BG=0xfff6f5f7;
  private final ExecutorService workers=Executors.newFixedThreadPool(4);
  private final Map<String,List<CampusAnnouncementIndex.Row>> cache=new LinkedHashMap<>();
  private final Map<String,Long> times=new LinkedHashMap<>(); private final Map<String,Long> fullTimes=new LinkedHashMap<>();
  private final Set<String> failed=new HashSet<>();
  private EditText keyword; private Spinner source, period; private TextView status,refresh; private LinearLayout list; private boolean loading,closed; private int limit=60;
  private android.content.SharedPreferences pref;
  @Override public void onCreate(Bundle b){super.onCreate(b);pref=getSharedPreferences("campus-public-announcements",MODE_PRIVATE);loadCache();build();render();if(cache.isEmpty())sync();}
  @Override protected void onDestroy(){closed=true;workers.shutdownNow();super.onDestroy();}
  private int d(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
  private GradientDrawable round(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(d(radius));return g;}
  private TextView t(String s,float size,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
  private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
  private void add(LinearLayout l,View v,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=d(top);l.addView(v,p);}
  private void build(){
    LinearLayout base=column();base.setBackgroundColor(BG);base.setPadding(d(16),d(12),d(16),d(8));SensitiveValue.applyRecents(this);setContentView(base);
    getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
    TextView back=t("‹",32,INK,true);back.setPadding(d(4),0,d(14),0);back.setContentDescription("返回");back.setOnClickListener(v->finish());header.addView(back);
    TextView h=t("全校公告",24,INK,true);header.addView(h,new LinearLayout.LayoutParams(0,-2,1));
    refresh=t("同步",15,RED,true);refresh.setPadding(d(10),d(10),d(10),d(10));refresh.setOnClickListener(v->sync());header.addView(refresh);add(base,header,0);
    add(base,t("公开官网 · 标题搜索 · 每源最多索引近两页",12,MUTED,false),3);
    keyword=new EditText(this);keyword.setSingleLine(true);keyword.setTextSize(16);keyword.setHint("搜索公告标题");keyword.setPadding(d(15),d(10),d(15),d(10));keyword.setBackground(round(Color.WHITE,18));add(base,keyword,12);
    LinearLayout filters=new LinearLayout(this);source=new Spinner(this);period=new Spinner(this);
    ArrayList<String> names=new ArrayList<>();names.add("全部部门");for(CampusAnnouncementIndex.Source s:CampusAnnouncementIndex.SOURCES)names.add(s.label);
    source.setAdapter(adapter(names));period.setAdapter(adapter(Arrays.asList("所有日期","近7天","近30天","近90天")));
    source.setBackground(round(Color.WHITE,14));period.setBackground(round(Color.WHITE,14));filters.addView(source,new LinearLayout.LayoutParams(0,d(44),1));LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(0,d(44),1);pp.leftMargin=d(8);filters.addView(period,pp);add(base,filters,8);
    status=t("",12,MUTED,false);status.setOnClickListener(v->showCoverage());add(base,status,10);
    ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);list=column();list.setPadding(0,0,0,d(12));scroll.addView(list);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1);lp.topMargin=d(8);base.addView(scroll,lp);
    keyword.addTextChangedListener(new TextWatcher(){ public void beforeTextChanged(CharSequence s,int st,int c,int a){} public void onTextChanged(CharSequence s,int st,int before,int count){limit=60;render();} public void afterTextChanged(Editable e){} });
    AdapterView.OnItemSelectedListener z=new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> a,View b,int p,long i){limit=60;render();}public void onNothingSelected(AdapterView<?> a){}};
    source.setOnItemSelectedListener(z);period.setOnItemSelectedListener(z);
  }
  private ArrayAdapter<String> adapter(List<String> a){ArrayAdapter<String> out=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,a);out.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);return out;}
  private void loadCache(){
    for(CampusAnnouncementIndex.Source s:CampusAnnouncementIndex.SOURCES)try{
      JSONArray a=new JSONArray(pref.getString(s.label+"-rows","[]")); ArrayList<CampusAnnouncementIndex.Row> rows=new ArrayList<>();
      for(int i=0;i<Math.min(120,a.length());i++){JSONObject o=a.getJSONObject(i);String url=CampusAnnouncementIndex.article(s.url,o.optString("url"));String date=CampusAnnouncementIndex.date(o.optString("date"));if(url.isEmpty()||date.isEmpty())continue;rows.add(new CampusAnnouncementIndex.Row(o.optString("title"),url,date,s.label,o.optBoolean("inferred")));}
      if(!rows.isEmpty()){cache.put(s.label,rows);times.put(s.label,pref.getLong(s.label+"-time",0));} fullTimes.put(s.label,pref.getLong(s.label+"-full-time",0));if(pref.getBoolean(s.label+"-partial",false))failed.add(s.label);
    }catch(Exception ignored){}
  }
  private void save(CampusAnnouncementIndex.Source s,List<CampusAnnouncementIndex.Row> rows){
    JSONArray a=new JSONArray();for(CampusAnnouncementIndex.Row r:rows)try{a.put(new JSONObject().put("title",r.title).put("url",r.url).put("date",r.date).put("inferred",r.inferred));}catch(Exception ignored){}
    long now=System.currentTimeMillis();pref.edit().putString(s.label+"-rows",a.toString()).putLong(s.label+"-time",now).apply();cache.put(s.label,rows);times.put(s.label,now);
  }
  private static String get(String url)throws IOException{
    if(CampusAnnouncementIndex.official(url,url)==null)throw new IOException("Invalid source");
    HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();c.setConnectTimeout(4500);c.setReadTimeout(4500);c.setInstanceFollowRedirects(false);
    c.setRequestProperty("User-Agent","UniOne Public Announcement Reader");c.setRequestProperty("Accept","text/html");c.setRequestProperty("Cookie","");
    try{if(c.getResponseCode()!=200)throw new IOException("Unavailable");try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>1_500_000)throw new IOException("Too large");out.write(buf,0,n);}return new String(out.toByteArray(),StandardCharsets.UTF_8);}}
    finally{c.disconnect();}
  }
  private void sync(){
    if(loading||closed)return;loading=true;failed.clear();refresh.setText("同步中…");render();final int[] remaining={CampusAnnouncementIndex.SOURCES.length};
    for(CampusAnnouncementIndex.Source s:CampusAnnouncementIndex.SOURCES)workers.execute(()->{
      ArrayList<CampusAnnouncementIndex.Row> received=new ArrayList<>();boolean partial=false;
      try{String html=get(s.url);received.addAll(CampusAnnouncementIndex.parse(s,s.url,html));if(received.isEmpty())throw new IOException("No verified notices");
        String next=CampusAnnouncementIndex.next(s.url,s.url,html);if(!next.isEmpty())try{List<CampusAnnouncementIndex.Row> p=CampusAnnouncementIndex.parse(s,next,get(next));if(p.isEmpty())partial=true;else received.addAll(p);}catch(Exception e){partial=true;}
      }catch(Exception e){partial=true;}
      final boolean uncertain=partial;runOnUiThread(()->{if(closed)return;pref.edit().putBoolean(s.label+"-partial",uncertain).apply();if(uncertain)failed.add(s.label);else {long now=System.currentTimeMillis();fullTimes.put(s.label,now);pref.edit().putLong(s.label+"-full-time",now).apply();}if(!received.isEmpty()){
        LinkedHashMap<String,CampusAnnouncementIndex.Row> merged=new LinkedHashMap<>();for(CampusAnnouncementIndex.Row r:received)merged.put(r.url,r);for(CampusAnnouncementIndex.Row r:cache.getOrDefault(s.label,Collections.emptyList()))merged.putIfAbsent(r.url,r);
        ArrayList<CampusAnnouncementIndex.Row> rows=new ArrayList<>(merged.values());rows.sort((a,b)->b.date.compareTo(a.date));if(rows.size()>120)rows=new ArrayList<>(rows.subList(0,120));save(s,rows);
      }if(--remaining[0]==0){loading=false;refresh.setText("同步");render();}else if(remaining[0]%4==0){render();}});
    });
  }
  private void render(){
    if(list==null)return;
    String selected=source.getSelectedItemPosition()<=0?"":String.valueOf(source.getSelectedItem());
    String q=keyword.getText().toString().trim().toLowerCase(Locale.ROOT);int filter=period.getSelectedItemPosition();
    String since=filter<=0?"":LocalDate.now().minusDays(filter==1?7:filter==2?30:90).toString();
    LinkedHashMap<String,CampusAnnouncementIndex.Row> dedup=new LinkedHashMap<>();
    for(List<CampusAnnouncementIndex.Row> a:cache.values())for(CampusAnnouncementIndex.Row r:a)if((selected.isEmpty()||selected.equals(r.source))&&(since.isEmpty()||r.date.compareTo(since)>=0)&&r.title.toLowerCase(Locale.ROOT).contains(q))dedup.putIfAbsent(r.url,r);
    ArrayList<CampusAnnouncementIndex.Row> results=new ArrayList<>(dedup.values());results.sort((a,b)->b.date.compareTo(a.date));
    status.setText((loading?"同步中 · ":"")+"已缓存 "+cache.size()+"/"+CampusAnnouncementIndex.SOURCES.length+" 来源 · "+results.size()+" 条"+(failed.isEmpty()?"":" · "+failed.size()+" 个未完全同步")+"  ›");
    list.removeAllViews();if(results.isEmpty()){TextView empty=t(loading?"正在读取学校公开公告…":"暂无符合条件的公告",16,MUTED,false);empty.setGravity(Gravity.CENTER);empty.setPadding(0,d(40),0,d(40));add(list,empty,0);return;}
    for(int i=0;i<Math.min(limit,results.size());i++){CampusAnnouncementIndex.Row r=results.get(i);LinearLayout card=column();card.setPadding(d(15),d(12),d(15),d(12));card.setBackground(round(Color.WHITE,17));add(card,t(r.title,16,INK,true),0);add(card,t(r.source+"  ·  "+r.date+(r.inferred?"（链接日期）":""),12,MUTED,false),7);card.setOnClickListener(v->detail(r));card.setOnLongClickListener(v->{copy(r.url);return true;});add(list,card,8);}
    if(results.size()>limit){TextView more=t("显示更多",15,RED,true);more.setGravity(Gravity.CENTER);more.setPadding(0,d(16),0,d(16));more.setOnClickListener(v->{limit+=60;render();});add(list,more,8);}
  }
  private void copy(String url){((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("公告链接",url));Toast.makeText(this,"已复制公开公告链接",Toast.LENGTH_SHORT).show();}
  private void showCoverage(){StringBuilder b=new StringBuilder("仅搜索本页列出的公开官网栏目；并非全校所有部门或校内登录公告。每次最多两页，保留每源120条，日期可能来自链接。\n\n");
    java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("MM-dd HH:mm",Locale.CHINA);
    for(CampusAnnouncementIndex.Source s:CampusAnnouncementIndex.SOURCES){long last=times.getOrDefault(s.label,0L);b.append(s.label).append(" · ").append(last==0?"未读取":f.format(new Date(last))+" · "+cache.getOrDefault(s.label,Collections.emptyList()).size()+"条").append(failed.contains(s.label)?"（本次未完整读取）":"").append(" · 完整读取 ").append(fullTimes.getOrDefault(s.label,0L)==0?"未确认":f.format(new Date(fullTimes.get(s.label)))).append("\n");}
    new AlertDialog.Builder(this).setTitle("覆盖范围及缓存时间").setMessage(b).setPositiveButton("关闭",null).show();
  }
  private void detail(CampusAnnouncementIndex.Row r){
    TextView body=t("正在读取学校原文…",15,INK,false);body.setPadding(d(20),d(8),d(20),d(15));body.setLineSpacing(d(4),1f);ScrollView s=new ScrollView(this);s.addView(body);
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(r.title).setView(s).setNeutralButton("复制链接",(a,b)->copy(r.url)).setPositiveButton("关闭",null).create();dialog.show();
    
    workers.execute(()->{String text="";try{text=CampusAnnouncementIndex.body(get(r.url));}catch(Exception ignored){}final String result=text;runOnUiThread(()->{if(closed||!dialog.isShowing())return;if(result.isEmpty()){body.setText("未能读取原文正文。可复制官方链接；不会显示未经确认的内容。");}else body.setText(result+"\n\n（来源：学校公开官网；图片、附件及原始排版可能未显示）");});});
  }
}
