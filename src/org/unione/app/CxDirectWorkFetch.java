package org.unione.app;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Function;

/**
 * Bounded read-only network path. Reference routes from GPL-3.0
 * BigSilverFish/usst-jwgl-client; independently implemented, no copied code.
 * No credentials forwarded across origins or persisted, and no homework data cached.
 */
final class CxDirectWorkFetch {
    private CxDirectWorkFetch(){}
    record Response(int status,String location,String html){}
    interface Transport{Response get(String url,String cookie,String userAgent,String referer,long deadline)throws IOException;}
    static final class Trace {
        private volatile String route="none",stage="not-started";
        private volatile int requests;
        private final StringBuilder history=new StringBuilder();
        synchronized void note(String route,String stage){this.route=route;this.stage=stage;
            if(history.length()<420){if(history.length()>0)history.append(",");history.append(route).append(":").append(stage);}}
        private void attempted(){requests++;}
        /** These are fixed enum-like categories and a count, never data/URLs/cookies. */
        synchronized String summary(){return "nativeStage="+stage+" variant="+route+" requests="+requests+" stages="+history;}
    }
    private record Key(CxDirectWorkList.Identity identity,String sessionHash){}
    private record Cached(String listUrl,String listCookieHash,long expires){}
    private static final long CACHE_TTL=600_000L; private static final int MAX_CACHE=32,MAX_REQUESTS=5;
    private static final Map<Key,Cached> ROUTES=new LinkedHashMap<>(32,0.75f,true);
    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent)throws IOException{
        return fetch(source,deadline,cookies,userAgent,new Trace(),CxDirectWorkFetch::get);
    }
    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent,Trace trace)throws IOException{
        return fetch(source,deadline,cookies,userAgent,trace,CxDirectWorkFetch::get);
    }
    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent,Transport transport)throws IOException{
        return fetch(source,deadline,cookies,userAgent,new Trace(),transport);
    }
    static CxDirectWorkList.ListResult fetch(String source,long deadline,Function<String,String> cookies,String userAgent,Trace trace,Transport transport)throws IOException{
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
                if(result!=null)return result;
                forget(key,warm);if("rate-limited".equals(trace.stage))return null;
            }
            for(CxDirectWorkList.Candidate candidate:CxDirectWorkList.candidates(source)){
                String route=candidate.category(),course=candidate.url();
                if(trace.requests>=MAX_REQUESTS)break;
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
                    if(!CxDirectWorkList.courseReadRedirect(course,next)||!identity.equals(CxDirectWorkList.courseIdentity(next))){trace.note(route,"redirect-blocked");continue;}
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
                if(result!=null){rememberValidated(source,list,cookies);return result;}
                if("rate-limited".equals(trace.stage))return null;
            }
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
        CxDirectWorkList.ParseCheck checked=CxDirectWorkList.parseChecked(source,list,page.html);
        trace.note(route,checked.result()==null?"list-reject-"+checked.reject():"success");return checked.result();
    }
    private static boolean redirect(int status){return status==301||status==302||status==303||status==307||status==308;}
    private static int remaining(long deadline)throws InterruptedIOException{
        long ms=(deadline-System.nanoTime())/1_000_000L;
        if(ms<1||Thread.currentThread().isInterrupted())throw new InterruptedIOException("native read deadline");
        return (int)Math.min(ms,2000);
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
        Response response=transport.get(url,cookie,agent,referer,deadline);
        if(response==null)trace.note(route,stage+"-unsupported-response");
        return response;
    }
    private static Response get(String url,String cookie,String userAgent,String referer,long deadline)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestMethod("GET");
            c.setConnectTimeout(remaining(deadline));c.setReadTimeout(remaining(deadline));
            c.setRequestProperty("Accept","text/html,application/xhtml+xml;q=0.9");
            c.setRequestProperty("Cache-Control","no-cache");
            c.setRequestProperty("Cookie",cookie);
            if(referer!=null&&CxDirectWorkList.courseIdentity(referer)!=null)c.setRequestProperty("Referer",referer);
            if(userAgent!=null&&!userAgent.isBlank()&&!userAgent.contains("\r")&&!userAgent.contains("\n"))
                c.setRequestProperty("User-Agent",userAgent);
            int status=c.getResponseCode();
            if(redirect(status))return new Response(status,c.getHeaderField("Location"),null);
            if(status!=200)return new Response(status,null,null);
            String type=c.getContentType();if(type==null||!type.toLowerCase(Locale.ROOT).contains("text/html")&&!type.toLowerCase(Locale.ROOT).contains("application/xhtml+xml"))return null;
            long length=c.getContentLengthLong();if(length>CxDirectWorkList.MAX_HTML)return null;
            try(InputStream in=c.getInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int n;
                while(true){
                    remaining(deadline); // read timeout was bounded before connecting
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
                return new Response(status,null,html);
            }
        }finally{c.disconnect();}
    }
}
