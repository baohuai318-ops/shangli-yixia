package org.unione.app;

import android.webkit.CookieManager;
import org.json.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

/** Read-only school course announcements, as referenced in GPL-3.0 BigSilverFish/usst-jwgl-client TronClassCourseApi.
 * No verified organization-wide list route exists in that reference, so this never substitutes for platform notices.
 * The caller must supply the exact authenticated current-term roster; no course enumeration or write operation. */
final class SchoolDirectNotices {
    private SchoolDirectNotices(){}
    record Result(JSONArray rows,boolean partial,boolean explicitEmpty){}
    record Course(String id,String title,String url){}
    static String requestUrl(String workUrl){String id=SchoolHomeworkApi.courseId(workUrl);return id.matches("[1-9][0-9]{0,18}")?"https://1906.usst.edu.cn/api/courses/"+id+"/bulletins":null;}
    static List<Course> validateRoster(JSONArray roster)throws Exception{
        if(roster==null||roster.length()<1||roster.length()>50)throw new IOException("invalid or empty roster");List<Course> out=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(int i=0;i<roster.length();i++){JSONObject item=roster.getJSONObject(i);String id=item.getString("id"),title=item.getString("course").trim(),url=item.getString("url");if(requestUrl(url)==null||!id.equals(SchoolHomeworkApi.courseId(url))||!ids.add(id)||title.isBlank()||title.length()>500)throw new IOException("invalid roster item");out.add(new Course(id,title,url));}return List.copyOf(out);
    }
    private static long integer(Object o)throws IOException{if(!(o instanceof Number n))throw new IOException("invalid numeric field");double d=n.doubleValue();if(!Double.isFinite(d)||d!=Math.rint(d)||d<0||d>9007199254740991L)throw new IOException("invalid numeric field");return n.longValue();}
    static Result parse(Course course,String raw)throws Exception{
        if(raw==null||raw.length()>2_000_000)throw new IOException("invalid bulletin response");JSONObject top=new JSONObject(raw);JSONArray items=top.getJSONArray("bulletins");if(items.length()>1000)throw new IOException("too many bulletins");
        boolean partial=false;JSONArray rows=new JSONArray();Set<Long> ids=new HashSet<>();
        if(top.has("total")&&integer(top.opt("total"))!=items.length())partial=true;
        if(top.has("pages")&&integer(top.opt("pages"))>1)partial=true;
        if(top.has("page")&&integer(top.opt("page"))!=1)partial=true;
        for(int i=0;i<items.length();i++){JSONObject item=items.optJSONObject(i);if(item==null){partial=true;continue;}
            try{long id=integer(item.get("id"));if(id<=0||!ids.add(id))throw new IOException("duplicate or invalid bulletin");if(item.has("course_id")&&!course.id.equals(String.valueOf(integer(item.opt("course_id")))))throw new IOException("course mismatch");Object t=item.opt("title");if(!(t instanceof String title)||title.isBlank()||title.trim().length()>500)throw new IOException("invalid title");
                if(item.has("published")&&!(item.opt("published") instanceof Boolean))throw new IOException("unknown publication");if(Boolean.FALSE.equals(item.opt("published")))continue;
                rows.put(new JSONObject().put("id",course.id+"/"+id).put("title",title.trim()).put("course",course.title));
            }catch(Exception e){partial=true;}
        }
        return new Result(rows,partial,!partial&&rows.length()==0);
    }
    static Result readAll(JSONArray verifiedWorkRoster,String auth)throws Exception{
        if(!SchoolDirectRoster.sameSession(auth)||auth.indexOf('\r')>=0||auth.indexOf('\n')>=0)throw new IOException("no school session");List<Course> courses=validateRoster(verifiedWorkRoster);
        ExecutorService pool=Executors.newFixedThreadPool(Math.min(4,courses.size()));long deadline=System.nanoTime()+6_000_000_000L;List<Future<Result>> pending=new ArrayList<>();JSONArray rows=new JSONArray();boolean partial=false;
        try{for(Course course:courses)pending.add(pool.submit(()->read(course,auth,deadline)));
            for(Future<Result> future:pending){try{long remaining=deadline-System.nanoTime();if(remaining<=0&&!future.isDone())throw new TimeoutException();Result r=future.get(Math.max(1,remaining),TimeUnit.NANOSECONDS);partial|=r.partial;for(int i=0;i<r.rows.length();i++)rows.put(r.rows.getJSONObject(i));}catch(InterruptedException cancelled){Thread.currentThread().interrupt();throw cancelled;}catch(Exception e){partial=true;}}
        }finally{for(Future<?> future:pending)future.cancel(true);pool.shutdownNow();}
        if(Thread.currentThread().isInterrupted()||!SchoolDirectRoster.sameSession(auth))throw new IOException("school session changed");return new Result(rows,partial,!partial&&rows.length()==0);
    }
    private static int timeout(long deadline,int cap)throws IOException{long ms=(deadline-System.nanoTime())/1_000_000L;if(ms<1||Thread.currentThread().isInterrupted())throw new IOException("bulletin timeout");return (int)Math.min(ms,cap);}
    private static Result read(Course course,String auth,long deadline)throws Exception{
        String url=requestUrl(course.url);if(url==null||!SchoolDirectRoster.sameSession(auth))throw new IOException("session unavailable");String exact=CookieManager.getInstance().getCookie(url);if(!auth.equals(exact))throw new IOException("cookie scope mismatch");
        HttpsURLConnection conn=(HttpsURLConnection)new URL(url).openConnection();String body;
        try{conn.setConnectTimeout(timeout(deadline,3000));conn.setReadTimeout(timeout(deadline,4000));conn.setUseCaches(false);conn.setInstanceFollowRedirects(false);conn.setRequestMethod("GET");conn.setRequestProperty("Accept","application/json");conn.setRequestProperty("Cookie",exact);
            if(conn.getResponseCode()!=200)throw new IOException("school bulletin unavailable");String ct=conn.getContentType();if(ct==null||!ct.toLowerCase(Locale.ROOT).contains("json"))throw new IOException("non-JSON bulletin");
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1){timeout(deadline,4000);if(out.size()+n>2_000_000)throw new IOException("bulletin response too large");out.write(buffer,0,n);}body=out.toString(StandardCharsets.UTF_8.name());}
        }finally{conn.disconnect();}
        if(!SchoolDirectRoster.sameSession(auth)||!exact.equals(CookieManager.getInstance().getCookie(url)))throw new IOException("school session changed");return parse(course,body);
    }
}
