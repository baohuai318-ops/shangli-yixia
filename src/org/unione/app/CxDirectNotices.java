package org.unione.app;

import org.json.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** The read-only account notice list query from BigSilverFish/usst-jwgl-client (GPL-3.0),
 * ChaoXingClient.fetchNotices. This endpoint uses POST for its fixed query form, not a mutation.
 * Accept only the verified account's exact destination cookie. Filter the official sourceId
 * against current-term course identity before returning any notice; never retain raw response. */
final class CxDirectNotices {
    static final String URL="https://notice.chaoxing.com/pc/notice/getNoticeList";
    private static final byte[] QUERY="type=0&sort=0".getBytes(StandardCharsets.UTF_8);
    record Course(String id,String title,String sourceId){}
    record Result(JSONArray rows,boolean partial,boolean explicitEmpty){}
    @FunctionalInterface interface Cookies{String get(String exactUrl)throws Exception;}
    static final class Trace {
        int status,items,knownSources,missingSources,otherSources,ambiguousSources,invalidRows;String mime="none",leading="none",shape="not-started";
        String summary(){return "http="+status+" type="+mime+" leading="+leading+" shape="+shape+" items="+items+" knownSources="+knownSources+" missingSources="+missingSources+" otherSources="+otherSources+" ambiguousSources="+ambiguousSources+" invalidRows="+invalidRows;}
    }
    private CxDirectNotices(){}
    static List<Course> roster(JSONArray workRoster)throws Exception{
        if(workRoster==null||workRoster.length()<1||workRoster.length()>100)throw new IOException("invalid roster");List<Course> courses=new ArrayList<>();Set<String> ids=new HashSet<>(),sources=new HashSet<>();
        for(int i=0;i<workRoster.length();i++){JSONObject row=workRoster.getJSONObject(i);String title=row.getString("course").trim(),id=row.getString("id"),url=row.getString("url");CxDirectWorkList.Identity identity=CxDirectWorkList.courseIdentity(url);
            if(identity==null||id.isBlank()||id.length()>100||title.isBlank()||title.length()>500||!ids.add(id)||!sources.add(identity.course()))throw new IOException("ambiguous roster");courses.add(new Course(id,title,identity.course()));}
        return List.copyOf(courses);
    }
    private static String numeric(Object raw)throws IOException{
        String s;if(raw instanceof String v)s=v;else if(raw instanceof Number n)s=n.toString();else throw new IOException("invalid id");
        if(!s.matches("[0-9]{1,19}"))throw new IOException("invalid id");try{long n=Long.parseLong(s);if(n<=0)throw new IOException("invalid id");return Long.toString(n);}catch(NumberFormatException e){throw new IOException("invalid id");}
    }
    private static boolean more(JSONObject o,JSONArray rows){
        if(Boolean.TRUE.equals(o.opt("hasMore"))||Boolean.TRUE.equals(o.opt("has_more"))||o.optInt("hasMore",0)==1||o.optInt("has_more",0)==1)return true;
        for(String field:List.of("total","totalCount","count"))if(o.has(field)&&o.optLong(field,-1)>rows.length())return true;
        if(o.has("pages")&&o.optLong("pages",-1)>1)return true;return false;
    }
    static Result parse(List<Course> roster,String raw)throws Exception{return parse(roster,raw,new Trace());}
    static Result parse(List<Course> roster,String raw,Trace trace)throws Exception{
        if(raw==null||raw.length()>3_000_000||roster==null||roster.isEmpty()){trace.shape="invalid-input";throw new IOException("invalid notice response");}
        String trimmed=raw.trim();if(!trimmed.isEmpty()&&trimmed.charAt(0)==0xfeff)trimmed=trimmed.substring(1).trim();
        if(trimmed.startsWith("{"))trace.leading="json-object";else{trace.leading=trimmed.startsWith("<")?"html":"other";trace.shape="not-json-object";throw new IOException("notice response is not JSON object");}
        JSONTokener tokener=new JSONTokener(trimmed);Object parsed=tokener.nextValue();if(!(parsed instanceof JSONObject top)||tokener.nextClean()!=0){trace.shape="invalid-single-object";throw new IOException("invalid notice object");}
        trace.shape="result-unconfirmed";if(!"1".equals(numeric(top.opt("result"))))throw new IOException("notice query not confirmed");trace.shape="list-unverified";JSONObject data=top.getJSONObject("notices");JSONArray items=data.getJSONArray("list");trace.items=items.length();if(items.length()>2000)throw new IOException("too many notices");trace.shape="list-verified";
        Map<String,Course> bySource=new HashMap<>();Set<String> knownNames=new HashSet<>();for(Course c:roster){if(bySource.put(c.sourceId,c)!=null)throw new IOException("ambiguous roster");knownNames.add(c.title);}
        JSONArray rows=new JSONArray();boolean partial=more(top,items)||more(data,items);Set<String> seen=new HashSet<>();
        for(int i=0;i<items.length();i++){JSONObject item=items.optJSONObject(i);if(item==null){trace.invalidRows++;partial=true;continue;}String source;
            Object rawSource=item.opt("sourceId");if(rawSource!=null&&String.valueOf(rawSource).equals("0")&&!knownNames.contains(item.optString("sourceName").trim())){trace.otherSources++;continue;} // Explicit non-course bulletin.
            try{source=numeric(rawSource);}catch(IOException invalid){trace.missingSources++;partial=true;continue;}
            Course c=bySource.get(source);if(c==null){if(knownNames.contains(item.optString("sourceName").trim())){trace.ambiguousSources++;partial=true;}else trace.otherSources++;continue;}trace.knownSources++;
            try{String id=numeric(item.opt("id"));Object t=item.opt("title");if(!(t instanceof String title)||title.isBlank()||title.trim().length()>500||!seen.add(c.id+"/"+id))throw new IOException("ambiguous notice");
                rows.put(new JSONObject().put("id",id).put("title",title.trim()).put("course",c.title).put("courseId",c.id));
            }catch(Exception bad){trace.invalidRows++;partial=true;}
        }
        trace.shape=partial?"list-partial":"list-complete";return new Result(rows,partial,!partial&&rows.length()==0);
    }
    static Result read(JSONArray verifiedWorkRoster,Cookies cookies)throws Exception{Trace trace=new Trace();try{return read(verifiedWorkRoster,cookies,trace);}finally{android.util.Log.i("UniOnePerf","cx-notices shape="+trace.summary());}}
    static Result read(JSONArray verifiedWorkRoster,Cookies cookies,Trace trace)throws Exception{
        trace.shape="roster-unverified";List<Course> roster=roster(verifiedWorkRoster);trace.shape="cookie-unavailable";String cookie=cookies.get(URL);if(cookie==null||cookie.isBlank()||cookie.indexOf('\r')>=0||cookie.indexOf('\n')>=0)throw new IOException("no authorized notice session");
        trace.shape="network-started";HttpsURLConnection c=(HttpsURLConnection)new URL(URL).openConnection();String raw;
        try{c.setRequestMethod("POST");c.setDoOutput(true);c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(3000);c.setReadTimeout(3500);c.setFixedLengthStreamingMode(QUERY.length);
            c.setRequestProperty("Accept","application/json, text/javascript, */*; q=0.01");c.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8");c.setRequestProperty("Cookie",cookie);
            try(OutputStream out=c.getOutputStream()){out.write(QUERY);}
            trace.status=c.getResponseCode();if(trace.status!=200){trace.shape="http-rejected";throw new IOException("notice endpoint unavailable");}
            String ct=c.getContentType();String lower=ct==null?"":ct.toLowerCase(Locale.ROOT);trace.mime=lower.contains("json")?"json":lower.contains("javascript")?"javascript":lower.contains("html")?"html":"other";
            if(trace.mime.equals("other")){trace.shape="mime-rejected";throw new IOException("unexpected notice type");}
            try(InputStream in=c.getInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){long max=System.nanoTime()+3_500_000_000L;byte[] b=new byte[4096];for(int n;(n=in.read(b))!=-1;){if(Thread.currentThread().isInterrupted()||System.nanoTime()>max||bytes.size()+n>3_000_000)throw new IOException("notice read limit");bytes.write(b,0,n);}raw=bytes.toString(StandardCharsets.UTF_8.name());}
        }finally{c.disconnect();}
        if(Thread.currentThread().isInterrupted()||!CxSessionGuard.sameAccount(cookie,cookies.get(URL))){trace.shape="session-changed";throw new IOException("notice session changed");}return parse(roster,raw,trace);
    }
}
