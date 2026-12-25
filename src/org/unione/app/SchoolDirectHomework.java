package org.unione.app;

import android.webkit.CookieManager;
import org.json.JSONArray;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;

/** Read-only native fast path for the already observed, authenticated school list API.
 * The normal TLS stack and exact-origin URL validation are mandatory. No redirects,
 * persistent credentials, submission requests, or simulated success. Shared in-flight
 * reads use the same account/session; completed results are not cached here.
 */
final class SchoolDirectHomework {
    private static final int LIMIT=4_000_000;
    private static final ExecutorService IO=Executors.newFixedThreadPool(4);
    private static final ConcurrentHashMap<Key,FutureTask<String>> PENDING=new ConcurrentHashMap<>();
    private record Key(String url,String cookie){}
    record Result(JSONArray rows,boolean partial,boolean explicitEmpty){}
    private SchoolDirectHomework(){}
    static Future<?> run(Runnable r){return IO.submit(r);}
    static String cookie(String source){String url=SchoolHomeworkApi.requestUrl(source,1);if(url==null)return null;return CookieManager.getInstance().getCookie(url);}
    static boolean sameSession(String source,String cookie){try{return cookie!=null&&!cookie.isBlank()&&cookie.equals(cookie(source));}catch(RuntimeException unavailable){return false;}}
    private static int integer(Object o) throws IOException {if(!(o instanceof Number n))throw new IOException("missing numeric field");double d=n.doubleValue();if(!Double.isFinite(d)||d<0||d!=Math.rint(d)||d>Integer.MAX_VALUE)throw new IOException("invalid numeric field");return (int)d;}
    private static boolean validId(Object o){if(!(o instanceof Number n))return false;double d=n.doubleValue();return Double.isFinite(d)&&d>0&&d==Math.rint(d)&&d<=9007199254740991L;}
    private static String deadline(Object value) throws IOException {if(value==JSONObject.NULL)return "";if(!(value instanceof String s)||!s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:[.][0-9]{1,9})?(?:Z|[+-][0-9]{2}:[0-9]{2})"))throw new IOException("invalid date");try{return OffsetDateTime.parse(s).toInstant().toString();}catch(Exception e){throw new IOException("invalid date");}}
    static JSONObject parsePage(String raw,int wanted) throws Exception {
        if(raw==null||raw.length()>LIMIT||wanted<1||wanted>SchoolHomeworkApi.MAX_PAGES)throw new IOException("invalid response");
        JSONObject data=new JSONObject(raw);JSONArray items=data.getJSONArray("homework_activities");int page=integer(data.get("page")),pages=integer(data.get("pages")),total=integer(data.get("total"));
        int size=SchoolHomeworkApi.PAGE_SIZE;
        if(page!=wanted||items.length()>size)throw new IOException("unexpected page");
        long expectedPages=((long)total+size-1)/size;int count=Math.min(size,Math.max(0,total-(page-1)*size));
        boolean partial=(total==0?(pages!=0&&pages!=1||page!=1):pages!=expectedPages||page>pages)||items.length()!=count||pages>SchoolHomeworkApi.MAX_PAGES;
        int invalid=0;Map<String,Integer> titles=new HashMap<>();List<JSONObject> candidates=new ArrayList<>();
        for(int i=0;i<items.length();i++){
            JSONObject item=items.optJSONObject(i);if(item==null||!(item.opt("published") instanceof Boolean published)||!(item.opt("type") instanceof String type)||type.isEmpty()){invalid++;continue;}
            if(!published||!"homework".equals(type))continue;
            Object t=item.opt("title");if(!(t instanceof String title)||title.trim().isEmpty()||title.trim().length()>500){invalid++;continue;}title=title.trim();titles.merge(title,1,Integer::sum);
            try{if(!validId(item.opt("id"))||!(item.opt("submitted") instanceof Boolean submitted))throw new IOException("invalid homework");
                candidates.add(new JSONObject().put("title",title).put("status",submitted?"已交":"未交").put("deadline",deadline(item.opt("deadline"))));
            }catch(Exception e){invalid++;}
        }
        JSONArray rows=new JSONArray();for(JSONObject row:candidates)if(titles.get(row.getString("title"))==1)rows.put(row);
        partial|=invalid>0||titles.values().stream().anyMatch(c->c>1);
        return new JSONObject().put("rows",rows).put("total",total).put("pages",pages).put("partial",partial).put("explicitEmpty",page==1&&total==0&&!partial).put("hasMore",page<pages);
    }
    static Result readAll(String source,String session) throws Exception {
        if(session==null||session.isBlank()||session.indexOf('\r')>=0||session.indexOf('\n')>=0)throw new IOException("no session");
        final long deadline=System.nanoTime()+5_000_000_000L;return aggregate(page->{if(Thread.currentThread().isInterrupted()||!sameSession(source,session))throw new IOException("session changed");return readPage(source,page,session,deadline);});
    }
    static JSONObject readDetail(String source,String session,String title)throws Exception{
        if(title==null||title.isBlank()||session==null||session.isBlank())throw new IOException("missing session or title");
        final long deadline=System.nanoTime()+5_000_000_000L;JSONObject match=null;int count=0,expectedTotal=-1,expectedPages=-1;
        for(int page=1;page<=SchoolHomeworkApi.MAX_PAGES;page++){
            if(Thread.currentThread().isInterrupted()||!sameSession(source,session))throw new IOException("session changed");
            String raw=readPage(source,page,session,deadline);JSONObject validated=parsePage(raw,page);
            if(validated.getBoolean("partial"))throw new IOException("incomplete school list");int total=validated.getInt("total"),pages=validated.getInt("pages");
            if(expectedTotal<0){expectedTotal=total;expectedPages=pages;}else if(expectedTotal!=total||expectedPages!=pages)throw new IOException("list changed");
            JSONArray items=new JSONObject(raw).getJSONArray("homework_activities");for(int i=0;i<items.length();i++){
                JSONObject item=items.optJSONObject(i);if(item==null||!Boolean.TRUE.equals(item.opt("published"))||!"homework".equals(item.opt("type"))||!title.trim().equals(item.optString("title").trim()))continue;
                count++;if(count>1)throw new IOException("duplicate title");match=item;
            }
            if(!validated.getBoolean("hasMore"))break;
        }
        if(count!=1||match==null)throw new IOException("homework not found");
        JSONObject data=match.optJSONObject("data");Object description=data==null?null:data.opt("description");List<String> notes=new ArrayList<>();String body="";
        if(description instanceof String html&&html.length()<=250000){
            // No WebView, links or network image loading. Only return plain text.
            String safe=html.replaceAll("(?is)<(script|style|iframe|object|embed|template|noscript|svg|math|textarea)\\b[^>]*>.*?</\\1\\s*>","");
            body=android.text.Html.fromHtml(safe,android.text.Html.FROM_HTML_MODE_LEGACY).toString().replace('\u00a0',' ').replaceAll("\\n{3,}","\n\n").trim();
            if(body.length()>20000){body=body.substring(0,20000);notes.add("作业正文过长，当前仅显示前 20000 个字符。");}
        }else if(description!=JSONObject.NULL)notes.add("学校未提供可读取的作业正文。");
        JSONArray files=new JSONArray(),uploads=match.optJSONArray("uploads");Set<Long> seen=new HashSet<>();
        if(uploads==null)notes.add("学校未提供可确认的附件列表。");else for(int i=0;i<uploads.length();i++){
            JSONObject file=uploads.optJSONObject(i);if(file==null||!Boolean.TRUE.equals(file.opt("allow_download"))||Boolean.TRUE.equals(file.opt("deleted"))||!validId(file.opt("reference_id")))continue;
            Object n=file.opt("name");if(!(n instanceof String name))continue;name=name.trim();if(name.isEmpty()||name.length()>255||name.equals(".")||name.equals("..")||name.matches("(?s).*[\\\\/\\x00-\\x1f].*"))continue;
            long rid=((Number)file.opt("reference_id")).longValue();if(seen.add(rid))files.put(new JSONObject().put("name",name).put("url","https://1906.usst.edu.cn/api/uploads/reference/"+rid+"/blob"));
        }
        JSONObject result=new JSONObject().put("body",body).put("files",files).put("status",Boolean.TRUE.equals(match.opt("submitted"))?"已交":"未交").put("failure",String.join(" ",notes));
        if(data!=null&&data.opt("allow_retract") instanceof Boolean b)result.put("allowRetract",b);if(match.opt("enable_edit") instanceof Boolean b)result.put("enableEdit",b);return result;
    }
    @FunctionalInterface interface Reader{String page(int n)throws Exception;}
    static Result aggregate(Reader reader)throws Exception{
        int total=-1,pages=-1;boolean partial=false,empty=false;Map<String,JSONObject> all=new LinkedHashMap<>();Set<String> duplicates=new HashSet<>();
        for(int page=1;page<=SchoolHomeworkApi.MAX_PAGES;page++){
            JSONObject obs=parsePage(reader.page(page),page);int t=obs.getInt("total"),p=obs.getInt("pages");if(total<0){total=t;pages=p;}else if(total!=t||pages!=p)partial=true;
            partial|=obs.getBoolean("partial");empty=obs.getBoolean("explicitEmpty");JSONArray rows=obs.getJSONArray("rows");
            for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);String title=row.getString("title");if(all.containsKey(title)||duplicates.contains(title)){partial=true;all.remove(title);duplicates.add(title);}else all.put(title,row);}
            if(!obs.getBoolean("hasMore"))break;if(page==SchoolHomeworkApi.MAX_PAGES)partial=true;
        }
        JSONArray rows=new JSONArray(all.values());return new Result(rows,partial,!partial&&rows.length()==0); // All pages validated; all non-homework/unpublished rows were explicitly filtered.
    }
    private static int remaining(long deadline,int cap)throws IOException{long ms=(deadline-System.nanoTime())/1_000_000L;if(ms<1||Thread.currentThread().isInterrupted())throw new InterruptedIOException("native read deadline");return (int)Math.min(ms,cap);}
    private static String readPage(String source,int page,String session,long deadline)throws Exception{
        String url=SchoolHomeworkApi.requestUrl(source,page);if(url==null||!SchoolHomeworkApi.validResponseUrl(source,page,url))throw new IOException("invalid origin");
        Key key=new Key(url,session);FutureTask<String> fresh=new FutureTask<>(()->get(url,session,deadline));FutureTask<String> existing=PENDING.putIfAbsent(key,fresh);
        if(existing!=null)return existing.get(remaining(deadline,5000),TimeUnit.MILLISECONDS);
        try{fresh.run();return fresh.get();}finally{PENDING.remove(key,fresh);}
    }
    private static String get(String url,String session,long deadline)throws Exception{
        HttpsURLConnection conn=(HttpsURLConnection)new URL(url).openConnection();
        try{conn.setRequestMethod("GET");conn.setConnectTimeout(remaining(deadline,3500));conn.setReadTimeout(remaining(deadline,5000));conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setRequestProperty("Accept","application/json");conn.setRequestProperty("Cookie",session);
            if(conn.getResponseCode()!=200)throw new IOException("school response unavailable");String contentType=conn.getContentType();if(contentType==null||!contentType.toLowerCase(Locale.ROOT).contains("json"))throw new IOException("unexpected content type");
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;while(true){conn.setReadTimeout(remaining(deadline,5000));n=in.read(b);if(n<0)break;if(Thread.currentThread().isInterrupted()||out.size()+n>LIMIT)throw new IOException("read interrupted or too large");out.write(b,0,n);}remaining(deadline,5000);return out.toString(StandardCharsets.UTF_8.name());}
        }finally{conn.disconnect();}
    }
}