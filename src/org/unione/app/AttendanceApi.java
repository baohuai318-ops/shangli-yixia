package org.unione.app;

import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.net.URI;
import java.net.URL;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Read-only student attendance adapter. Endpoint/schema attribution: BigSilverFish/usst-jwgl-client
 * (GPL-3.0, 0eba3fa0d5c3edd1e2f7fc7250bdc97a18f5f79e), TronClassRollcallApi.kt and
 * RollcallWriteResult.kt. This Java implementation is independent; it deliberately omits
 * device-ID generation, cross-account requests, roster access, QR decoding, and writes.
 */
final class AttendanceApi {
    static final String ORIGIN="https://1906.usst.edu.cn";
    static final String ME=ORIGIN+"/api/users/me";
    static final String ONGOING=ORIGIN+"/api/radar/rollcalls?api_version=1.1.0";
    private static final int BODY_LIMIT=512*1024, MAX_EVENTS=100;
    enum State { CONFIRMED, NOT_CONFIRMED, UNKNOWN }
    enum Type {
        QR("扫码"), NUMBER("数字口令"), RADAR("雷达定位"), SELF("自主签到"), OTHER("其他");
        final String title; Type(String title){this.title=title;}
    }
    record Event(long id,long courseId,String title,Type type,boolean expired,State state) {}
    record Snapshot(long userId,List<Event> events) {}
    interface Reader { String get(String url) throws IOException; }
    enum Stage {
        SESSION("校园会话"), IDENTITY("本人身份"), ONGOING("课堂活动"), HISTORY("本人记录");
        final String label; Stage(String label){this.label=label;}
    }
    enum Category {
        LOGIN("会话未获授权"), DENIED("学校拒绝访问"), HTTP("学校服务异常"), MIME("返回非数据页面"),
        FORMAT("数据格式不符合预期"), SIZE("响应超出限制"), NETWORK("网络请求未完成"), CHANGED("账号会话已变化");
        final String label; Category(String label){this.label=label;}
    }
    static class ReadFailure extends IOException {
        final Stage stage; final Category category; final int status;
        ReadFailure(Stage stage,Category category,int status){this.stage=stage;this.category=category;this.status=status;}
        String diagnostic(){return "stage="+stage.name()+" category="+category.name()+(status>0?" http="+status:"");}
        String description(){return stage.label+"："+category.label+(status>0?"（HTTP "+status+"）":"");}
    }
    static final class LoginRequired extends ReadFailure {
        LoginRequired(){this(Stage.SESSION,0);}
        LoginRequired(Stage stage,int status){super(stage,Category.LOGIN,status);}
    }
    static Stage stage(String url){return ME.equals(url)?Stage.IDENTITY:ONGOING.equals(url)?Stage.ONGOING:Stage.HISTORY;}
    private AttendanceApi(){}

    static boolean allowed(String url){
        try{
            URI u=URI.create(url);
            if(!"https".equals(u.getScheme())||!"1906.usst.edu.cn".equals(u.getHost())||u.getPort()!=-1
                    ||u.getUserInfo()!=null||u.getRawFragment()!=null)return false;
            return ME.equals(url)||ONGOING.equals(url)
                    ||u.getRawQuery()==null&&u.getRawPath().matches("/api/course/[1-9][0-9]{0,15}/student/[1-9][0-9]{0,15}/rollcalls");
        }catch(RuntimeException e){return false;}
    }

    static String history(long course,long user) {
        if(course<=0||user<=0)throw new IllegalArgumentException();
        String url=ORIGIN+"/api/course/"+course+"/student/"+user+"/rollcalls";
        if(!allowed(url))throw new IllegalArgumentException();
        return url;
    }

    /** Only exact validated GETs; never follow authentication or external redirects. */
    /** A session_id already issued by this exact first-party origin may also be
     * carried in its documented x-session-id header; never generate a token. */
    static String sessionHeader(String cookie){
        if(cookie==null||cookie.contains("\r")||cookie.contains("\n"))return "";String found="";
        for(String pair:cookie.split(";")){String[] kv=pair.trim().split("=",2);if(kv.length!=2||!"session_id".equals(kv[0]))continue;
            String v=kv[1];if(!v.matches("[A-Za-z0-9._~%+/=-]{6,1024}")||!found.isEmpty()&&!found.equals(v))return "";found=v;}
        return found;
    }
    static String get(String url,String cookie,String userAgent) throws IOException {
        if(!allowed(url))throw new ReadFailure(Stage.SESSION,Category.DENIED,0);
        Stage stage=stage(url);
        if(cookie==null||cookie.isBlank()||cookie.indexOf('\r')>=0||cookie.indexOf('\n')>=0)
            throw new LoginRequired(stage,0);
        HttpsURLConnection connection=null;
        int code=0;
        try{
            connection=(HttpsURLConnection)new URL(url).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");
            connection.setUseCaches(false);
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("Accept","application/json, text/plain;q=0.8");
            // Ordinary browser AJAX headers; actual current WebView user agent only.
            // No mobile-client identity, x-session-id, device ID or OAuth credential is synthesized.
            connection.setRequestProperty("X-Requested-With","XMLHttpRequest");
            connection.setRequestProperty("Accept-Language","zh-CN,zh;q=0.9");
            if(userAgent!=null&&!userAgent.isBlank()&&userAgent.indexOf('\r')<0&&userAgent.indexOf('\n')<0)
                connection.setRequestProperty("User-Agent",userAgent);
            connection.setRequestProperty("Cookie",cookie);String officialSession=sessionHeader(cookie);if(!officialSession.isEmpty())connection.setRequestProperty("x-session-id",officialSession);
            code=connection.getResponseCode();
            if(code==401||code>=300&&code<400)throw new LoginRequired(stage,code);
            if(code==403)throw new ReadFailure(stage,Category.DENIED,code);
            if(code!=200)throw new ReadFailure(stage,Category.HTTP,code);
            if(!acceptableMediaType(connection.getContentType()))throw new ReadFailure(stage,Category.MIME,code);
            try(InputStream in=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] bytes=new byte[4096];
                for(int n;(n=in.read(bytes))!=-1;){
                    if(out.size()+n>BODY_LIMIT)throw new ReadFailure(stage,Category.SIZE,code);
                    out.write(bytes,0,n);
                }
                String raw;
                try{raw=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString();}
                catch(java.nio.charset.CharacterCodingException invalid){throw new ReadFailure(stage,Category.FORMAT,code);}
                try{jsonValue(raw);}catch(JSONException invalid){throw new ReadFailure(stage,Category.FORMAT,code);}
                return raw;
            }
        }catch(ReadFailure known){throw known;}
        catch(IOException|RuntimeException transport){throw new ReadFailure(stage,Category.NETWORK,code);}
        finally{if(connection!=null)connection.disconnect();}
    }
    static boolean acceptableMediaType(String value){
        if(value==null)return false;
        String type=value.split(";",2)[0].trim().toLowerCase(Locale.ROOT);
        return type.equals("application/json")||type.equals("text/plain")
                ||type.startsWith("application/")&&type.endsWith("+json");
    }
    static Object jsonValue(String raw)throws JSONException {
        if(raw==null||raw.length()>BODY_LIMIT)throw new JSONException("Invalid JSON");
        String value=raw.trim();
        if(value.isEmpty()||!(value.startsWith("{")&&value.endsWith("}")||value.startsWith("[")&&value.endsWith("]")))
            throw new JSONException("Invalid JSON envelope");
        JSONTokener tokenizer=new JSONTokener(value);
        Object parsed=tokenizer.nextValue();
        if(!(parsed instanceof JSONObject||parsed instanceof JSONArray)||tokenizer.nextClean()!=0)
            throw new JSONException("Unexpected JSON value");
        return parsed;
    }
    static JSONObject jsonObject(String raw)throws JSONException {
        Object value=jsonValue(raw);
        if(!(value instanceof JSONObject))throw new JSONException("Expected JSON object");
        return (JSONObject)value;
    }
    private static long id(JSONObject o,String... keys)throws JSONException {
        long answer=0;
        for(String key:keys){
            if(o.isNull(key))continue;
            Object val=o.get(key);
            String raw=val instanceof String||val instanceof Integer||val instanceof Long?val.toString():"";
            if(!raw.matches("[1-9][0-9]{0,15}"))throw new JSONException("Bad identifier");
            long next=Long.parseLong(raw);
            if(answer!=0&&answer!=next)throw new JSONException("Conflicting identifiers");
            answer=next;
        }
        return answer;
    }
    static long ownId(String raw)throws JSONException {
        JSONObject me=jsonObject(raw);
        JSONObject nested=me.optJSONObject("user");
        long outer=id(me,"id","user_id");
        long inner=nested==null?0:id(nested,"id","user_id");
        if(outer!=0&&inner!=0&&outer!=inner)throw new JSONException("Conflicting user");
        long result=outer==0?inner:outer;
        if(result<=0)throw new JSONException("No authenticated user");
        return result;
    }
    private static String clean(JSONObject o,String...keys)throws JSONException {
        String answer="";
        for(String key:keys){
            if(o.isNull(key))continue;
            Object raw=o.get(key);
            if(!(raw instanceof String))throw new JSONException("Bad status");
            String v=((String)raw).trim().toLowerCase(Locale.ROOT);
            if(v.isEmpty()||"null".equals(v))continue;
            if(!answer.isEmpty()&&!answer.equals(v))throw new JSONException("Conflicting status");
            answer=v;
        }
        return answer;
    }
    private static String title(JSONObject o){
        for(String key:new String[]{"course_title","courseName","course_name","title"}){
            Object raw=o.opt(key);
            if(raw instanceof String){
                String s=((String)raw).trim();
                if(!s.isEmpty()&&s.length()<=250)return s;
            }
        }
        return "课堂活动";
    }
    private static State classify(JSONObject row,boolean personalHistory)throws JSONException {
        String student=clean(row,"student_status","student_rollcall_status","statusType");
        // Activity-level top status is not personal attendance. Only the student's own history
        // may use its top-level status as fallback. A contradiction is not successful attendance.
        String fallback=personalHistory?clean(row,"status"):"";
        String value=student.isEmpty()?fallback:student;
        if(value.equals("on_call_fine")||value.equals("on_call_arrive_late")||value.equals("on_call_leave_early")
                ||value.equals("on_call_arrive_late_leave_early")||value.equals("present")||value.equals("attended")
                ||value.equals("late")||value.equals("leave_early"))return State.CONFIRMED;
        if(value.equals("absent")||value.equals("on_call")||value.equals("in_progress"))return State.NOT_CONFIRMED;
        return State.UNKNOWN;
    }
    private static Type fromToken(String t){
        return switch(t) {
            case "qr","qr_code","qr_rollcall" -> Type.QR;
            case "number" -> Type.NUMBER;
            case "radar","roomis" -> Type.RADAR;
            case "self_registration" -> Type.SELF;
            default -> Type.OTHER;
        };
    }
    private static Type type(JSONObject o)throws JSONException {
        Set<Type> variants=new HashSet<>();
        for(String key:new String[]{"type","source"}){
            Type t=fromToken(o.optString(key,"").trim().toLowerCase(Locale.ROOT));
            if(t!=Type.OTHER)variants.add(t);
        }
        for(String key:new String[]{"is_number","is_radar","is_self_registration"}){
            if(o.isNull(key))continue;
            if(!(o.get(key) instanceof Boolean))throw new JSONException("Bad activity type");
            if(o.getBoolean(key))variants.add(key.equals("is_number")?Type.NUMBER:key.equals("is_radar")?Type.RADAR:Type.SELF);
        }
        if(variants.size()>1)return Type.OTHER;
        return variants.isEmpty()?Type.OTHER:variants.iterator().next();
    }
    static List<Event> parseOngoing(String raw)throws JSONException {
        JSONArray arr=jsonObject(raw).optJSONArray("rollcalls");
        if(arr==null||arr.length()>MAX_EVENTS)throw new JSONException("Bad activity list");
        List<Event> result=new ArrayList<>(); Set<Long> ids=new HashSet<>();
        for(int i=0;i<arr.length();i++){
            JSONObject row=arr.getJSONObject(i);
            long event=id(row,"id","rollcallId","rollcall_id");
            long course=id(row,"courseId","course_id");
            if(event<=0||!ids.add(event))throw new JSONException("Duplicate/missing event");
            if(!row.isNull("is_expired")&&!(row.get("is_expired") instanceof Boolean))throw new JSONException("Bad expiry");
            result.add(new Event(event,course,title(row),type(row),row.optBoolean("is_expired",false),classify(row,false)));
        }
        return Collections.unmodifiableList(result);
    }
    static State parseHistory(String raw,long event)throws JSONException {
        Object value=jsonValue(raw);
        JSONArray arr;
        if(value instanceof JSONArray)arr=(JSONArray)value;
        else if(value instanceof JSONObject){
            JSONObject root=(JSONObject)value;
            arr=root.optJSONArray("rollcalls");if(arr==null)arr=root.optJSONArray("data");
        }else arr=null;
        if(arr==null||arr.length()>300)throw new JSONException("Bad personal history");
        State found=null;
        for(int i=0;i<arr.length();i++){
            JSONObject row=arr.getJSONObject(i);
            long candidate=id(row,"rollcall_id","rollcallId");
            if(candidate==0)candidate=id(row,"id");
            if(candidate<=0)throw new JSONException("Bad history identifier");
            if(candidate==event){
                if(found!=null)throw new JSONException("Duplicate history event");
                found=classify(row,true);
            }
        }
        return found==null?State.UNKNOWN:found;
    }
    private static long identity(Reader read)throws IOException{
        try{return ownId(read.get(ME));}
        catch(ReadFailure known){throw known;}
        catch(JSONException invalid){throw new ReadFailure(Stage.IDENTITY,Category.FORMAT,200);}
        catch(IOException unknown){throw new ReadFailure(Stage.IDENTITY,Category.NETWORK,0);}
    }
    interface WebIdentity { long read() throws IOException; }
    /** This fallback is only exposed to browser-session read-only callers. */
    private static long webIdentity(Reader read,WebIdentity profile)throws IOException {
        try{return identity(read);}catch(ReadFailure failure){
            if(failure.stage!=Stage.IDENTITY||failure.status!=404||profile==null)throw failure;
            try{long uid=profile.read();if(uid>0)return uid;}catch(IOException unavailable){ }
            throw failure;
        }
    }
    static Snapshot refresh(Reader read)throws IOException {return refreshWeb(read,null);}
    static Snapshot refreshWeb(Reader read,WebIdentity profile)throws IOException {
        long uid;
        try{uid=webIdentity(read,profile);}catch(ReadFailure identityFailure){
            // Some web sessions expose the activity list but not mobile profile metadata.
            // A 404 here is not a sign-in grant: allow an independently authorized list
            // response only, without declaring anyone's attendance confirmed or enabling history.
            if(identityFailure.stage!=Stage.IDENTITY||identityFailure.status!=404)throw identityFailure;uid=0;
        }
        try{List<Event> events=parseOngoing(read.get(ONGOING));if(uid==0){List<Event> unknown=new ArrayList<>();for(Event e:events)unknown.add(new Event(e.id(),e.courseId(),e.title(),e.type(),e.expired(),State.UNKNOWN));events=List.copyOf(unknown);}return new Snapshot(uid,events);}
        catch(ReadFailure known){throw known;}
        catch(JSONException invalid){throw new ReadFailure(Stage.ONGOING,Category.FORMAT,200);}
        catch(IOException unknown){throw new ReadFailure(Stage.ONGOING,Category.NETWORK,0);}
    }

    static State verify(Reader read,long expectedUid,Event event)throws IOException {return verifyWeb(read,null,expectedUid,event);}
    static State verifyWeb(Reader read,WebIdentity profile,long expectedUid,Event event)throws IOException {
        long uid=webIdentity(read,profile);
        if(uid!=expectedUid)throw new ReadFailure(Stage.SESSION,Category.CHANGED,0);
        if(event.courseId<=0)return State.UNKNOWN;
        try{return parseHistory(read.get(history(event.courseId,uid)),event.id);}
        catch(ReadFailure known){throw known;}
        catch(JSONException invalid){throw new ReadFailure(Stage.HISTORY,Category.FORMAT,200);}
        catch(IOException unknown){throw new ReadFailure(Stage.HISTORY,Category.NETWORK,0);}
    }
}