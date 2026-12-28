package org.unione.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Official public campus information, native UI and an offline-first notice index. */
final class CampusLifeInfo {
    static final String VERIFIED="2026-12-25";
    static final String FOOD_DIRECTORY="https://www.usst.edu.cn/slms/list.htm";
    static final String FOOD_SERVICE="https://zwc.usst.edu.cn/2024/0904/c16757a325807/page.htm";
    static final String FOOD_NEW="https://www.usst.edu.cn/2026/0929/c479a70325/page.htm";
    static final String BUS_LATEST="https://mp.weixin.qq.com/s/mzkMqCpUXD2jljFZ-A_uIg";
    static final String BUS_OLD="https://zwc.usst.edu.cn/2023/1024/c15586a309524/page.htm";
    static final String NOTICE_INDEX="https://zwc.usst.edu.cn/tzgg/list.htm";
    static final String STUDY_SOURCE="https://zwc.usst.edu.cn/2026/1208/c15587a376553/page.htm";
    static final String PRICE_SOURCE="https://zwc.usst.edu.cn/2026/1009/c15587a371538/page.htm";
    private static final String PREFS="public_campus_life_notices";
    private static final ZoneId SHANGHAI=ZoneId.of("Asia/Shanghai");
    private static final ExecutorService NEWS_IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"campus-public-notices");t.setDaemon(true);return t;});
    private static final String[] CAMPUSES={"1100 申江","516 北校区","334 南校区","营口路","复兴路"};
    private CampusLifeInfo(){}

    record Entry(String title,String detail,String sourceLabel,String url){}
    record Notice(String title,String date,String url,String detail,String badge){}

    private static Entry item(String title,String detail,String source,String url){return new Entry(title,detail,source,url);}
    static List<Entry> diningEntries(int campus){return switch(campus){
        case 0 -> List.of(
                item("弘毅苑一楼","申江校区 · 日常营业时间待更新","学校后勤 2026-09-29 · 餐厅名录",FOOD_NEW),
                item("弘毅苑二楼","申江校区 · 日常营业时间待更新","学校后勤 2026-09-29 · 餐厅名录",FOOD_NEW),
                item("拾光食集","申江校区 · 档口及营业时间待更新","学校后勤 2026-09-29 · 餐厅名录",FOOD_NEW));
        case 1 -> List.of(
                item("第一食堂","旧官网导览：早 06:30–09:30 · 午 10:45–13:30 · 晚 16:30–19:30，周六休息。大众餐、面食、川湘菜。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY),
                item("陈香贵 / 海尚烘焙","第一食堂 · 营业时间待更新","学校后勤 2026-09-29",FOOD_NEW),
                item("第二食堂","旧官网导览：早 06:30–09:30 · 午 10:45–13:30 · 晚 16:30–18:30，周日休息。本帮菜、炖菜、面食。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY),
                item("阅餐厅","旧官网导览：午 11:00–13:00（仅教职工）· 晚 16:30–18:30，周六休息。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY),
                item("第五食堂","旧官网导览：早 06:30–09:30 · 午 10:45–13:30 · 晚 16:30–18:30，周日休息。自选大众餐、面食。2024 公示部分档口曾延时至 22:00。","学校食堂导览及 2024-09-04 餐饮服务表",FOOD_SERVICE),
                item("好恬点咪昵餐厅 / 麦当劳","2026 年后勤公告确认两个餐饮点位。旧导览咪昵餐厅为盖浇饭、面食、米粉；品牌当前常规时间未确认。","学校后勤 2026-09-29",FOOD_NEW));
        case 2 -> List.of(
                item("思餐厅一楼 · 大众餐","旧官网导览 06:30–22:00。大众快餐、早点、烤肉饭、面条、水饺馄饨及点心。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY),
                item("思餐厅二楼 · 西餐","旧官网导览 11:00–22:00。沙拉、意面、汤品及东南亚风味。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY),
                item("思餐厅二楼 · 民族/特色餐厅","旧官网导览：早 06:30–09:00 · 午 11:00–13:30 · 晚 16:30–19:00。西北面食、牛羊肉风味。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY),
                item("思餐厅三楼 · 风味餐厅","旧官网导览 11:00–22:00。曾列成都小吃、汉堡、麻辣烫、水饺、瓦罐汤、咖喱饭等档口；品牌可能调整。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY),
                item("思餐厅四楼 · 教工餐厅","旧官网导览 11:00–22:00。教师自选餐、烧腊饭及面食。具体开放对象以现场为准。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY));
        case 3 -> List.of(item("营口路师生餐厅","营口路校区 · 日常营业时间待更新","学校后勤 2026-09-29 · 餐厅名录",FOOD_NEW));
        case 4 -> List.of(
                item("复兴路食堂","旧官网导览：早 06:30–08:45 · 午 11:00–13:30 · 晚 16:30–18:30。大众餐、本帮菜。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY),
                item("学府星空面包房","旧官网导览：早 06:30–08:45 · 午 11:00–13:30 · 晚 16:30–18:30。面包、点心；现行营业情况未核实。","学校食堂导览（页面未标日期）",FOOD_DIRECTORY));
        default -> List.of();
    };}

    static List<Notice> bundledNotices(){return List.of(
            new Notice("元旦放假及本科教学安排","2026-12-17","https://jwc.usst.edu.cn/2026/1217/c10239a377260/page.htm","2027 年 1 月 1–3 日放假。1 月 2 日重修班、辅修、微专业等课程仍按通知正常上课。","1月1–3日"),
            new Notice("开放专用和通宵自修教室","2026-12-07",STUDY_SOURCE,"专用：一教136、四教204、乐学楼104。通宵：一教100、105，21:00–次日07:00。公告有效至 2027-01-21。","备考"),
            new Notice("2027 年大学生基本医保缴费通知","2026-11-25","https://zwc.usst.edu.cn/2026/1126/c15587a375671/page.htm","校内集中缴费截止 2026-12-13，已结束；校方公告注明共济缴费结果预计 12 月 30 日起可通过随申办查询。补办及待遇以正式政策为准。","集中期已结束"),
            new Notice("思餐厅部分楼层营业临时调整","2026-11-05","https://zwc.usst.edu.cn/2026/1105/c15587a374243/page.htm","11 月 6–7 日配合食育展示活动曾临时调营业，已结束，不是今天的营业安排。","历史公告"),
            new Notice("学生宿区后勤服务收费一览","2026-10-09",PRICE_SOURCE,"宿舍用电 0.636 元/度（全校区）。1100 校区空调租赁半年 260 元/台、一年 480 元/台、两年 940 元/台、三年 1260 元/台、四年 1520 元/台。516/334 三年 1200、四年 1500，其余档相同。此为收费表，不是个人余额。","校方价格表"),
            new Notice("新学期校车安排","2026-09-22",BUS_LATEST,"后勤官网已列出本学期正式校车安排，正文在微信公告中，本次未能公开核验时刻表。旧时刻表仅供历史参考。","时刻待核")
    );}

    static String studyStatus(LocalDate date){
        if(date.isBefore(LocalDate.of(2026,12,7)))return "尚未到公告生效日";
        if(date.isAfter(LocalDate.of(2027,1,21)))return "公告已过有效期，请勿当作现行安排";
        return "公告有效期内 · 不代表实时座位";
    }

    static View diningView(Activity a){
        LinearLayout root=column(a);TextView warning=label(a,"校园食堂导览",13,muted(a),false);root.addView(warning);
        TextView freshness=label(a,"资料核验于 "+VERIFIED+" · 营业以现场为准",12,muted(a),false);root.addView(freshness);
        HorizontalScrollView tabs=new HorizontalScrollView(a);tabs.setHorizontalScrollBarEnabled(false);LinearLayout choices=new LinearLayout(a);choices.setOrientation(LinearLayout.HORIZONTAL);tabs.addView(choices);root.addView(tabs,-1,-2);
        ScrollView scroll=new ScrollView(a);LinearLayout cards=column(a);scroll.addView(cards);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        List<TextView> pills=new ArrayList<>();
        for(int i=0;i<CAMPUSES.length;i++){
            final int selected=i;TextView chip=label(a,CAMPUSES[i],13,ink(a),true);chip.setGravity(Gravity.CENTER);chip.setPadding(dp(a,12),dp(a,10),dp(a,12),dp(a,10));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,dp(a,8),dp(a,7),dp(a,8));choices.addView(chip,lp);pills.add(chip);
            chip.setOnClickListener(v->displayDining(a,cards,scroll,pills,selected));
        }
        displayDining(a,cards,scroll,pills,0);return root;
    }
    private static void displayDining(Activity a,LinearLayout cards,ScrollView scroll,List<TextView> pills,int selected){
        for(int i=0;i<pills.size();i++){TextView p=pills.get(i);p.setBackground(round(a,i==selected?accent(a):0xfff3f0f2,20));p.setTextColor(i==selected?Color.WHITE:ink(a));}
        cards.removeAllViews();
        if(selected==0)cards.addView(label(a,"申江校区 · 日常营业时间待更新",13,muted(a),false));
        for(Entry e:diningEntries(selected))addCard(a,cards,e.title,e.detail,e.sourceLabel,e.url);
        scroll.scrollTo(0,0);
    }

    static View busView(Activity a){
        LinearLayout root=column(a);ScrollView scroll=new ScrollView(a);LinearLayout body=column(a);scroll.addView(body);root.addView(scroll,-1,-1);
        addCard(a,body,"2026 秋季新学期校车安排","后勤官网发布于 2026-09-22。最新正式时刻表位于校方微信公告，本次公开访问未能核验正文，暂不显示推测发车时间。", "后勤官网 · 标题核验 "+VERIFIED,BUS_LATEST);
        addCard(a,body,"乘车前请核对最新班次","假期及临时停运由学校另行通知。旧表注明工作日运行、凭一卡通乘车，但新学期安排可能已调整。","学校后勤公开历史时刻表",BUS_OLD);
        TextView expand=action(a,"展开历史参考表（非现行）");body.addView(expand,-1,-2);LinearLayout history=column(a);history.setVisibility(View.GONE);body.addView(history,-1,-2);
        expand.setOnClickListener(v->{boolean open=history.getVisibility()!=View.VISIBLE;history.setVisibility(open?View.VISIBLE:View.GONE);expand.setText(open?"收起历史参考表":"展开历史参考表（非现行）");});
        addCard(a,history,"历史早晚班 · 地铁接驳","旧表早班：延吉中路 5 号口 07:15 → 爱国路 2 号口 07:30 → 334 大门 07:35 → 580 大门 07:40 → 1100 大门 07:50。\n旧表晚班：334 大门 17:10 → 580 大门 17:15 → 1100 大门 17:25 → 延吉中路 17:40 → 爱国路 17:55。","旧网页标注 2024-03-28；2026 现行未确认",BUS_OLD);
        addCard(a,history,"历史环线 · 军工路—营口路","站序：334转盘 → 516大门 → 1100大门 → 营口路教学楼 → 334转盘。\n1班 07:20 / 07:25 / 07:30 / 07:45 / 08:00\n2班 09:20 / 09:25 / 09:30 / 09:45 / 10:00\n3班 12:20 / 12:25 / 12:30 / 12:45 / 13:00\n4班 17:00 / 17:05 / 17:10 / 17:25 / 17:40","旧网页写 9月15日起、未注明年份；不能用作当前时刻",BUS_OLD);
        return root;
    }

    static View studyView(Activity a){
        ScrollView scroll=new ScrollView(a);LinearLayout body=column(a);scroll.addView(body);
        addCard(a,body,"期末专用 / 通宵自修教室",studyStatus(LocalDate.now(SHANGHAI))+"\n2026-12-07 至 2027-01-21。正常开放时间以教学楼管理为准。","教务处、后勤管理处 · 2026-12-07",STUDY_SOURCE);
        addCard(a,body,"专用自修教室","516 校区：一教 136\n334 校区：四教 204\n1100 校区：乐学楼 104\n开放时间同教学楼日常开放时间。","学校期末专项通知",STUDY_SOURCE);
        addCard(a,body,"通宵自修教室","516 校区：一教 100、一教 105\n21:00–次日 07:00。不是实时座位查询，现场请保持安静。","学校期末专项通知",STUDY_SOURCE);
        return scroll;
    }

    static View noticesView(Activity a){
        LinearLayout root=column(a);TextView status=label(a,"离线整理资料 · 核验于 "+VERIFIED,12,muted(a),false);root.addView(status);
        LinearLayout cards=column(a);
        SharedPreferences prefs=a.getSharedPreferences(PREFS,Context.MODE_PRIVATE);List<Notice> cached=readCache(prefs);long fetched=prefs.getLong("checked",0);
        if(!cached.isEmpty()&&fetched>0)status.setText("上次公开标题列表更新："+formatTime(fetched)+" · 正文离线整理");
        displayNotices(a,cards,mergeNotices(cached));
        final boolean[] busy={false};Runnable update=()->{
            if(busy[0])return;busy[0]=true;status.setText("正在更新后勤公开公告… · 可继续浏览");
            NEWS_IO.execute(()->{
                List<Notice> latest=null;try{latest=fetchNotices();}catch(Exception ignored){}
                List<Notice> result=latest;long now=System.currentTimeMillis();if(result!=null&&!result.isEmpty())saveCache(prefs,result,now);
                a.runOnUiThread(()->{
                    if(a.isDestroyed()||a.isFinishing())return;busy[0]=false;
                    if(result==null||result.isEmpty()){
                        long previous=prefs.getLong("checked",0);status.setText("更新失败，保留"+(previous>0?"上次公开列表（"+formatTime(previous)+"）":"离线核验资料（"+VERIFIED+"）"));
                    }else{status.setText("公开标题列表更新："+formatTime(now)+" · 新公告正文未必已整理");displayNotices(a,cards,mergeNotices(result));}
                });
            });
        };
        PullRefreshScroll scroll=new PullRefreshScroll(a,()->!busy[0]&&!a.isDestroyed()&&!a.isFinishing(),update,"\u5237\u65b0\u516c\u544a\u5217\u8868");
        scroll.addView(cards);FrameLayout refreshPage=new FrameLayout(a);
        refreshPage.addView(scroll.indicator(),new FrameLayout.LayoutParams(-1,scroll.indicatorHeight(),Gravity.TOP));
        refreshPage.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        root.addView(refreshPage,new LinearLayout.LayoutParams(-1,0,1));
        if(fetched<=0||System.currentTimeMillis()-fetched>300000)update.run();return root;
    }

    static List<Notice> mergeNotices(List<Notice> publicIndex){
        LinkedHashMap<String,Notice> merged=new LinkedHashMap<>();
        for(Notice n:bundledNotices())merged.put(n.url,n);
        if(publicIndex!=null)for(Notice n:publicIndex){
            if(merged.containsKey(n.url))continue;
            String normalized=normalizeTitle(n.title);boolean duplicate=merged.values().stream().anyMatch(x->normalizeTitle(x.title).equals(normalized));
            if(!duplicate)merged.put(n.url,n);
        }
        List<Notice> rows=new ArrayList<>(merged.values());rows.sort(Comparator.comparing(Notice::date).reversed());return rows;
    }
    static String normalizeTitle(String input){return input.replaceAll("[\\s　]|关于|的通知","");}
    private static void displayNotices(Activity a,LinearLayout cards,List<Notice> rows){
        cards.removeAllViews();for(Notice n:rows)addCard(a,cards,n.title,n.detail.isEmpty()?"":n.detail,
                "学校公告 · "+n.date+(n.badge.isEmpty()?"":" · "+n.badge),n.url);
    }

    /** Current official public index; no account, login, WebView or private session. */
    static List<Notice> fetchNotices()throws Exception{
        HttpsURLConnection conn=(HttpsURLConnection)new URL(NOTICE_INDEX).openConnection();conn.setConnectTimeout(4500);conn.setReadTimeout(4500);conn.setInstanceFollowRedirects(false);conn.setRequestMethod("GET");
        conn.setUseCaches(false);conn.setRequestProperty("Accept","text/html");conn.setRequestProperty("Cookie","");
        try{
            if(conn.getResponseCode()!=200)throw new IllegalStateException("public notice index unavailable");
            ByteArrayOutputStream content=new ByteArrayOutputStream();try(InputStream in=conn.getInputStream()){
                byte[] buffer=new byte[8192];int read,total=0;long deadline=System.nanoTime()+10_000_000_000L;while((read=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new IllegalStateException("notice deadline");total+=read;if(total>1048576)throw new IllegalStateException("oversized notice list");content.write(buffer,0,read);}
            }return parseNoticeList(new String(content.toByteArray(),StandardCharsets.UTF_8));
        }finally{conn.disconnect();}
    }
    private static final Pattern NEWS_ITEM=Pattern.compile("(?is)<li\\b[^>]*class=['\"][^'\"]*\\bnews\\b[^'\"]*['\"][^>]*>(.*?)</li>");
    private static final Pattern LINK=Pattern.compile("(?is)<span\\b[^>]*class=['\"][^'\"]*news_title[^'\"]*['\"][^>]*>\\s*<a\\b[^>]*href=['\"]([^'\"]+)['\"][^>]*>(.*?)</a>");
    private static final Pattern DATE=Pattern.compile("(?is)<span\\b[^>]*class=['\"][^'\"]*news_meta[^'\"]*['\"][^>]*>\\s*(20[0-9]{2}-[0-9]{2}-[0-9]{2})\\s*</span>");
    static List<Notice> parseNoticeList(String html){
        List<Notice> rows=new ArrayList<>();Set<String> seen=new java.util.HashSet<>();if(html==null||html.length()>1048576)return rows;
        Matcher entries=NEWS_ITEM.matcher(html);while(entries.find()&&rows.size()<20){String block=entries.group(1);Matcher link=LINK.matcher(block),date=DATE.matcher(block);if(!link.find()||!date.find())continue;
            String title=plain(link.group(2));String url=officialNoticeUrl(link.group(1));if(title.isEmpty()||title.length()>250||url.isEmpty()||!relevant(title)||!seen.add(url))continue;
            String day=date.group(1);try{LocalDate.parse(day);}catch(Exception invalid){continue;}
            rows.add(new Notice(title,day,url,"","仅标题已核验"));
        }return rows;
    }
    private static boolean relevant(String title){return !title.contains("报修")&&!title.contains("聘用")&&!title.contains("续聘")&&title.matches("(?s).*(后勤|宿区|宿舍|食堂|餐厅|伙食|校车|班车|自修|自习|医保|医疗保险|供电|电费|空调|门诊|开放|假期|快递|洗浴|节假日|元旦).*");}
    private static String officialNoticeUrl(String raw){
        try{URI base=URI.create(NOTICE_INDEX),u=base.resolve(plain(raw));String host=u.getHost();
            if(!"https".equals(u.getScheme())||u.getRawUserInfo()!=null||host==null||(u.getPort()!=-1&&u.getPort()!=443))return "";
            if(!host.equals("zwc.usst.edu.cn")&&!host.equals("www.usst.edu.cn")&&!host.equals("mp.weixin.qq.com"))return "";
            return u.toASCIIString();
        }catch(Exception ignored){return "";}
    }
    private static String plain(String html){
        String s=html.replaceAll("(?is)<[^>]*>","").replace("&nbsp;"," ").replace("&amp;","&").replace("&quot;","\"").replace("&#39;","'").replace("&lt;","<").replace("&gt;",">");
        Matcher m=Pattern.compile("&#(x[0-9a-fA-F]+|[0-9]+);").matcher(s);StringBuffer out=new StringBuffer();while(m.find()){
            try{String code=m.group(1);int value=code.startsWith("x")?Integer.parseInt(code.substring(1),16):Integer.parseInt(code);m.appendReplacement(out,Matcher.quoteReplacement(new String(Character.toChars(value))));}catch(Exception invalid){m.appendReplacement(out,Matcher.quoteReplacement(m.group()));}
        }m.appendTail(out);return out.toString().replaceAll("\\s+"," ").trim();
    }
    static void savePublicCache(Context c,List<Notice> items,long now){if(items!=null&&!items.isEmpty())saveCache(c.getSharedPreferences(PREFS,Context.MODE_PRIVATE),items,now);}
    private static void saveCache(SharedPreferences prefs,List<Notice> items,long now){
        try{JSONArray json=new JSONArray();for(Notice n:items)json.put(new JSONObject().put("title",n.title).put("date",n.date).put("url",n.url));prefs.edit().putString("rows",json.toString()).putLong("checked",now).apply();}catch(Exception ignored){}
    }
    private static List<Notice> readCache(SharedPreferences prefs){
        List<Notice> rows=new ArrayList<>();try{JSONArray array=new JSONArray(prefs.getString("rows","[]"));for(int i=0;i<array.length()&&i<20;i++){
            JSONObject n=array.getJSONObject(i);String title=n.optString("title"),url=officialNoticeUrl(n.optString("url")),date=n.optString("date");if(!title.isBlank()&&!url.isEmpty()&&relevant(title)&&!date.isBlank())rows.add(new Notice(title,date,url,"","仅标题已核验"));}
        }catch(Exception ignored){}return rows;
    }
    private static String formatTime(long millis){return DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(SHANGHAI).format(Instant.ofEpochMilli(millis));}

    static void showDining(Activity a){show(a,"食堂导览",diningView(a));}
    static void showBus(Activity a){show(a,"校车时刻",busView(a));}
    static void showStudy(Activity a){show(a,"期末自习",studyView(a));}
    static void showNotices(Activity a){show(a,"生活公告",noticesView(a));}
    private static void show(Activity a,String name,View content){
        Dialog dialog=new Dialog(a);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=column(a);panel.setBackground(round(a,Color.WHITE,26));panel.setPadding(dp(a,18),dp(a,13),dp(a,18),dp(a,14));
        LinearLayout top=new LinearLayout(a);top.setGravity(Gravity.CENTER_VERTICAL);TextView title=label(a,name,21,ink(a),true);top.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=action(a,"关闭");close.setPadding(dp(a,13),dp(a,9),dp(a,13),dp(a,9));top.addView(close,-2,-2);close.setOnClickListener(v->dialog.dismiss());panel.addView(top,-1,-2);
        panel.addView(content,new LinearLayout.LayoutParams(-1,0,1));dialog.setContentView(panel);dialog.show();Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));w.setLayout((int)(a.getResources().getDisplayMetrics().widthPixels*.94),(int)(a.getResources().getDisplayMetrics().heightPixels*.84));}
    }
    private static LinearLayout column(Context c){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private static int dp(Context c,int n){return (int)(n*c.getResources().getDisplayMetrics().density+.5f);}
    private static int ink(Context c){return c.getColor(R.color.ink);}private static int muted(Context c){return c.getColor(R.color.muted);}private static int accent(Context c){return c.getColor(R.color.accent);}
    private static GradientDrawable round(Context c,int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    private static TextView label(Context c,String value,int size,int color,boolean bold){TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(c,2),1);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private static TextView action(Context c,String text){TextView t=label(c,text,13,accent(c),true);t.setGravity(Gravity.CENTER);t.setBackground(round(c,0xfff8edef,18));t.setPadding(dp(c,9),dp(c,10),dp(c,9),dp(c,10));return t;}
    private static void addCard(Activity a,LinearLayout parent,String title,String detail,String source,String url){
        LinearLayout card=column(a);card.setBackground(round(a,0xfff8f6f8,18));card.setPadding(dp(a,13),dp(a,13),dp(a,13),dp(a,12));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(a,7),0,dp(a,7));
        card.addView(label(a,title,16,ink(a),true));if(detail!=null&&!detail.isBlank()){TextView d=label(a,detail,14,ink(a),false);d.setPadding(0,dp(a,6),0,0);card.addView(d);}
        TextView meta=label(a,source,11,muted(a),false);meta.setPadding(0,dp(a,7),0,0);card.addView(meta);parent.addView(card,p);
        // No surprise desktop webpage. The verified source address is available
        // on long press for students who explicitly need to copy an公告 link.
        if(url!=null&&!url.isBlank()){card.setOnLongClickListener(v->{ClipboardManager clipboard=(ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText("学校公告地址",url));Toast.makeText(a,"已复制公告地址",Toast.LENGTH_SHORT).show();return true;}return false;});}
    }
}
