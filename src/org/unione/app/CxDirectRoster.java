package org.unione.app;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
import org.json.JSONTokener;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;

/** Authenticated read-only course roster API verified by the open-source GPL-3.0
 * BigSilverFish/usst-jwgl-client ChaoXingClient.fetchCourses implementation.
 * Only exact course/class/cpi supplied by the server are used. Current-term
 * selection remains the caller's existing registrar whitelist classifier.
 */
final class CxDirectRoster {
    static final String URL="https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1";
    private static final int MAX_BYTES=2_000_000,MAX_CHANNELS=1000,MAX_ROWS=2000;
    private CxDirectRoster(){}
    record Result(JSONArray rows,boolean partial){}
    record Response(int status,String body,String contentCategory){Response(int status,String body){this(status,body,body==null?"none":"json");}}
    static final class Trace{
        private volatile int status;
        private volatile String content="none",shape="not-started",leading="none";
        private volatile CxDirectWorkList.AliasDiagnostics aliasDiag;private volatile String aliasState="not-started";private volatile int aliasApplied,aliasProof,activeWhitelist,activeExplicitCurrent,activeExplicitOther,activeAmbiguous,activeUnique,activeDisambiguated;
        private volatile boolean loginMarker;private volatile int recognizedRows;
        private volatile int malformedChannels,missingCpi,missingClass,missingCourseData,invalidRows,conflicts;
        String summary(){return "http="+status+" type="+content+" shape="+shape+" malformedChannels="+malformedChannels+
                " leading="+leading+" loginMarker="+loginMarker+" recognizedRows="+recognizedRows+
                " missingCpi="+missingCpi+" missingClass="+missingClass+" missingCourseData="+missingCourseData+
                " invalidRows="+invalidRows+" conflicts="+conflicts+" aliasState="+aliasState+" aliasProof="+aliasProof+" aliasApplied="+aliasApplied+" aliasDiag="+aliasDiag+" activeWhitelist="+activeWhitelist+" activeExplicitCurrent="+activeExplicitCurrent+" activeExplicitOther="+activeExplicitOther+" activeAmbiguous="+activeAmbiguous+" activeUnique="+activeUnique+" activeDisambiguated="+activeDisambiguated;}
    }
    interface Transport { Response get(String url,String cookie,long deadline)throws IOException; }
    static Result fetch(long deadline,Function<String,String> cookies,JSONArray previous)throws Exception{
        return fetch(deadline,cookies,previous,new Trace(),CxDirectRoster::get);
    }
    static Result fetch(long deadline,Function<String,String> cookies,JSONArray previous,Trace trace)throws Exception{
        return fetch(deadline,cookies,previous,trace,CxDirectRoster::get);
    }
    static Result fetch(long deadline,Function<String,String> cookies,JSONArray previous,Transport transport)throws Exception{
        return fetch(deadline,cookies,previous,new Trace(),transport);
    }
    static Result fetch(long deadline,Function<String,String> cookies,JSONArray previous,Trace trace,Transport transport)throws Exception{
        remaining(deadline);
        String cookie=validCookie(cookies.apply(URL));if(cookie==null){trace.shape="no-session";return null;}
        Response response;
        try{response=transport.get(URL,cookie,deadline);}catch(IOException unavailable){trace.shape="network-or-deadline";throw unavailable;}
        if(response==null){trace.shape="unsupported-response";return null;}
        trace.status=response.status();trace.content=response.contentCategory();
        if(response.status()!=200){trace.shape="http-rejected";return null;}
        if(!CxSessionGuard.sameAccount(cookie,validCookie(cookies.apply(URL)))){trace.shape="session-changed";return null;}
        remaining(deadline);
        try{return parse(response.body(),previous,trace);}catch(Exception invalid){if("not-started".equals(trace.shape))trace.shape="invalid-response";throw invalid;}
    }
    /** Optional authenticated alias correction, based on the official mobile
     * todo course name, exact enrolled course/class and a verified active due date.
     * Nothing is inserted: retain native roster IDs, URLs, and term evidence. */
    static Result fetchAliases(Result base,long deadline,Function<String,String> cookies,
            Collection<String> currentNames,AcademicTerm current,Trace trace){
        if(base==null||base.partial()||currentNames==null||current==null||base.rows().length()==0)return base;
        String initial=validCookie(cookies.apply(URL));if(initial==null)return base;
        Set<String> wanted=CourseTermMatcher.names(currentNames);
        Set<String> present=new HashSet<>();boolean duplicate=false;
        for(int i=0;i<base.rows().length();i++){
            JSONObject r=base.rows().optJSONObject(i);if(r!=null){String name=CourseTermMatcher.name(r.optString("title"));if(!present.add(name)&&wanted.contains(name))duplicate=true;}
        }
        if(present.containsAll(wanted)&&!duplicate)return base;
        try{
            CxDirectWorkFetch.Response reply=CxDirectWorkFetch.readGlobalForRoster(deadline,cookies,new CxDirectWorkFetch.Trace());
            if(reply==null||reply.html()==null||reply.serverDate()==null){trace.aliasState="unavailable";return base;}
            if(!CxSessionGuard.sameAccount(initial,validCookie(cookies.apply(URL)))){trace.aliasState="session-changed";return base;}
            return applyAliases(base,reply.html(),reply.serverDate(),currentNames,current,trace,CxSessionGuard.capture(initial));
        }catch(Exception invalid){trace.aliasState="invalid";return base;}
    }
    static Result applyAliases(Result base,String html,java.time.Instant serverDate,
            Collection<String> currentNames,AcademicTerm current,Trace trace)throws JSONException{
        return applyAliases(base,html,serverDate,currentNames,current,trace,null);
    }
    static Result applyAliases(Result base,String html,java.time.Instant serverDate,
            Collection<String> currentNames,AcademicTerm current,Trace trace,CxSessionGuard.Snapshot session)throws JSONException{
        if(base==null||base.partial()||current==null||serverDate==null)return base;
        if(!current.equals(AcademicTerm.at(serverDate.atZone(AcademicTerm.SHANGHAI).toLocalDate())))return base;
        Map<String,String> whitelist=new HashMap<>();
        if(currentNames!=null)for(String name:currentNames){
            String n=CourseTermMatcher.name(name);
            if(!n.isBlank())whitelist.putIfAbsent(n,name);
        }
        List<String> sources=new ArrayList<>();Map<String,String> allSources=new LinkedHashMap<>();
        Map<String,Set<String>> byName=new HashMap<>(),allByName=new HashMap<>();Map<String,AcademicTerm> explicitTerms=new HashMap<>();
        for(int i=0;i<base.rows().length();i++){
            JSONObject row=base.rows().optJSONObject(i);if(row==null)return base;
            String title=row.optString("title"),url=row.optString("url");
            allSources.put(url,title);AcademicTerm explicit=AcademicTerm.identify(row.optString("termEvidence",title));
            explicitTerms.put(url,explicit);allByName.computeIfAbsent(CourseTermMatcher.name(title),k->new LinkedHashSet<>()).add(url);
            if(explicit!=null&&!explicit.equals(current))continue;
            sources.add(url);byName.computeIfAbsent(CourseTermMatcher.name(title),k->new LinkedHashSet<>()).add(url);
        }
        trace.aliasDiag=CxDirectWorkList.aliasDiagnostics(allSources,currentNames,html,serverDate,session);
        Map<CxDirectWorkList.Identity,Set<String>> proof=CxDirectWorkList.activeGlobalCourseNames(sources,html,serverDate);
        trace.aliasState="read";trace.aliasProof=proof.size();
        Map<String,Set<String>> claims=new HashMap<>();Map<String,String> proposed=new HashMap<>();
        for(String url:sources){
            CxDirectWorkList.Identity identity=CxDirectWorkList.courseIdentity(url);
            Set<String> names=proof.getOrDefault(identity,Set.of());
            Set<String> normalized=new LinkedHashSet<>();
            for(String name:names){
                AcademicTerm term=AcademicTerm.identify(name);
                if(term!=null&&!term.equals(current)){normalized.add("");continue;}
                normalized.add(CourseTermMatcher.name(name));
            }
            if(normalized.size()!=1)continue;
            String n=normalized.iterator().next();
            if(!whitelist.containsKey(n))continue;
            claims.computeIfAbsent(n,k->new LinkedHashSet<>()).add(url);
            proposed.put(url,n);
        }
        Set<CxDirectWorkList.Identity> active=CxDirectWorkList.activeOwnGlobalIdentities(allSources.keySet(),html,serverDate,current,session);
        Set<String> resolvedCurrent=new HashSet<>();
        for(String url:allSources.keySet()){
            String title=CourseTermMatcher.name(allSources.get(url));
            if(!whitelist.containsKey(title)||!active.contains(CxDirectWorkList.courseIdentity(url)))continue;
            trace.activeWhitelist++;
            AcademicTerm explicit=explicitTerms.get(url);
            if(explicit!=null){
                if(explicit.equals(current))trace.activeExplicitCurrent++;else trace.activeExplicitOther++;
                continue;
            }
            Set<String> group=byName.getOrDefault(title,Set.of());
            if(group.size()<2){trace.activeUnique++;continue;}
            trace.activeAmbiguous++;
            // No competing explicit-current row. No two active duplicate
            // identities, including an explicit historical row; never override
            // affirmative historical term metadata.
            boolean currentCompetitor=false;int activeCount=0;
            for(String other:allByName.getOrDefault(title,Set.of())){
                if(!other.equals(url)&&current.equals(explicitTerms.get(other)))currentCompetitor=true;
                if(active.contains(CxDirectWorkList.courseIdentity(other)))activeCount++;
            }
            if(!currentCompetitor&&activeCount==1)resolvedCurrent.add(url);
        }
        JSONArray out=new JSONArray();
        for(int i=0;i<base.rows().length();i++){
            JSONObject row=base.rows().getJSONObject(i);String url=row.optString("url"),n=proposed.get(url);
            String existing=CourseTermMatcher.name(row.optString("title"));
            if(resolvedCurrent.contains(url)){
                JSONObject corrected=new JSONObject(row.toString());corrected.put("termEvidence",current.key()).put("verifiedActiveCurrent",true);
                out.put(corrected);trace.activeDisambiguated++;
            }else if(n!=null&&!n.equals(existing)&&!whitelist.containsKey(existing)
                &&claims.getOrDefault(n,Set.of()).size()==1&&byName.getOrDefault(n,Set.of()).isEmpty()){
                JSONObject corrected=new JSONObject(row.toString());corrected.put("title",whitelist.get(n));
                out.put(corrected);trace.aliasApplied++;
            }else out.put(row);
        }
        return trace.aliasApplied==0&&trace.activeDisambiguated==0?base:new Result(out,false);
    }
    private static String validCookie(String cookie){return cookie==null||cookie.isBlank()||cookie.length()>16384||cookie.contains("\r")||cookie.contains("\n")?null:cookie;}
    private static int remaining(long deadline)throws InterruptedIOException{
        long ms=(deadline-System.nanoTime())/1_000_000L;
        if(ms<=0||Thread.currentThread().isInterrupted())throw new InterruptedIOException("roster deadline");
        return (int)Math.min(ms,1800);
    }
    private static Response get(String url,String cookie,long deadline)throws IOException{
        if(!URL.equals(url)||validCookie(cookie)==null)throw new IOException("invalid roster request");
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestMethod("GET");
            c.setConnectTimeout(remaining(deadline));c.setReadTimeout(remaining(deadline));
            c.setRequestProperty("Accept","application/json, text/javascript, */*; q=0.01");
            c.setRequestProperty("Cache-Control","no-cache");c.setRequestProperty("Cookie",cookie);
            int status=c.getResponseCode();String content=c.getContentType(),category=contentCategory(content);
            if(status!=200)return new Response(status,null,category);
            if(!Set.of("json","javascript","plain","html").contains(category))return new Response(status,null,category);
            if(c.getContentLengthLong()>MAX_BYTES)return null;
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];
                for(int n;(n=in.read(buffer))!=-1;){
                    remaining(deadline);if(out.size()+n>MAX_BYTES)return null;out.write(buffer,0,n);
                }
                return new Response(status,StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                        .decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString(),category);
            }
        }finally{c.disconnect();}
    }
    private static String contentCategory(String type){
        if(type==null)return "missing";String t=type.toLowerCase(Locale.ROOT);
        if(t.contains("json"))return "json";if(t.contains("javascript"))return "javascript";
        if(t.startsWith("text/plain"))return "plain";if(t.contains("html"))return "html";return "other";
    }    private static String numeric(Object v){
        if(!(v instanceof String)&&!(v instanceof Number))return "";
        String s=v.toString();return s.matches("[0-9]{1,32}")?s:"";
    }
    private static String text(Object v){if(!(v instanceof String s))return "";s=s.trim();return s.length()<=500?s:"";}
    /** Known previous roster entries may retain their opaque DOM ID, but only
     * after matching all official course, class and cpi parameters exactly. */
    private static Map<CxDirectWorkList.Identity,JSONObject> known(JSONArray previous){
        Map<CxDirectWorkList.Identity,JSONObject> map=new HashMap<>();
        Map<String,CxDirectWorkList.Identity> ids=new HashMap<>();
        Set<CxDirectWorkList.Identity> bad=new HashSet<>();
        if(previous!=null)for(int j=0;j<previous.length();j++){
            JSONObject row=previous.optJSONObject(j);if(row==null)continue;
            String id=row.optString("id"),url=row.optString("url");
            CxDirectWorkList.Identity key=CxDirectWorkList.courseIdentity(url);
            if(key==null||!id.matches("course_[A-Za-z0-9_-]{1,120}"))continue;
            JSONObject old=map.putIfAbsent(key,row);
            if(old!=null&&!id.equals(old.optString("id")))bad.add(key);
            CxDirectWorkList.Identity oldKey=ids.putIfAbsent(id,key);
            if(oldKey!=null&&!oldKey.equals(key)){bad.add(oldKey);bad.add(key);}
        }
        for(var key:bad)map.remove(key);
        return map;
    }
    static Result parse(String raw,JSONArray previous)throws Exception{return parse(raw,previous,new Trace());}
    static Result parse(String raw,JSONArray previous,Trace trace)throws Exception{
        if(raw==null||raw.isBlank()||raw.length()>MAX_BYTES){trace.shape="body-unavailable";throw new IOException("invalid roster body");}
        String trimmed=raw.trim();if(!trimmed.isEmpty()&&trimmed.charAt(0)==0xfeff)trimmed=trimmed.substring(1).trim();
        if(trimmed.startsWith("{"))trace.leading="json-object";
        else if(trimmed.startsWith("<")){
            trace.leading="html";String lower=trimmed.toLowerCase(Locale.ROOT);
            trace.loginMarker=lower.contains("passport2.chaoxing.com")||lower.contains("password")&&lower.contains("<input")||lower.contains("统一身份认证");
            trace.shape=trace.loginMarker?"html-login":"html-not-json";throw new IOException("roster is HTML, not JSON");
        }else{trace.leading="other";trace.shape="not-json-object";throw new IOException("roster is not JSON object");}
        // Strict object and no trailing non-whitespace; MIME can be HTML but only
        // the actual verified JSON object shape may pass.
        JSONTokener tokener=new JSONTokener(trimmed);Object parsed=tokener.nextValue();
        if(!(parsed instanceof JSONObject body)||tokener.nextClean()!=0){trace.shape="json-not-single-object";throw new IOException("roster JSON trailing or invalid");}
        Object status=body.opt("result");
        if(!"1".equals(numeric(status))){trace.shape="result-not-confirmed";throw new IOException("roster success not confirmed");}
        JSONArray channels=body.optJSONArray("channelList");if(channels==null||channels.length()>MAX_CHANNELS){trace.shape="channels-unrecognized";throw new IOException("invalid roster channels");}
        Map<CxDirectWorkList.Identity,JSONObject> old=known(previous),rows=new LinkedHashMap<>();
        Set<CxDirectWorkList.Identity> conflicts=new HashSet<>();
        Map<String,CxDirectWorkList.Identity> assignedIds=new HashMap<>();
        boolean partial=false;
        for(int i=0;i<channels.length();i++){
            JSONObject channel=channels.optJSONObject(i),content=channel==null?null:channel.optJSONObject("content");
            if(content==null){partial=true;trace.malformedChannels++;continue;}
            String clazz=numeric(content.opt("id")),cpi=numeric(channel.opt("cpi"));
            JSONObject course=content.optJSONObject("course");JSONArray data=course==null?null:course.optJSONArray("data");
            // The reference falls back to guessed course IDs for malformed
            // channels. Do not do so; missing IDs/cpi mean this row is unverified.
            if(clazz.isEmpty()||cpi.isEmpty()||data==null||data.length()==0){partial=true;if(clazz.isEmpty())trace.missingClass++;if(cpi.isEmpty())trace.missingCpi++;if(data==null||data.length()==0)trace.missingCourseData++;continue;}
            for(int n=0;n<data.length();n++){
                if(rows.size()>=MAX_ROWS)throw new IOException("roster row limit");
                JSONObject item=data.optJSONObject(n);
                if(item==null){partial=true;trace.invalidRows++;continue;}
                String id=numeric(item.opt("id")),title=text(item.opt("name"));
                if(id.isEmpty()||title.isBlank()){partial=true;trace.invalidRows++;continue;}
                CxDirectWorkList.Identity identity=new CxDirectWorkList.Identity(id,clazz,cpi);
                JSONObject prior=old.get(identity);
                String rosterId=prior==null?"course_"+clazz+"_"+id:prior.optString("id");
                String url=prior==null?"https://mooc1-1.chaoxing.com/mooc-ans/visit/stucoursemiddle?courseid="+id+"&clazzid="+clazz+"&vc=1&cpi="+cpi+"&ismooc2=1&v=2":prior.optString("url");
                if(!identity.equals(CxDirectWorkList.courseIdentity(url))){partial=true;continue;}
                String evidence=termEvidence(title,item,content,channel);
                if(evidence==null){partial=true;conflicts.add(identity);continue;}
                JSONObject row=new JSONObject().put("id",rosterId).put("title",title).put("url",url).put("termEvidence",evidence);
                JSONObject oldRow=rows.putIfAbsent(identity,row);
                if(oldRow!=null&&(!title.equals(oldRow.optString("title"))||!evidence.equals(oldRow.optString("termEvidence")))){partial=true;conflicts.add(identity);}
                CxDirectWorkList.Identity other=assignedIds.putIfAbsent(rosterId,identity);
                if(other!=null&&!other.equals(identity)){partial=true;conflicts.add(other);conflicts.add(identity);}
            }
        }
        trace.conflicts=conflicts.size();for(var key:conflicts)rows.remove(key);
        if(channels.length()>0&&rows.isEmpty()){trace.shape="no-verified-rows";throw new IOException("no verified course row");}
        trace.recognizedRows=rows.size();trace.shape=partial?"success-partial":rows.isEmpty()?"success-explicit-empty":"success-complete";
        return new Result(new JSONArray(rows.values()),partial);
    }
    private static String termEvidence(String title,JSONObject... fields){
        AcademicTerm found=AcademicTerm.identify(title);
        for(JSONObject field:fields)for(String name:List.of("term","termName","semester","semesterName","schoolYear","academicYear","startTime","courseStartTime")){
            String value=text(field.opt(name));if(value.isBlank())continue;
            AcademicTerm term=AcademicTerm.identify(value);
            if(term==null)continue; // date-only field is not evidence of academic semester
            if(found!=null&&!found.equals(term))return null;
            found=term;
        }
        return found==null?title:found.key();
    }
}
