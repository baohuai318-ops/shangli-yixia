package org.unione.app;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;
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
    record Response(int status,String body){}
    interface Transport { Response get(String url,String cookie,long deadline)throws IOException; }
    static Result fetch(long deadline,Function<String,String> cookies,JSONArray previous)throws Exception{
        return fetch(deadline,cookies,previous,CxDirectRoster::get);
    }
    static Result fetch(long deadline,Function<String,String> cookies,JSONArray previous,Transport transport)throws Exception{
        remaining(deadline);
        String cookie=validCookie(cookies.apply(URL));if(cookie==null)return null;
        Response response=transport.get(URL,cookie,deadline);
        if(response==null||response.status()!=200||!CxSessionGuard.sameAccount(cookie,validCookie(cookies.apply(URL))))return null;
        remaining(deadline);
        return parse(response.body(),previous);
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
            int status=c.getResponseCode();if(status!=200)return new Response(status,null);
            String content=c.getContentType();if(content==null)return null;
            String type=content.toLowerCase(Locale.ROOT);if(!(type.contains("json")||type.contains("javascript")||type.startsWith("text/plain")))return null;
            if(c.getContentLengthLong()>MAX_BYTES)return null;
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];
                for(int n;(n=in.read(buffer))!=-1;){
                    remaining(deadline);if(out.size()+n>MAX_BYTES)return null;out.write(buffer,0,n);
                }
                return new Response(status,StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                        .decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString());
            }
        }finally{c.disconnect();}
    }
    private static String numeric(Object v){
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
    static Result parse(String raw,JSONArray previous)throws Exception{
        if(raw==null||raw.isBlank()||raw.length()>MAX_BYTES)throw new IOException("invalid roster body");
        JSONObject body=new JSONObject(raw);Object status=body.opt("result");
        if(!"1".equals(numeric(status)))throw new IOException("roster success not confirmed");
        JSONArray channels=body.optJSONArray("channelList");if(channels==null||channels.length()>MAX_CHANNELS)throw new IOException("invalid roster channels");
        Map<CxDirectWorkList.Identity,JSONObject> old=known(previous),rows=new LinkedHashMap<>();
        Set<CxDirectWorkList.Identity> conflicts=new HashSet<>();
        Map<String,CxDirectWorkList.Identity> assignedIds=new HashMap<>();
        boolean partial=false;
        for(int i=0;i<channels.length();i++){
            JSONObject channel=channels.optJSONObject(i),content=channel==null?null:channel.optJSONObject("content");
            if(content==null){partial=true;continue;}
            String clazz=numeric(content.opt("id")),cpi=numeric(channel.opt("cpi"));
            JSONObject course=content.optJSONObject("course");JSONArray data=course==null?null:course.optJSONArray("data");
            // The reference falls back to guessed course IDs for malformed
            // channels. Do not do so; missing IDs/cpi mean this row is unverified.
            if(clazz.isEmpty()||cpi.isEmpty()||data==null||data.length()==0){partial=true;continue;}
            for(int n=0;n<data.length();n++){
                if(rows.size()>=MAX_ROWS)throw new IOException("roster row limit");
                JSONObject item=data.optJSONObject(n);
                if(item==null){partial=true;continue;}
                String id=numeric(item.opt("id")),title=text(item.opt("name"));
                if(id.isEmpty()||title.isBlank()){partial=true;continue;}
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
        for(var key:conflicts)rows.remove(key);
        if(channels.length()>0&&rows.isEmpty())throw new IOException("no verified course row");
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
