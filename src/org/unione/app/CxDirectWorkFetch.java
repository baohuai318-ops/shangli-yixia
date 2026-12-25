package org.unione.app;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.*;
import java.util.*;
import java.util.function.Function;
import java.util.function.Consumer;

/**
 * Bounded read-only network path. Reference routes from GPL-3.0
 * BigSilverFish/usst-jwgl-client; independently implemented, no copied code.
 * No credentials forwarded across origins or persisted, and no homework data cached.
 */
final class CxDirectWorkFetch {
    private CxDirectWorkFetch(){}
    record Response(int status,String location,String html,Instant serverDate,String contentCategory,boolean dateHeader){
        Response(int status,String location,String html){this(status,location,html,null,html==null?"none":"html",false);}
        Response(int status,String location,String html,Instant serverDate){this(status,location,html,serverDate,html==null?"none":"html",serverDate!=null);}
    }
    interface Transport{Response get(String url,String cookie,String userAgent,String referer,long deadline)throws IOException;}
    static final class Trace {
        private volatile String route="none",stage="not-started";
        private volatile int requests;
        private final StringBuilder history=new StringBuilder(),shapes=new StringBuilder();
        synchronized void note(String route,String stage){this.route=route;this.stage=stage;
            if(history.length()<420){if(history.length()>0)history.append(",");history.append(route).append(":").append(stage);}}
        private void attempted(){requests++;}
        synchronized void response(String route,String phase,Response r){
            if(r!=null&&shapes.length()<1600)shapes.append(route).append(":").append(phase).append(":http=").append(r.status>=100&&r.status<=599?r.status:0)
                .append(":type=").append(r.contentCategory).append(":dateHeader=").append(r.dateHeader).append(":dateVerified=").append(r.serverDate!=null).append(";");
        }
        synchronized void redirectShape(String source,String target){if(shapes.length()<1600)shapes.append("redirect{").append(CxDirectWorkList.courseRedirectShape(source,target)).append("};");}
        synchronized void shape(String phase,CxDirectWorkList.Shape shape){if(shapes.length()<1600)shapes.append(phase).append("{").append(shape.summary()).append("};");}
        /** These are fixed enum-like categories and a count, never data/URLs/cookies. */
        synchronized String summary(){return "nativeStage="+stage+" variant="+route+" requests="+requests+" stages="+history+" shapes="+shapes;}
    }
    private record Key(CxDirectWorkList.Identity identity,String sessionHash){}
    private record Cached(String listUrl,String listCookieHash,long expires){}
    private static final long CACHE_TTL=600_000L; private static final int MAX_CACHE=32,MAX_REQUESTS=5;
    private static final Map<Key,Cached> ROUTES=new LinkedHashMap<>(32,0.75f,true);
    private static final ConcurrentHashMap<String,FutureTask<Response>> GLOBAL_IN_FLIGHT=new ConcurrentHashMap<>();
    private static final ExecutorService GLOBAL_IO=Executors.newFixedThreadPool(2,r->{Thread t=new Thread(r,"cx-global-read");t.setDaemon(true);return t;});
    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent)throws IOException{
        return fetch(source,deadline,cookies,userAgent,new Trace(),CxDirectWorkFetch::get);
    }
    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent,Trace trace)throws IOException{
        return fetch(source,deadline,cookies,userAgent,trace,CxDirectWorkFetch::get);
    }
    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent,Trace trace,Consumer<CxDirectWorkList.ListResult> checkpoint)throws IOException{
        return fetch(source,deadline,cookies,userAgent,trace,CxDirectWorkFetch::get,checkpoint);
    }    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent,Transport transport)throws IOException{
        return fetch(source,deadline,cookies,userAgent,new Trace(),transport);
    }
    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent,Trace trace,Transport transport)throws IOException{
        return fetch(source,deadline,cookies,userAgent,trace,transport,x->{});
    }
    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent,Trace trace,Transport transport,Consumer<CxDirectWorkList.ListResult> checkpoint)throws IOException{
        CxDirectWorkList.Identity identity=CxDirectWorkList.courseIdentity(source);
        if(identity==null){trace.note("none","unsupported-origin");return null;}
        Key key=cacheKey(source,cookies);
        if(key==null){trace.note("none","no-source-session");return null;}
        Set<String> visited=new HashSet<>();
        try{
            Cached warm=cached(key);
            if(warm!=null&&CxDirectWorkList.listUrl(source,warm.listUrl)&&Objects.equals(warm.listCookieHash,hash(validCookie(cookies.apply(warm.listUrl))))){
                trace.note("memory","cached-route");
                CxDirectWorkList.ListResult result=readList(source,warm.listUrl,deadline,cookies,userAgent,trace,transport,"memory",visited);
                if(result!=null){checkpoint.accept(result);CxDirectWorkList.ListResult enriched=supplement(source,result,deadline,cookies,userAgent,trace,transport);checkpoint.accept(enriched);return enriched;}
                forget(key,warm);if("rate-limited".equals(trace.stage))return null;
            }
            for(CxDirectWorkList.Candidate candidate:CxDirectWorkList.candidates(source)){
                String route=candidate.category(),course=candidate.url();
                if(trace.requests>=MAX_REQUESTS-1)break;
                remaining(deadline);
                if(!identity.equals(CxDirectWorkList.courseIdentity(course)))continue;
                Response first;
                try{first=request(course,deadline,cookies,userAgent,null,trace,transport,route,"course");}
                catch(InterruptedIOException timed){throw timed;}
                catch(IOException error){trace.note(route,"course-network");continue;}
                if(first==null)continue;
                if(first.status==429){trace.note(route,"rate-limited");return null;}
                if(redirect(first.status)){
                    if(first.location==null||first.location.length()>4096){trace.note(route,"redirect-blocked");continue;}
                    String next;
                    try{next=URI.create(course).resolve(first.location).toString();}catch(RuntimeException bad){trace.note(route,"redirect-blocked");continue;}
                    // Only one verified official course navigation. Exact destination
                    // cookies are read anew, including when official hosts differ.
                    if(!CxDirectWorkList.courseReadRedirect(course,next)||!identity.equals(CxDirectWorkList.courseIdentity(next))){trace.redirectShape(course,next);trace.note(route,"redirect-blocked");continue;}
                    course=next;
                    try{first=request(course,deadline,cookies,userAgent,null,trace,transport,route,"course");}
                    catch(InterruptedIOException timed){throw timed;}
                    catch(IOException error){trace.note(route,"course-network");continue;}
                }
                if(first==null)continue;
                if(first.status==429){trace.note(route,"rate-limited");return null;}
                if(first.status!=200){trace.note(route,"course-http");continue;}
                String list=CxDirectWorkList.discoverList(course,first.html);
                if(list==null||!CxDirectWorkList.listUrl(source,list)){trace.note(route,"no-validated-list");continue;}
                CxDirectWorkList.ListResult result=readList(source,list,deadline,cookies,userAgent,trace,transport,route,visited);
                if(result!=null){
                    checkpoint.accept(result);
                    CxDirectWorkList.ListResult enriched=supplement(source,result,deadline,cookies,userAgent,trace,transport);
                    checkpoint.accept(enriched);
                    if(deadline-System.nanoTime()>300_000_000L)try{rememberValidated(source,list,cookies);}catch(RuntimeException ignored){}
                    return enriched;
                }
                if("rate-limited".equals(trace.stage))return null;
            }
            Response global=readGlobal(deadline,cookies,userAgent,trace,transport);
            if(global!=null){CxDirectWorkList.Shape shape=new CxDirectWorkList.Shape();CxDirectWorkList.ListResult partial=CxDirectWorkList.globalPartial(source,global.html,global.serverDate,shape);trace.shape("global-partial",shape);trace.note("global",partial==null?"no-current-work":"verified-partial");if(partial!=null)checkpoint.accept(partial);return partial;}
            return null;
        }catch(InterruptedIOException timed){trace.note(trace.route,"deadline");throw timed;}
    }
    private static CxDirectWorkList.ListResult readList(String source,String list,long deadline,Function<String,String> cookies,String userAgent,Trace trace,Transport transport,String route,Set<String> visited)throws IOException{
        if(!CxDirectWorkList.listUrl(source,list)||!visited.add(list)){trace.note(route,"list-duplicate");return null;}
        // Referrer is a separately validated fixed official student-course route;
        // no workEnc or cookies from the source host are placed in the header.
        String referer=CxDirectWorkList.studentCourse(source);
        Response page;
        try{page=request(list,deadline,cookies,userAgent,referer,trace,transport,route,"list");}
        catch(InterruptedIOException timed){throw timed;}
        catch(IOException error){trace.note(route,"list-network");return null;}
        if(page==null)return null;
        if(page.status==429){trace.note(route,"rate-limited");return null;}
        if(page.status!=200){trace.note(route,redirect(page.status)?"list-redirect-blocked":"list-http");return null;}
        CxDirectWorkList.Shape shape=new CxDirectWorkList.Shape();
        CxDirectWorkList.ParseCheck checked=CxDirectWorkList.parseChecked(source,list,page.html,page.serverDate,shape);
        trace.shape("course-list",shape);
        trace.note(route,checked.result()==null?"list-reject-"+checked.reject():"success");return checked.result();
    }
    private static CxDirectWorkList.ListResult supplement(String source,CxDirectWorkList.ListResult base,long deadline,Function<String,String> cookies,String ua,Trace trace,Transport transport){
        boolean missing=false;for(CxDirectWorkList.Row row:base.rows())if(row.date().isBlank()||row.deadlineEstimated()){missing=true;break;}
        if(!missing)return base;
        Response page=readGlobal(deadline,cookies,ua,trace,transport);if(page==null)return base;
        try{
            CxDirectWorkList.Shape shape=new CxDirectWorkList.Shape();
            CxDirectWorkList.ListResult enriched=CxDirectWorkList.enrichGlobal(source,base,page.html,page.serverDate,shape);
            trace.shape("global-list",shape);
            trace.note("global",enriched.rows().equals(base.rows())?"no-matched-deadline":"deadline-enriched");return enriched;
        }catch(RuntimeException invalid){trace.note("global","parse-unavailable");return base;}
    }
    static Response readGlobalForRoster(long deadline,Function<String,String> cookies,Trace trace){
        String initial=validCookie(cookies.apply(CxDirectWorkList.GLOBAL_WORK));if(initial==null)return null;
        Response result=readGlobal(deadline,cookies,null,trace,CxDirectWorkFetch::get);
        return result!=null&&CxSessionGuard.sameAccount(initial,validCookie(cookies.apply(CxDirectWorkList.GLOBAL_WORK)))?result:null;
    }
    private static Response readGlobal(long deadline,Function<String,String> cookies,String ua,Trace trace,Transport transport){
        // Reserve one optional global read even when a verified course list needed
        // the entire bounded candidate-route budget.
        if(trace.requests>MAX_REQUESTS){trace.note("global","request-cap-skip");return null;}
        long left=deadline-System.nanoTime();if(left<450_000_000L){trace.note("global","budget-skip");return null;}
        // Best effort, never lose a successfully verified list if this optional
        // global read is slow. Two short per-phase HTTP timeouts under the budget.
        long globalDeadline=System.nanoTime()+Math.min(1_800_000_000L,left-150_000_000L);
        final String cookie,key;
        try{cookie=validCookie(cookies.apply(CxDirectWorkList.GLOBAL_WORK));key=hash(cookie);}
        catch(RuntimeException unavailable){trace.note("global","no-cookie");return null;}
        if(key==null){trace.note("global","no-cookie");return null;}
        FutureTask<Response> fresh=new FutureTask<>(()->transport.get(CxDirectWorkList.GLOBAL_WORK,cookie,ua,null,globalDeadline));
        FutureTask<Response> previous=GLOBAL_IN_FLIGHT.putIfAbsent(key,fresh);FutureTask<Response> task=previous==null?fresh:previous;
        try{
            if(previous==null){trace.attempted();trace.note("global","request");GLOBAL_IO.execute(fresh);}
            else trace.note("global","shared");
            long ms=(globalDeadline-System.nanoTime())/1_000_000L;if(ms<1)return null;
            Response page=task.get(ms,TimeUnit.MILLISECONDS);trace.response("global","list",page);
            if(page==null||page.status!=200){trace.note("global","unavailable");return null;}
            return page;
        }catch(Exception failed){trace.note("global","read-unavailable");return null;}
        finally{if(previous==null){if(!fresh.isDone())fresh.cancel(true);GLOBAL_IN_FLIGHT.remove(key,fresh);}}
    }    static Instant verifiedServerDate(String date,String age,long requestStartMs,long receivedMs){
        if(date==null||receivedMs<requestStartMs||receivedMs-requestStartMs>10000)return null;
        try{
            if(age!=null){long seconds=Long.parseLong(age.trim());if(seconds<0||seconds>2)return null;}
            Instant instant=ZonedDateTime.parse(date,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            // Disallow stale HTTP Date/clock anomalies. Only the current official
            // TLS response, not a cached local wall-clock estimate, anchors countdowns.
            long stamp=instant.toEpochMilli();if(stamp<requestStartMs-120000L||stamp>receivedMs+120000L)return null;
            return instant;
        }catch(RuntimeException invalid){return null;}
    }    private static boolean redirect(int status){return status==301||status==302||status==303||status==307||status==308;}
    private static int remaining(long deadline)throws InterruptedIOException{
        long ms=(deadline-System.nanoTime())/1_000_000L;
        if(ms<1||Thread.currentThread().isInterrupted())throw new InterruptedIOException("native read deadline");
        return (int)Math.min(ms,3000);
    }
    private static String validCookie(String cookie){
        return cookie==null||cookie.isBlank()||cookie.length()>16384||cookie.contains("\r")||cookie.contains("\n")?null:cookie;
    }
    private static String hash(String cookie){
        if(cookie==null)return null;
        try{
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(cookie.getBytes(StandardCharsets.UTF_8));
            StringBuilder out=new StringBuilder(64);for(byte b:digest)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
        }catch(Exception impossible){return null;}
    }
    private static Key cacheKey(String source,Function<String,String> cookies){
        CxDirectWorkList.Identity identity=CxDirectWorkList.courseIdentity(source);
        String fingerprint=identity==null?null:hash(validCookie(cookies.apply(source)));
        return fingerprint==null?null:new Key(identity,fingerprint);
    }
    /** A successful live native/WebView list can retain only its route for ten minutes.
     * Every future read revalidates both official URL identity and live source/list
     * cookie fingerprints, then fetches the real page again. No rows are cached. */
    static boolean rememberValidated(String source,String list,Function<String,String> cookies){
        if(!CxDirectWorkList.listUrl(source,list))return false;
        Key key=cacheKey(source,cookies);String lp=hash(validCookie(cookies.apply(list)));
        if(key==null||lp==null)return false;
        synchronized(ROUTES){
            ROUTES.entrySet().removeIf(e->e.getValue().expires<System.nanoTime());
            ROUTES.put(key,new Cached(list,lp,System.nanoTime()+CACHE_TTL*1_000_000L));
            while(ROUTES.size()>MAX_CACHE)ROUTES.remove(ROUTES.keySet().iterator().next());
        }
        return true;
    }
    private static Cached cached(Key key){
        synchronized(ROUTES){Cached c=ROUTES.get(key);if(c!=null&&c.expires<System.nanoTime()){ROUTES.remove(key);return null;}return c;}
    }
    private static void forget(Key key,Cached value){synchronized(ROUTES){ROUTES.remove(key,value);}}
    private static Response request(String url,long deadline,Function<String,String> cookies,String agent,String referer,Trace trace,Transport transport,String route,String stage)throws IOException{
        remaining(deadline);
        if(trace.requests>=MAX_REQUESTS){trace.note(route,"request-cap");return null;}
        String cookie=validCookie(cookies.apply(url));
        if(cookie==null){trace.note(route,stage+"-no-cookie");return null;}
        trace.note(route,stage+"-request");trace.attempted();
        Response response=transport.get(url,cookie,agent,referer,deadline);trace.response(route,stage,response);
        if(response==null)trace.note(route,stage+"-unsupported-response");
        return response;
    }
    private static String contentCategory(String type){
        if(type==null)return "missing";
        String t=type.toLowerCase(Locale.ROOT);
        if(t.contains("text/html")||t.contains("application/xhtml+xml"))return "html";
        if(t.contains("json"))return "json";
        if(t.contains("javascript"))return "javascript";
        if(t.startsWith("text/plain"))return "plain";
        return "other";
    }    private static Response get(String url,String cookie,String userAgent,String referer,long deadline)throws IOException{
        long requestStart=System.currentTimeMillis();
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestMethod("GET");
            int timeout=remaining(deadline);if(CxDirectWorkList.GLOBAL_WORK.equals(url))timeout=Math.min(timeout,1000);
            c.setConnectTimeout(timeout);c.setReadTimeout(timeout);
            c.setRequestProperty("Accept","text/html,application/xhtml+xml;q=0.9");
            c.setRequestProperty("Cache-Control","no-cache");
            c.setRequestProperty("Cookie",cookie);
            if(referer!=null&&CxDirectWorkList.courseIdentity(referer)!=null)c.setRequestProperty("Referer",referer);
            if(userAgent!=null&&!userAgent.isBlank()&&!userAgent.contains("\r")&&!userAgent.contains("\n"))
                c.setRequestProperty("User-Agent",userAgent);
            int status=c.getResponseCode();
            String dateHeader=c.getHeaderField("Date");
            Instant serverDate=verifiedServerDate(dateHeader,c.getHeaderField("Age"),requestStart,System.currentTimeMillis());
            String type=c.getContentType(),category=contentCategory(type);
            if(redirect(status))return new Response(status,c.getHeaderField("Location"),null,serverDate,category,dateHeader!=null);
            if(status!=200)return new Response(status,null,null,serverDate,category,dateHeader!=null);
            if(!"html".equals(category))return new Response(status,null,null,serverDate,category,dateHeader!=null);
            long length=c.getContentLengthLong();if(length>CxDirectWorkList.MAX_HTML)return null;
            try(InputStream in=c.getInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int n;
                while(true){
                    c.setReadTimeout(CxDirectWorkList.GLOBAL_WORK.equals(url)?Math.min(remaining(deadline),1000):remaining(deadline)); // retain overall deadline for every chunk
                    n=in.read(buffer);if(n<0)break;if(bytes.size()+n>CxDirectWorkList.MAX_HTML)return null;
                    bytes.write(buffer,0,n);
                }
                remaining(deadline);
                Charset charset=StandardCharsets.UTF_8;
                java.util.regex.Matcher match=java.util.regex.Pattern.compile("(?i)charset\\s*=\\s*[\"']?([A-Za-z0-9_-]+)").matcher(type);
                if(match.find()){
                    String name=match.group(1).toLowerCase(Locale.ROOT);
                    if(!Set.of("utf-8","utf8","gbk","gb2312","gb18030").contains(name))return null;
                    charset=Charset.forName(name);
                }
                String html=charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
                return new Response(status,null,html,serverDate,category,dateHeader!=null);
            }
        }finally{c.disconnect();}
    }
}
