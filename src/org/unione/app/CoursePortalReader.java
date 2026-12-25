package org.unione.app;


import android.webkit.CookieManager;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

/** Read-only course portal. Endpoint semantics referenced from BigSilverFish/usst-jwgl-client (GPL-3.0): TronClassCourseApi, ChaoXingCourseDetailClient, ChaoXingHtmlParser. No writes, tracking or credential persistence. */
final class CoursePortalReader {
    record Row(String heading,String detail){}
    static String schoolUrl(String course,String tab){
        String id=SchoolHomeworkApi.courseId(course);if(!id.matches("[1-9][0-9]{0,18}"))return null;
        String base="https://1906.usst.edu.cn/api/";
        return switch(tab){case "modules","activities","bulletins"->base+"courses/"+id+"/"+tab;case "members"->base+"course/"+id+"/enrollments";default->null;};
    }
    static String cxUrl(String course,String tab){
        CxDirectWorkList.Identity i=CxDirectWorkList.courseIdentity(course);if(i==null)return null;
        return switch(tab){case "chapters"->CxDirectWorkList.studentCourse(course);case "exams"->"https://mooc1.chaoxing.com/mooc-ans/mooc2/exam/exam-list?courseid="+i.course()+"&clazzid="+i.clazz()+"&personid="+i.cpi();default->null;};
    }
    static String session(String course){return CookieManager.getInstance().getCookie(course);}
    static boolean unchanged(String course,String previous){return previous!=null&&!previous.isBlank()&&previous.equals(session(course));}
    static List<Row> read(boolean school,String course,String tab,String previous)throws Exception{
        String url=school?schoolUrl(course,tab):cxUrl(course,tab);if(url==null||!unchanged(course,previous))throw new IOException("session missing");
        String cookie=session(url);if(cookie==null||cookie.isBlank()||cookie.indexOf('\r')>=0||cookie.indexOf('\n')>=0)throw new IOException("session missing");
        HttpsURLConnection conn=(HttpsURLConnection)new URL(url).openConnection();String content;
        try{conn.setRequestMethod("GET");conn.setConnectTimeout(4000);conn.setReadTimeout(5000);conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setRequestProperty("Cookie",cookie);conn.setRequestProperty("Accept",school?"application/json":"text/html,application/xhtml+xml");
            if(!school){CxDirectWorkList.Identity i=CxDirectWorkList.courseIdentity(course);conn.setRequestProperty("Referer","https://mooc1.chaoxing.com/visit/interaction?courseid="+i.course()+"&clazzid="+i.clazz()+"&personid="+i.cpi());}
            if(conn.getResponseCode()!=200)throw new IOException("request failed");String ct=conn.getContentType();if(ct==null||!ct.toLowerCase(Locale.ROOT).contains(school?"json":"html"))throw new IOException("wrong response");
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;long deadline=System.nanoTime()+5_000_000_000L;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline||out.size()+n>3_000_000)throw new IOException("response too large or slow");out.write(b,0,n);}content=out.toString(StandardCharsets.UTF_8.name());}
        }finally{conn.disconnect();}
        if(!unchanged(course,previous)||!cookie.equals(session(url)))throw new IOException("session changed");
        return school?parseSchool(tab,SchoolHomeworkApi.courseId(course),content):parseCx(tab,content);
    }
    private static String plain(String v){
        if(v==null||v.length()>500_000)return "";
        String trimmed=v.replaceAll("(?is)<(script|style|iframe|object|embed|template)\\b[^>]*>.*?</\\1\\s*>","")
                .replaceAll("(?is)</?(?:br|p|div|li|tr|h[1-6])\\b[^>]*>","\n").replaceAll("(?s)<[^>]*>","");
        Matcher m=Pattern.compile("&(?:#([0-9]{1,7})|#x([0-9A-Fa-f]{1,6})|(amp|apos|quot|lt|gt|nbsp));").matcher(trimmed);StringBuffer b=new StringBuffer();
        while(m.find()){String decoded=m.group();try{if(m.group(1)!=null||m.group(2)!=null){int cp=m.group(1)!=null?Integer.parseInt(m.group(1)):Integer.parseInt(m.group(2),16);if(Character.isValidCodePoint(cp)&&!Character.isISOControl(cp)&&!(cp>=0xd800&&cp<=0xdfff))decoded=new String(Character.toChars(cp));}else decoded=switch(m.group(3)){case "amp"->"&";case "apos"->"'";case "quot"->"\"";case "lt"->"<";case "gt"->">";case "nbsp"->" ";default->decoded;};}catch(RuntimeException ignored){}m.appendReplacement(b,Matcher.quoteReplacement(decoded));}m.appendTail(b);
        return b.toString().replaceAll("\\n{3,}","\n\n").trim();
    }
    private static String val(JSONObject o,String key){Object value=o.opt(key);return value instanceof String s?plain(s):"";}
    private static String activityType(String t){return switch(t){case "homework"->"作业";case "exam","quiz","classroom_exam"->"测验 / 考试";case "forum","discussion","group_discuss"->"讨论";case "material","page","scorm","slide"->"课件";case "online_video","lesson","audio"->"课程资源";default->"课程活动";};}
    static List<Row> parseSchool(String tab,String id,String raw)throws Exception{
        JSONArray items=new JSONObject(raw).getJSONArray(tab.equals("members")?"enrollments":tab);if(items.length()>2000)throw new IOException("too many rows");List<Row> rows=new ArrayList<>();
        for(int n=0;n<items.length();n++){
            JSONObject o=items.getJSONObject(n);String heading,detail="";
            switch(tab){
                case "modules"->{if(o.optInt("is_hidden",0)!=0||Boolean.TRUE.equals(o.opt("is_hidden")))continue;heading=val(o,"name");JSONArray sub=o.optJSONArray("syllabuses");if(sub!=null){List<String> names=new ArrayList<>();for(int j=0;j<sub.length();j++){JSONObject section=sub.optJSONObject(j);if(section!=null){String name=val(section,"name");if(!name.isBlank())names.add(name);}}detail=String.join("\n",names);}}
                case "activities"->{if(!(o.opt("published") instanceof Boolean))throw new IOException("publication unknown");if(!Boolean.TRUE.equals(o.opt("published")))continue;String returned=o.optString("course_id");if(!returned.equals(id))throw new IOException("course mismatch");heading=val(o,"title");detail=activityType(o.optString("type"));String date=val(o,"end_time");if(!date.isBlank())detail+=" · "+date;JSONArray files=o.optJSONArray("uploads");if(files!=null)for(int j=0;j<files.length();j++){JSONObject f=files.optJSONObject(j);if(f!=null&&!Boolean.TRUE.equals(f.opt("deleted"))&&Boolean.TRUE.equals(f.opt("allow_download"))){String name=val(f,"name");if(!name.isBlank())detail+="\n"+name;}}}
                case "bulletins"->{heading=val(o,"title");detail=val(o,"content");}
                case "members"->{JSONObject u=o.optJSONObject("user");if(u==null)throw new IOException("unexpected member");heading=val(u,"name");JSONArray roles=o.optJSONArray("roles");if(roles!=null)for(int j=0;j<roles.length();j++){String role=roles.optString(j);if(role.equals("instructor")){detail="任课教师";break;}if(role.equals("ta"))detail="助教";if(role.equals("student")&&detail.isBlank())detail="学生";}}
                default->throw new IOException("unknown tab");
            }
            if(heading.isBlank()||heading.length()>500)throw new IOException("missing item title");if(detail.length()>20000)detail=detail.substring(0,20000)+"…";rows.add(new Row(heading,detail));
        }
        return List.copyOf(rows);
    }
    static List<Row> parseCx(String tab,String html)throws Exception{
        if(html==null||html.length()>3_000_000)throw new IOException("invalid html");List<Row> rows=new ArrayList<>();
        if(tab.equals("chapters")){
            Pattern p=Pattern.compile("(?is)class=\"chapter_item\"[^>]*?id=\"cur([0-9]+)\"[^>]*?title=\"([^\"]+)\"");Matcher m=p.matcher(html);Set<String> ids=new HashSet<>();while(m.find()){String name=plain(m.group(2));if(name.isBlank()||!ids.add(m.group(1)))throw new IOException("invalid chapter");rows.add(new Row(name,""));}
        }else if(tab.equals("exams")){
            Matcher m=Pattern.compile("(?is)<li>(.*?)</li>").matcher(html);while(m.find()){String body=m.group(1);Matcher t=Pattern.compile("(?is)<p class=\"overHidden2[^\"]*\"[^>]*>(.*?)</p>").matcher(body);if(!t.find())continue;String title=plain(t.group(1));Matcher status=Pattern.compile("(?is)<p class=\"status[^\"]*\"[^>]*>(.*?)</p>").matcher(body);String state=status.find()?plain(status.group(1)):"";if(title.isBlank())throw new IOException("invalid exam");rows.add(new Row(title,state));}
        }else throw new IOException("unknown tab");
        if(rows.isEmpty())throw new IOException("no verified list");return List.copyOf(rows);
    }
}
