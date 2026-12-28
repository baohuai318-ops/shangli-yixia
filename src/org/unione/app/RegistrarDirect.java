package org.unione.app;

import org.json.*;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.regex.*;

/** Read-only query paths and field names adapted from BigSilverFish/usst-jwgl-client
 * (GPL-3.0, 0eba3fa0d5c3edd1e2f7fc7250bdc97a18f5f79e), JwglClient.kt and
 * JwglTimetableParser.kt. Independent Java implementation; no auth bypass, no
 * arbitrary routes, no logging or storage of session information, no writes.
 */
final class RegistrarDirect {
    static final String ORIGIN="https://jwgl.usst.edu.cn", MENU=ORIGIN+"/jwglxt/xtgl/index_initMenu.html";
    static final String PLAN=ORIGIN+"/jwglxt/xsxy/xsxyqk_cxXsxyqkIndex.html?gnmkdm=N105515&layout=default";
    static final String GRADES=ORIGIN+"/jwglxt/cjcx/cjcx_cxXsfxcjIndex.html?doType=query";
    static final String EXAMS=ORIGIN+"/jwglxt/kwgl/kscx_cxXsksxxIndex.html?doType=query&gnmkdm=N358105";
    static final String TIMETABLE=ORIGIN+"/jwglxt/design/funcData_cxFuncDataList.html?func_widget_guid=9E9DD19148A270AFE0550113465EF1CF";
    static final String STANDARD_TIMETABLE=ORIGIN+"/jwglxt/kbcx/xskbcx_cxXsgrkb.html";
    static final String RANK=ORIGIN+"/jwglxt/cjpmtj/cjpmtj_cxLnCjpmtjIndex.html?doType=query&gnmkdm=N309110";
    private static final int MAX=4*1024*1024, PAGE=500;
    record Ranking(int rank,int total,String term,String statTime){}
    private record Query(String url,String referer,Map<String,String> fields){}
    private RegistrarDirect(){}
    static boolean allowed(String url){return Set.of(GRADES,EXAMS,TIMETABLE,STANDARD_TIMETABLE,RANK).contains(url);}
    private static Query query(String kind,AcademicTerm term){
        var fields=new LinkedHashMap<String,String>();
        fields.put("xnm",(kind.equals("schedule")||kind.equals("exams"))?String.valueOf(term.year()):"");
        fields.put("xqm",(kind.equals("schedule")||kind.equals("exams"))?(term.semester()==1?"3":"12"):"");
        fields.put("_search","false");fields.put("nd",String.valueOf(System.currentTimeMillis()));
        fields.put("queryModel.showCount",kind.equals("rank")?"100":String.valueOf(PAGE));fields.put("queryModel.currentPage","1");
        fields.put("queryModel.sortName",kind.equals("exams")?"kssj":kind.equals("rank")?"czsj":"");
        fields.put("queryModel.sortOrder",kind.equals("rank")?"desc":"asc");
        if(!kind.equals("grades"))fields.put("time","0");
        return switch(kind){
            case "grades" -> new Query(GRADES,MENU,fields);
            case "exams" -> {fields.put("ksmcdm","");fields.put("kspmc","");yield new Query(EXAMS,ORIGIN+"/jwglxt/kwgl/kscx_cxXsksxxIndex.html?gnmkdm=N358105",fields);}
            case "schedule" -> new Query(TIMETABLE,ORIGIN+"/jwglxt/design/viewFunc_cxDesignFuncPageIndex.html?gnmkdm=N255077&layout=default",fields);
            case "rank" -> {fields.put("tjlx","1");for(String key:List.of("tjkssj","sfzx","xjzt","zyfx_id"))fields.put(key,"");yield new Query(RANK,ORIGIN+"/jwglxt/cjpmtj/cjpmtj_cxLnCjpmtjIndex.html?gnmkdm=N309110&layout=default",fields);}
            default -> throw new IllegalArgumentException("query not allowlisted");
        };
    }
    static Map<String,String> scheduleFields(AcademicTerm term){return Map.copyOf(query("schedule",term).fields());}
    static Map<String,String> standardScheduleFields(AcademicTerm term){return Map.of("xnm",String.valueOf(term.year()),"xqm",term.semester()==1?"3":"12","kzlx","ck");}
    private static Query standardScheduleQuery(AcademicTerm term){return new Query(STANDARD_TIMETABLE,ORIGIN+"/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N2151",standardScheduleFields(term));}
    private static String encode(String value){try{return URLEncoder.encode(value,"UTF-8");}catch(java.io.UnsupportedEncodingException impossible){throw new IllegalStateException(impossible);}}
    private static String form(Map<String,String> f){StringJoiner j=new StringJoiner("&");for(var e:f.entrySet())j.add(encode(e.getKey())+"="+encode(e.getValue()));return j.toString();}
    private static boolean header(String value){return value!=null&&!value.isBlank()&&value.length()<=32768&&value.indexOf('\r')<0&&value.indexOf('\n')<0;}
    /** Cookie ordering may vary by WebView version; every unique name/value must still match. */
    static boolean sameCookies(String left,String right){
        if(!header(left)||!header(right))return false;
        if(left.equals(right))return true;
        Map<String,String> a=cookiePairs(left),b=cookiePairs(right);
        return a!=null&&b!=null&&a.equals(b);
    }
    private static Map<String,String> cookiePairs(String raw){
        Map<String,String> pairs=new HashMap<>();
        for(String part:raw.split(";",-1)){
            int eq=part.indexOf('=');if(eq<=0)return null;
            String key=part.substring(0,eq).trim(),value=part.substring(eq+1).trim();
            if(key.isEmpty()||pairs.putIfAbsent(key,value)!=null)return null;
        }
        return pairs;
    }
    static boolean sessionSame(Function<String,String> cookies,String baseline){try{return sameCookies(baseline,cookies.apply(MENU));}catch(RuntimeException unavailable){return false;}}
    static boolean currentRead(java.util.function.BooleanSupplier active,Function<String,String> cookies,String baseline){
        return active.getAsBoolean()&&sessionSame(cookies,baseline)&&active.getAsBoolean();
    }
    static JSONObject read(String kind,AcademicTerm term,Function<String,String> cookies,String baseline,String ua)throws Exception{
        if("schedule".equals(kind))return scheduleWithFallback(
                ()->parseSchedule(term,fetch(query(kind,term),cookies,baseline,ua)),
                ()->parseStandardSchedule(term,fetch(standardScheduleQuery(term),cookies,baseline,ua)));
        String raw=fetch(query(kind,term),cookies,baseline,ua);
        return parse(kind,term,raw);
    }
    static Ranking readRanking(Function<String,String> cookies,String baseline,String ua)throws Exception{return parseRank(fetch(query("rank",AcademicTerm.now()),cookies,baseline,ua));}
    private static String fetch(Query q,Function<String,String> cookies,String baseline,String ua)throws Exception{
        if(!allowed(q.url())||!header(ua)||!sessionSame(cookies,baseline))throw new IOException("no current official session");
        String scoped=cookies.apply(q.url());if(!header(scoped))throw new IOException("no scoped official session");
        HttpsURLConnection c=(HttpsURLConnection)new URL(q.url()).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestMethod("POST");c.setConnectTimeout(3000);c.setReadTimeout(q.url().equals(STANDARD_TIMETABLE)?10000:4500);
            c.setRequestProperty("Cookie",scoped);c.setRequestProperty("User-Agent",ua);c.setRequestProperty("Referer",q.referer());
            c.setRequestProperty("X-Requested-With","XMLHttpRequest");c.setRequestProperty("Accept","application/json, text/javascript, */*; q=0.01");
            c.setRequestProperty("Cache-Control","no-store");c.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8");
            byte[] bytes=form(q.fields()).getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
            if(!sessionSame(cookies,baseline))throw new IOException("session changed");
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            int status=c.getResponseCode();if(status==500||status==502||status==503||status==504)throw new IOException("temporary_http");
            if(status!=200||c.getContentLengthLong()>MAX)throw new IOException("official query unsuccessful");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;long time=System.nanoTime()+5_000_000_000L;
                while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted()||System.nanoTime()>time||out.size()+n>MAX)throw new IOException("official query timeout");out.write(b,0,n);}
                if(!sessionSame(cookies,baseline)||!sameCookies(scoped,cookies.apply(q.url())))throw new IOException("session changed");
                String raw=clean(out.toString(StandardCharsets.UTF_8.name()));if(!raw.trim().startsWith("{")||raw.indexOf('\ufffd')>=0)throw new IOException("invalid response");return raw;
            }
        }finally{c.disconnect();}
    }
    private static String value(JSONObject o,String key){if(!o.has(key)||o.isNull(key))return "";Object val=o.opt(key);if(!(val instanceof String||val instanceof Number))return "";String s=String.valueOf(val).trim();return s.length()<=500&&!s.equalsIgnoreCase("null")?s:"";}
    private static String first(JSONObject o,String... keys){for(String k:keys){String v=value(o,k);if(!v.isEmpty())return v;}return "";}
    private static String need(JSONObject o,String... keys)throws IOException{String v=first(o,keys);if(v.isBlank()||v.contains("<")||v.contains(">"))throw new IOException("missing field");return v;}
    private static int integer(String text)throws IOException{if(!text.matches("[0-9]{1,6}"))throw new IOException("invalid integer");return Integer.parseInt(text);}
    private static String term(JSONObject item,String year,String sem)throws Exception{
        return termKey(need(item,year),need(item,sem));
    }
    // XQM is a code. Its third semester (16) must not be hidden by a
    // display value "3", which older termKey callers accept as a first-term code.
    static boolean thirdTermCode(JSONObject row){
        return "16".equals(value(row,"xqm"))||"16".equals(value(row,"XQM"));
    }
    static String termKey(String y,String s)throws IOException{
        y=y.replace('—','-').replace('–','-').replace('/','-').replaceFirst("学年$","").trim();
        s=s.replaceFirst("^第([12])学期$","$1").replaceFirst("^([12])学期$","$1");
        if(y.matches("20[0-9]{2}"))y=y+"-"+(Integer.parseInt(y)+1);
        s=switch(s){case "1","3","第一学期","一","秋","秋季","秋季学期","秋学期","上学期"->"1";case "2","12","第二学期","二","春","春季","春季学期","春学期","下学期"->"2";default->"";};
        if(!y.matches("20[0-9]{2}-20[0-9]{2}")||s.isEmpty())throw new IOException("unknown term");
        String key=y+"-"+s;if(AcademicTerm.identify(key)==null)throw new IOException("unknown term");return key;
    }
    private static String examTerm(JSONObject v,AcademicTerm requested,String time)throws Exception {
        if(thirdTermCode(v))throw new IOException("unknown term");
        String y=first(v,"xnmmc","xnm"),s=first(v,"xqmmc","xqm");
        if(!y.isEmpty()||!s.isEmpty()){
            String year=y.matches("20[0-9]{2}")?y+"-"+(Integer.parseInt(y)+1):y;
            String n=switch(s){case "1","3","第一学期","一"->"1";case "2","12","第二学期","二"->"2";default->"";};
            if(!year.matches("20[0-9]{2}-20[0-9]{2}")||n.isBlank())throw new IOException("unknown term");
            AcademicTerm found=AcademicTerm.identify(year+"-"+n);if(found==null||!found.equals(requested))throw new IOException("unknown term");return found.key();
        }
        // The official query explicitly asks current xnm/xqm. For rows without
        // term fields, independently require the scheduled exam date to match.
        Instant date=ExamTime.read(time);if(date==null||!requested.equals(AcademicTerm.at(date.atZone(AcademicTerm.SHANGHAI).toLocalDate())))throw new IOException("unknown exam term");
        return requested.key();
    }
    private static final class RouteFailure extends IOException {
        final String fast,standard,prefix;
        RouteFailure(String fast,String standard){this("S",fast,standard);}
        RouteFailure(String prefix,String fast,String standard){super("read routes");this.prefix=prefix;this.fast=fast;this.standard=standard;}
    }
    static IOException planRouteFailure(Exception legacy,Exception modern){return new RouteFailure("P",failureCode(legacy),failureCode(modern));}
    static String failureCode(Exception problem){
        if(problem instanceof RouteFailure route)return route.standard;
        if(problem instanceof java.net.SocketTimeoutException)return "timeout";
        if(problem instanceof java.net.ConnectException||problem instanceof java.net.UnknownHostException)return "network";
        if(problem instanceof org.json.JSONException)return "json_shape";
        if(problem instanceof java.time.DateTimeException)return "date_shape";
        String message=problem.getMessage();if(message==null)return "io_other";
        return switch(message){
            case "no current official session","no scoped official session","session changed","session"->"session";
            case "official query unsuccessful","http_status"->"http_status";case "official query timeout","timeout"->"timeout";
            case "temporary_http"->"temporary_http";
            case "invalid response","bad response","query error"->"response_shape";case "missing/nonpositive rows"->"empty_rows";
            case "incomplete result","unknown completeness","multiple pages","wrong page"->"pagination";
            case "missing field","missing row","invalid credits","invalid grade point"->"row_shape";
            case "unknown term","wrong timetable semester","unknown exam term"->"term_shape";
            case "unknown exam time","unknown timetable slot","unknown week range","unrecognized timetable"->"schedule_shape";
            case "ambiguous identity","ambiguous classroom association"->"ambiguous";
            case "no verified timetable rows","no verified exam rows"->"row_shape";
            case "tree_shape","course_shape","owner_shape","response_shape","row_shape","schedule_shape","term_shape","ambiguous","pagination","plan_title","plan_parent","plan_number","plan_conflict","plan_id","plan_attrs","plan_pass","plan_nodes","plan_roots","plan_graph"->message;
            default->"io_other";
        };
    }
    static String diagnosticCode(Exception problem){
        if(problem instanceof RouteFailure route)return route.prefix+"-"+route.fast+"/"+route.standard;
        return failureCode(problem);
    }
    static String safeDiagnostic(String code){
        if(code==null)return "io_other";
        if(code.matches("[SP]-[a-z_]+/[a-z_]+")){
            String[] pieces=code.substring(2).split("/");
            if(knownDiagnostic(pieces[0])&&knownDiagnostic(pieces[1]))return code;
        }
        return knownDiagnostic(code)?code:"io_other";
    }
    private static boolean knownDiagnostic(String code){
        return Set.of("timeout","network","temporary_http","http_status","session","owner_shape","partial","cache","tree_shape","course_shape","row_shape","schedule_shape","term_shape","ambiguous","pagination","response_shape","json_shape","empty_rows","date_shape","io_other","plan_title","plan_parent","plan_number","plan_conflict","plan_id","plan_attrs","plan_pass","plan_nodes","plan_roots","plan_graph").contains(code);
    }
    private static boolean temporary(String code){return Set.of("timeout","network","temporary_http").contains(code);}
    static boolean retryable(Exception e){
        // Timetable calls have already spent their retry budget per route.
        if(e instanceof RouteFailure route&&"S".equals(route.prefix))return false;
        return temporary(failureCode(e));
    }
    static String failureLabel(String code){if((code.startsWith("S-")||code.startsWith("P-"))&&code.contains("/"))code=code.substring(code.indexOf('/')+1);return switch(code){
        case "timeout"->"连接超时";case "network"->"网络连接失败";case "temporary_http","http_status"->"教务接口暂不可用";
        case "session","owner_shape"->"认证状态需要确认";case "partial"->"仅读取到部分数据";case "cache"->"未能安全保存";
        case "tree_shape","course_shape","row_shape","schedule_shape","term_shape","ambiguous","pagination","response_shape","json_shape","empty_rows","date_shape","plan_title","plan_parent","plan_number","plan_conflict","plan_id","plan_attrs","plan_pass","plan_nodes","plan_roots","plan_graph"->"教务返回格式未兼容";
        default->"读取未完成";};}
    @FunctionalInterface interface ReadQuery{JSONObject read()throws Exception;}
    static JSONObject retryRead(ReadQuery query)throws Exception{
        try{return query.read();}catch(Exception first){
            if(!retryable(first)||Thread.currentThread().isInterrupted())throw first;
            Thread.sleep(350);return query.read();
        }
    }
    static String clean(String raw){return raw.trim().replaceFirst("^\\uFEFF","").trim();}
    static record ResultPage(JSONArray rows,boolean complete){}
    static ResultPage page(String raw,int limit,boolean allowPartial)throws Exception{
        return page(raw,limit,allowPartial,false);
    }
    private static ResultPage page(String raw,int limit,boolean allowPartial,boolean schedule)throws Exception{
        if(raw==null||raw.length()>MAX)throw new IOException("bad response");JSONObject root=new JSONObject(clean(raw));JSONArray rows=root.optJSONArray("items");if(rows==null||rows.length()>limit)throw new IOException("missing/nonpositive rows");
        if(root.has("error")&&!root.isNull("error")&&!Boolean.FALSE.equals(root.opt("error"))&&!"".equals(root.opt("error"))||Boolean.FALSE.equals(root.opt("success"))||Boolean.FALSE.equals(root.opt("status")))throw new IOException("query error");
        boolean known=false,truncated=false;
        for(String k:List.of("totalCount","totalResult"))if(root.has(k)&&!root.isNull(k)){
            int total=integer(value(root,k));
            if(total!=rows.length()){
                if(!schedule||total<rows.length()||rows.length()==0)throw new IOException("incomplete result");
                truncated=true;
            }
            known=true;
        }
        for(String k:List.of("totalPage","totalPages"))if(root.has(k)&&!root.isNull(k)){
            int pages=integer(value(root,k));
            if(pages>1){
                if(!schedule||rows.length()==0)throw new IOException("multiple pages");
                truncated=true;
            }else if(schedule&&pages==1)known=true;
        }
        if(root.has("currentPage")&&!root.isNull("currentPage")&&integer(value(root,"currentPage"))!=1)throw new IOException("wrong page");
        if(!known&&(!allowPartial||rows.length()==0))throw new IOException("unknown completeness");
        return new ResultPage(rows,known&&!truncated);
    }
    private static JSONArray all(String raw,int limit)throws Exception{ResultPage p=page(raw,limit,false);if(p.rows().length()==0)throw new IOException("missing/nonpositive rows");return p.rows();}
    private static java.math.BigDecimal decimal(String v,String failure)throws IOException{
        if(v.length()>64||!v.matches("(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)"))throw new IOException(failure);
        return new java.math.BigDecimal(v).stripTrailingZeros();
    }
    private static String timetableCredits(JSONObject o)throws IOException{
        java.math.BigDecimal exact=decimal(need(o,"xf"),"invalid credits");
        if(exact.compareTo(java.math.BigDecimal.valueOf(1000))>0)throw new IOException("invalid credits");
        return exact.toPlainString();
    }
    private static String gradeNumber(String value,boolean credits)throws IOException{
        String failure=credits?"invalid credits":"invalid grade point";
        java.math.BigDecimal n=decimal(value,failure);
        if(credits?n.compareTo(java.math.BigDecimal.valueOf(100))>=0:n.compareTo(java.math.BigDecimal.valueOf(5))>0)
            throw new IOException(failure);
        return n.toPlainString();
    }
    private static JSONObject row(String name,String code,String term)throws JSONException{return new JSONObject().put("name",name).put("code",code).put("term",term);}
    private static void add(Map<String,JSONObject> rows,String key,JSONObject row)throws Exception{JSONObject old=rows.putIfAbsent(key,row);if(old!=null&&!old.toString().equals(row.toString()))throw new IOException("ambiguous identity");}
    private static final Pattern SLOT=Pattern.compile("^(?:星期|周)([一二三四五六日天])第?([0-9]{1,2})(?:[-—~至]([0-9]{1,2}))?节\\{([^{}]{1,100})\\}$");
    private static JSONObject parseExams(AcademicTerm requested,String raw)throws Exception{
        ResultPage p=page(raw,PAGE,true);JSONArray items=p.rows();Map<String,JSONObject> rows=new LinkedHashMap<>();Set<String> conflicts=new HashSet<>();boolean partial=!p.complete();
        for(int i=0;i<items.length();i++){
            try{
                JSONObject v=items.getJSONObject(i);if("未放开不可查".equals(first(v,"kssj","kssj_str")))continue;String name=need(v,"kcmc"),code=first(v,"kch","kch_id");
                String time=first(v,"kssj","kssj_str").replace('：',':').replace('　',' '),room=first(v,"cdmc","jsmc");
                String t=examTerm(v,requested,time);String building=value(v,"jzwmc");if(!building.isBlank()&&!room.contains(building))room=building+(room.isBlank()?"":" ")+room;
                if(time.isBlank())time="待定";else if(ExamTime.read(time)==null&&!time.matches("(?:待定|未安排|暂无安排|暂未安排|待安排|时间待定|未确定|未知)"))throw new IOException("unknown exam time");
                String seat=first(v,"zwh","zw");if(!seat.isBlank())room+=(room.isBlank()?"":" · ")+"座位 "+seat;
                JSONObject candidate=row(name,code,t).put("time",time).put("room",room);String key=(code.isBlank()?name:code)+"/"+t+"/"+time;
                if(conflicts.contains(key)){partial=true;continue;}JSONObject prior=rows.putIfAbsent(key,candidate);if(prior!=null&&!prior.toString().equals(candidate.toString())){rows.remove(key);conflicts.add(key);partial=true;}
            }catch(Exception invalid){partial=true;}
        }
        if(rows.isEmpty()&&partial)throw new IOException("no verified exam rows");return new JSONObject().put("kind","exams").put("rows",new JSONArray(rows.values())).put("complete",!partial).put("empty",rows.isEmpty()).put("term",requested.key());
    }
    private static String notation(String raw){
        return raw.replace('～','~').replace('－','-').replace('–','-').replace('｛','{').replace('｝','}')
                .replace('　',' ').replace('\u00a0',' ').replaceAll("(?i)&nbsp;"," ")
                .replaceAll("(?i)<br\\s*/?>","\n").replace("\r\n","\n").replace('\r','\n');
    }
    private static String timetableField(JSONObject row,String field,boolean required)throws IOException{
        if(!row.has(field)||row.isNull(field)){
            if(required&&!row.has(field))throw new IOException("unrecognized timetable");
            return "";
        }
        Object raw=row.opt(field);
        if(!(raw instanceof String)||((String)raw).length()>4096)throw new IOException("unrecognized timetable");
        String value=notation((String)raw).trim();return value.equalsIgnoreCase("null")?"":value;
    }
    private static boolean blankTimetableField(JSONObject row,String field){
        if(!row.has(field)||row.isNull(field))return true;
        Object value=row.opt(field);
        return value instanceof String&&((String)value).trim().isEmpty();
    }
    private static String[] timetableParts(String value){
        // A separator inside the week list belongs to that slot, not the next classroom.
        StringBuilder fields=new StringBuilder(value);
        boolean weeks=false;
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c=='{')weeks=true;
            else if(c=='}')weeks=false;
            else if(weeks&&(c==';'||c=='；'))fields.setCharAt(i,',');
        }
        String[] parts=fields.toString().split("[;；\\n]",-1);int end=parts.length;
        while(end>0&&parts[end-1].isBlank())end--;
        return Arrays.copyOf(parts,end);
    }
    private static JSONObject timetableKeys(JSONObject v)throws Exception{
        for(String key:List.of("kcmc","kch","kch_id","xf","jxbmc","jxb","jxb_id","sksj","jxdd","xqj","jcs","zcd","cdmc","xnmc","xnmmc","xnm","xqmmc","xqm")){
            String upper=key.toUpperCase(Locale.ROOT);
            if(!v.has(upper))continue;
            if(v.isNull(upper)){
                if(!v.has(key)&&(key.equals("xqj")||key.equals("jcs")||key.equals("sksj")))v.put(key,JSONObject.NULL);
                continue;
            }
            if(v.has(key)&&!v.isNull(key)&&!value(v,key).equals(value(v,upper))){
                if(!key.equals("xf")||!timetableCredits(v).equals(timetableCredits(new JSONObject().put("xf",v.opt(upper)))))
                    throw new IOException("ambiguous identity");
            }
            v.put(key,v.opt(upper));
        }
        return v;
    }
    // Reject a positive contradiction even if a different alias matches. Incomplete or
    // unintelligible evidence only invalidates the affected row.
    private static boolean timetableTerm(JSONObject v,AcademicTerm requested)throws IOException{
        boolean year=false,semester=false,unknown=false;
        // Prefer the actual teaching-class display label. Its opaque IDs are
        // not additional semester fields; their embedded digits may identify
        // another administrative record, not this requested offering.
        String label=first(v,"jxbmc","jxb","jxb_id");
        AcademicTerm actual=AcademicTerm.identify(label);
        if(actual!=null&&!actual.equals(requested))throw new IOException("wrong timetable semester");
        // XQM is the code (3/12/16). A matching year cannot validate a
        // different semester. The calendar's short weeks are still regular weeks.
        if(thirdTermCode(v)||"3".equals(value(v,"xqmmc")))
            throw new IOException("wrong timetable semester");
        for(String key:List.of("xqmmc","xqm","xqmc","XQMC")){
            String display=value(v,key).replaceAll("\\s+","");
            if(display.matches("(?:[0-9]{4}[-—–/][0-9]{4}(?:学年)?)?第?[3三]学期"))
                throw new IOException("wrong timetable semester");
        }
        // xqmc is also the official timetable campus-name field. Non-semester
        // values in it must not reject a course. Retain compatibility with
        // responses where it explicitly contains a recognizable semester label.
        for(String key:List.of("xqmc","XQMC")){
            String raw=value(v,key);AcademicTerm combined=AcademicTerm.identify(raw);
            if(combined!=null){
                if(!combined.equals(requested))throw new IOException("wrong timetable semester");
                year=true;semester=true;
            }else if(raw.contains("学期")||raw.equals("秋季")||raw.equals("春季")){
                try{
                    String normalized=termKey(String.valueOf(requested.year()),raw);
                    if(!normalized.equals(requested.key()))throw new IOException("wrong timetable semester");
                    semester=true;
                }catch(IOException invalid){if("wrong timetable semester".equals(invalid.getMessage()))throw invalid;}
            }
        }
        for(String key:List.of("xnmmc","xnmc","xnm","xqmmc","xqm")){
            if(!v.has(key))continue;
            boolean isYear=key.startsWith("xn");
            String raw=value(v,key);
            if(raw.isBlank()){if(!v.isNull(key)&&!(v.opt(key) instanceof String))unknown=true;continue;}
            AcademicTerm combined=AcademicTerm.identify(raw);
            if(combined!=null){if(!combined.equals(requested))throw new IOException("wrong timetable semester");year=true;semester=true;continue;}
            String normalized;
            try{normalized=isYear?termKey(raw,String.valueOf(requested.semester())):termKey(String.valueOf(requested.year()),raw);}
            catch(IOException invalid){unknown=true;continue;}
            if(!normalized.equals(requested.key()))throw new IOException("wrong timetable semester");
            if(isYear)year=true;else semester=true;
        }
        // Both first-party queries are explicitly scoped to xnm/xqm. A row
        // with one verified component and the other omitted is valid (as is
        // the existing no-component format). A positive contradiction always
        // fails, while unknown fields without any corroboration remain partial.
        return !unknown||year||semester||actual!=null;
    }
    private static String weeks(String raw)throws IOException{
        String value=notation(raw).replaceAll("(?<![0-9])\\s+|\\s+(?![0-9])","")
                .replaceAll("(^|[,，、])第(?=[0-9])","$1").replaceAll("([-—~至])第(?=[0-9])","$1");
        if(value.matches(".*\\s.*")||!Agenda.validWeeks(value))throw new IOException("unknown week range");
        return value;
    }
    private static JSONObject parseSchedule(AcademicTerm requested,String raw)throws Exception{
        ResultPage p=page(raw,PAGE,true,true);JSONArray items=p.rows();Map<String,JSONObject> rows=new LinkedHashMap<>();
        Set<String> conflicts=new HashSet<>(),creditConflicts=new HashSet<>();
        boolean partial=!p.complete();String firstProblem=null;
        for(int i=0;i<items.length();i++){
            JSONObject v=items.optJSONObject(i);if(v==null){partial=true;if(firstProblem==null)firstProblem="row_shape";continue;}
            try{
                timetableKeys(v);
                if(!timetableTerm(v,requested)){partial=true;if(firstProblem==null)firstProblem="term_shape";continue;}
                String t=requested.key(),name=need(v,"kcmc"),code=need(v,"kch","kch_id");
                JSONObject course=row(name,code,t);
                String id=value(v,"kch_id");if(!id.isEmpty())course.put("courseId",id);
                if(value(v,"kch").isEmpty())course.put("codeIsId",true);
                String classId=value(v,"jxb_id");
                if(!classId.isBlank())course.put("classId",classId);
                // A missing credit does not invalidate an official meeting.
                // Malformed values still prevent an authoritative replacement.
                if(!value(v,"xf").isEmpty()||v.has("xf")&&!v.isNull("xf")&&!(v.opt("xf") instanceof String))
                    try{course.put("credit",timetableCredits(v));}catch(IOException unknown){partial=true;}
                String rooms=timetableField(v,"jxdd",false);
                // A verified course returned by the scoped enrollment query may have
                // no arranged time at all, including short-term offerings in older
                // semesters. Missing times are not a failed course read when there
                // is also no room, day, period or week evidence. Contradictory or
                // malformed meeting fields still fail normally.
                boolean unscheduled=rooms.isBlank()&&blankTimetableField(v,"xqj")&&blankTimetableField(v,"jcs")&&blankTimetableField(v,"zcd")&&blankTimetableField(v,"cdmc");
                String times=!v.has("sksj")&&unscheduled?"":timetableField(v,"sksj",true);
                Map<String,JSONObject> validated=new LinkedHashMap<>();
                if(times.isBlank()||times.equals("待排课")){
                    if(!rooms.isBlank())throw new IOException("unrecognized timetable");
                    add(validated,code+"/pending",course.put("meeting","待排课").put("room",""));
                }else{
                    String[] parts=timetableParts(times),places=rooms.isBlank()?new String[0]:rooms.split("[;；\\n]",-1);
                    int roomEnd=places.length;while(roomEnd>parts.length&&places[roomEnd-1].isBlank())roomEnd--;
                    places=Arrays.copyOf(places,roomEnd);
                    if(parts.length==0||(places.length!=0&&places.length!=parts.length))throw new IOException("ambiguous classroom association");
                    for(int j=0;j<parts.length;j++){
                        try{
                            if(Pattern.compile("[0-9]\\s+[0-9]").matcher(parts[j]).find())throw new IOException("unknown timetable slot");
                            Matcher m=SLOT.matcher(parts[j].replaceAll("\\s+",""));if(!m.matches())throw new IOException("unknown timetable slot");
                            int a=integer(m.group(2)),b=m.group(3)==null?a:integer(m.group(3));
                            if(a<1||b<a||b>13)throw new IOException("unknown week range");
                            String meeting="周"+m.group(1).replace("天","日")+" 第"+a+(b==a?"":"-"+b)+"节 "+weeks(m.group(4));
                            String room=places.length==0?"":places[j].trim();
                            if(room.contains("<")||room.contains(">"))throw new IOException("ambiguous classroom association");
                            add(validated,code+"/"+meeting+"/"+room,new JSONObject(course.toString()).put("meeting",meeting).put("room",room));
                        }catch(IOException invalidSlot){partial=true;if(firstProblem==null)firstProblem=failureCode(invalidSlot);}
                    }
                }
                for(var entry:validated.entrySet()){
                    String key=entry.getKey();if(conflicts.contains(key)){partial=true;continue;}
                    JSONObject candidate=entry.getValue(),prior=rows.putIfAbsent(key,candidate);
                    if(prior==null)continue;
                    if(!offering(prior).equals(offering(candidate))){
                        rows.remove(key);conflicts.add(key);partial=true;
                    }else if(!creditConflicts.contains(key)&&candidate.has("credit")){
                        if(!prior.has("credit"))prior.put("credit",candidate.getString("credit"));
                        else if(!prior.getString("credit").equals(candidate.getString("credit"))){
                            // A disputed weight does not invalidate the confirmed meeting.
                            prior.remove("credit");creditConflicts.add(key);partial=true;
                        }
                    }
                }
            }catch(IOException invalid){
                if("wrong timetable semester".equals(invalid.getMessage()))throw invalid;
                partial=true;if(firstProblem==null)firstProblem=failureCode(invalid);
            }
        }
        if(rows.isEmpty()&&partial)throw new IOException(firstProblem==null?"row_shape":firstProblem);
        Set<String> arranged=new HashSet<>();
        for(JSONObject r:rows.values())if(!pending(r))arranged.add(offering(r));
        rows.values().removeIf(r->pending(r)&&arranged.contains(offering(r)));
        return new JSONObject().put("kind","schedule").put("rows",new JSONArray(rows.values())).put("complete",!partial).put("empty",rows.isEmpty()).put("term",requested.key());
    }

    private static String gradeTerm(JSONObject v)throws IOException{
        String semester=value(v,"xqm"),year=value(v,"xnm");
        if(thirdTermCode(v))throw new IOException("unknown term");
        String y=need(v,"xnmmc","xnm"),s=need(v,"xqmmc","xqm"),key=termKey(y,s);
        if((!semester.isBlank()&&!termKey(y,semester).equals(key))||
                (!year.isBlank()&&!termKey(year,s).equals(key)))throw new IOException("unknown term");
        return key;
    }
    static JSONObject parse(String kind,AcademicTerm requested,String raw)throws Exception{
        if("exams".equals(kind))return parseExams(requested,raw);
        if("schedule".equals(kind))return parseSchedule(requested,raw);
        if(!"grades".equals(kind))throw new IOException("unknown kind");
        ResultPage p=page(raw,PAGE,true);JSONArray items=p.rows();
        Map<String,List<JSONObject>> groups=new LinkedHashMap<>();
        Set<String> rejected=new HashSet<>();
        boolean partial=!p.complete();
        for(int i=0;i<items.length();i++){
            String key=null;
            try{
                JSONObject v=items.optJSONObject(i);if(v==null)throw new IOException("missing row");
                String code=need(v,"kch","kch_id");
                String t=gradeTerm(v);
                key=code+"/"+t;
                String name=need(v,"kcmc"),grade=need(v,"bfzcj","cj"),gpa=value(v,"jd");
                JSONObject r=row(name,code,t).put("grade",grade).put("credit",gradeNumber(need(v,"xf"),true))
                        .put("gpa",gpa.isEmpty()?"":gradeNumber(gpa,false));
                if(!value(v,"kch_id").isEmpty())r.put("courseId",value(v,"kch_id"));
                if(value(v,"kch").isEmpty())r.put("codeIsId",true);
                String a=value(v,"ksxz"),b=value(v,"ksxzmc"),label=GradeAttempts.examNature(a,b);
                if(!label.isEmpty())r.put("examNature",label);
                else if(!GradeAttempts.examNature(a,"").isEmpty())r.put("natureConflict",true);
                groups.computeIfAbsent(key,k->new ArrayList<>()).add(r);
            }catch(IOException invalid){
                if(items.length()==1)throw invalid;
                if(key!=null)rejected.add(key);
                partial=true;
            }
        }
        JSONArray rows=new JSONArray();
        for(var entry:groups.entrySet()){
            if(rejected.contains(entry.getKey()))continue;
            JSONObject result=GradeAttempts.resolve(entry.getValue());
            if(result==null)partial=true;
            else rows.put(result);
        }
        if(rows.length()==0&&partial)throw new IOException("missing row");
        return new JSONObject().put("kind",kind).put("rows",rows).put("complete",!partial)
                .put("empty",rows.length()==0).put("term",requested.key());
    }
    private static boolean pending(JSONObject row){return "待排课".equals(row.optString("meeting"));}
    private static String offering(JSONObject r){
        return new JSONArray(List.of(r.optString("code"),r.optString("name"),r.optString("courseId"),r.optString("classId"))).toString();
    }
    private static boolean fastSufficient(JSONObject capture)throws JSONException{
        JSONArray rows=capture.getJSONArray("rows");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(pending(row)||!row.has("credit"))return false;
        }
        return rows.length()>0;
    }
    private static Map<String,String> publicCodes(JSONObject... captures)throws JSONException{
        Map<String,String> ids=new HashMap<>();Set<String> conflicting=new HashSet<>();
        for(JSONObject capture:captures){
            JSONArray rows=capture.getJSONArray("rows");
            for(int i=0;i<rows.length();i++){
                JSONObject r=rows.getJSONObject(i);String id=r.optString("courseId");
                if(id.isBlank()||r.optBoolean("codeIsId"))continue;
                String code=r.optString("code"),prior=ids.putIfAbsent(id,code);
                if(prior!=null&&!prior.equals(code))conflicting.add(id);
            }
        }
        for(String id:conflicting)ids.remove(id);
        return ids;
    }
    private static Map<String,List<JSONObject>> offerings(JSONObject capture,Map<String,String> publicCodes)throws JSONException{
        Map<String,List<JSONObject>> result=new LinkedHashMap<>();
        JSONArray rows=capture.getJSONArray("rows");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            String code=publicCodes.get(row.optString("courseId"));
            if(row.optBoolean("codeIsId")&&code!=null){
                row=new JSONObject(row.toString()).put("code",code);row.remove("codeIsId");
            }
            result.computeIfAbsent(row.getString("code"),k->new ArrayList<>()).add(row);
        }
        return result;
    }
    private static boolean compatible(List<JSONObject> a,List<JSONObject> b){
        for(String field:List.of("name","courseId","classId","credit")){
            String known="";
            for(List<JSONObject> group:List.of(a,b))for(JSONObject row:group){
                String value=row.optString(field);
                if(value.isBlank())continue;
                if(!known.isBlank()&&!known.equals(value))return false;
                known=value;
            }
        }
        return true;
    }
    // Compare the actual day, sections and week coverage, not merely how
    // the two legitimate school endpoints spell the same week range.
    private static boolean sameMeetingSlot(String a,String b){
        Agenda.Slot x=Agenda.parse(a),y=Agenda.parse(b);
        return x!=null&&x.equals(y)&&a.length()>=2&&b.length()>=2&&a.substring(0,2).equals(b.substring(0,2));
    }
    private static Set<Integer> meetingWeekSet(String meeting){
        Set<Integer> weeks=new HashSet<>();int end=meeting.indexOf('节');
        if(end>=0&&Agenda.validWeeks(meeting.substring(end+1).trim()))
            for(int i=1;i<=30;i++)if(Agenda.occurs(meeting,i))weeks.add(i);
        return weeks;
    }
    private static boolean covers(List<JSONObject> candidate,List<JSONObject> other){
        for(JSONObject r:other){
            if(pending(r))continue;
            String time=r.optString("meeting"),room=r.optString("room");
            Set<Integer> needed=meetingWeekSet(time),found=new HashSet<>();
            boolean exact=false;
            for(JSONObject row:candidate){
                String actualTime=row.optString("meeting"),actualRoom=row.optString("room");
                if(!room.isBlank()&&!room.equals(actualRoom))continue;
                if(time.equals(actualTime))exact=true;
                if(sameMeetingSlot(time,actualTime))found.addAll(meetingWeekSet(actualTime));
            }
            if(!exact&&(needed.isEmpty()||!found.containsAll(needed)))return false;
        }
        return true;
    }
    private static JSONObject combineSchedules(JSONObject fast,JSONObject standard)throws JSONException{
        if(!fast.getString("term").equals(standard.getString("term")))return fast;
        if(standard.getJSONArray("rows").length()==0)return fast;
        if(fast.getJSONArray("rows").length()==0)return standard;
        JSONObject primary=standard.optBoolean("complete")?standard:fast;
        JSONObject secondary=primary==fast?standard:fast;
        Map<String,String> aliases=publicCodes(primary,secondary);
        Map<String,List<JSONObject>> selected=offerings(primary,aliases);
        Set<String> ids=new HashSet<>();
        for(List<JSONObject> group:selected.values())for(JSONObject row:group)
            ids.add(row.optString("courseId",row.optString("code")));
        boolean complete=primary.optBoolean("complete");
        for(var entry:offerings(secondary,aliases).entrySet()){
            String code=entry.getKey();
            List<JSONObject> current=selected.get(code),other=entry.getValue();
            if(current==null){
                // Both complete first-party results can include distinct
                // enrolled courses (especially selected but not yet arranged).
                // A verified union preserves them rather than downgrading
                // solely because one route omits an otherwise valid record.
                if(other.stream().noneMatch(r->ids.contains(r.optString("courseId",code)))){
                    selected.put(code,other);
                    if(!secondary.optBoolean("complete"))complete=false;
                }else complete=false;
                continue;
            }
            boolean currentCovers=covers(current,other),otherCovers=covers(other,current);
            // A supplementary response must not invalidate a complete official
            // route when it has no extra verified meeting coverage. Older
            // metadata or alternate internal IDs do not erase valid data.
            if(!compatible(current,other)){
                if(!currentCovers)complete=false;
                continue;
            }
            boolean useOther=!currentCovers;
            if(useOther&&(!otherCovers||!secondary.optBoolean("complete")))complete=false;
            if(useOther&&!otherCovers)continue;
            List<JSONObject> chosen=useOther?other:current;
            List<JSONObject> alternate=useOther?current:other;
            // compatible() established a unique credit across this offering.
            // Only enrich a missing value; never change a verified one.
            String credit="";
            for(JSONObject r:alternate)if(r.has("credit")){credit=r.getString("credit");break;}
            List<JSONObject> enriched=new ArrayList<>();
            for(JSONObject r:chosen)enriched.add(r.has("credit")||credit.isEmpty()?r:new JSONObject(r.toString()).put("credit",credit));
            selected.put(code,enriched);
        }
        JSONArray merged=new JSONArray();
        for(List<JSONObject> group:selected.values())for(JSONObject row:group)merged.put(row);
        return new JSONObject(primary.toString()).put("rows",merged).put("complete",complete);
    }
    /** Keep the fast path, use the first-party structured timetable only as a bounded fallback. */
    static JSONObject scheduleWithFallback(ReadQuery fast,ReadQuery standard)throws Exception{
        JSONObject result=null;
        String fastCode="partial",standardCode="partial";
        for(int attempt=0;attempt<2;attempt++){
            if(attempt>0)Thread.sleep(350);
            if(Thread.currentThread().isInterrupted())throw new IOException("official query timeout");
            if(attempt==0||temporary(fastCode)){
                try{
                    result=fast.read();
                    if(result.optBoolean("complete")&&fastSufficient(result))return result;
                    fastCode="partial";
                }catch(Exception error){
                    fastCode=failureCode(error);
                    if("session".equals(fastCode)||Thread.currentThread().isInterrupted())throw error;
                }
            }
            if(Thread.currentThread().isInterrupted())throw new IOException("official query timeout");
            if(attempt==0||temporary(standardCode)){
                try{
                    JSONObject fallback=standard.read();
                    return result==null?fallback:combineSchedules(result,fallback);
                }catch(Exception error){
                    standardCode=failureCode(error);
                    if("session".equals(standardCode)||Thread.currentThread().isInterrupted())throw error;
                }
            }
            if((result!=null&&result.optBoolean("complete"))||(!temporary(fastCode)&&!temporary(standardCode)))break;
        }
        if(result!=null)return result;
        throw new RouteFailure(fastCode,standardCode);
    }
    static JSONObject parseStandardSchedule(AcademicTerm requested,String raw)throws Exception{
        if(raw==null||raw.length()>MAX)throw new IOException("bad response");JSONObject root=new JSONObject(clean(raw));
        if(root.has("error")&&!root.isNull("error")&&!Boolean.FALSE.equals(root.opt("error"))&&!"".equals(root.opt("error"))||Boolean.FALSE.equals(root.opt("success"))||Boolean.FALSE.equals(root.opt("status")))throw new IOException("query error");
        JSONArray scheduled=root.optJSONArray("kbList"),pending=root.optJSONArray("sjkList");
        if(scheduled==null&&pending==null)throw new IOException("invalid response");
        boolean complete=scheduled!=null&&
                (pending!=null||!root.has("sjkList")||root.isNull("sjkList"));
        boolean hasRows=(scheduled!=null&&scheduled.length()>0)||(pending!=null&&pending.length()>0);
        JSONObject meta=root.optJSONObject("xsxx");
        boolean termEvidence=false;
        if(meta!=null){
            timetableKeys(meta);
            // A positive term mismatch still fails. A missing xsxx object or
            // missing display label is not a reason to reject valid course
            // rows from an explicitly term-scoped official request.
            termEvidence=timetableTerm(meta,requested)&&!first(meta,"xnmc","xnmmc","xnm").isEmpty();
        }
        // An empty response has no course rows to corroborate it; retain
        // prior cache instead of treating an unlabelled empty result as full.
        if(!hasRows&&!termEvidence)complete=false;
        // Any explicit pagination or larger total takes precedence over
        // optional-list compatibility. Never call a truncated page complete.
        for(String k:List.of("totalPage","totalPages"))
            if(root.has(k)&&!root.isNull(k)&&integer(value(root,k))>1)complete=false;
        if(root.has("currentPage")&&!root.isNull("currentPage")&&integer(value(root,"currentPage"))!=1)
            throw new IOException("wrong page");
        int rowCount=(scheduled==null?0:scheduled.length())+(pending==null?0:pending.length());
        for(String k:List.of("totalCount","totalResult"))
            if(root.has(k)&&!root.isNull(k)&&integer(value(root,k))>rowCount)complete=false;
        JSONArray normalized=new JSONArray();String firstProblem=null;
        for(int list=0;list<2;list++){
            JSONArray values=list==0?scheduled:pending;if(values==null)continue;
            if(values.length()>PAGE||normalized.length()+values.length()>PAGE)throw new IOException("multiple pages");
            for(int i=0;i<values.length();i++){
                JSONObject v=values.optJSONObject(i);if(v==null){normalized.put(new JSONObject());if(firstProblem==null)firstProblem="row_shape";continue;}
                try{
                    timetableKeys(v);
                    if(!timetableTerm(v,requested))throw new IOException("unknown term");
                    JSONObject row=new JSONObject().put("kcmc",need(v,"kcmc")).put("kch",value(v,"kch"))
                            .put("kch_id",value(v,"kch_id")).put("jxb_id",value(v,"jxb_id")).put("xf",v.opt("xf"));
                    boolean emptyFields=list==0&&blankTimetableField(v,"xqj")&&blankTimetableField(v,"jcs")&&blankTimetableField(v,"zcd");
                    if(list==1)row.put("sksj",JSONObject.NULL).put("jxdd",JSONObject.NULL);
                    else if(!v.optString("sksj").isBlank()&&(!v.has("xqj")||!v.has("jcs")||!v.has("zcd"))){
                        row.put("sksj",timetableField(v,"sksj",true)).put("jxdd",first(v,"cdmc","jxdd"));
                    }else if(emptyFields){
                        // Explicit text still names real meetings. Validate using the same
                        // grammar as the other route before interpreting an empty pair.
                        String text=timetableField(v,"sksj",false);
                        if(text.isEmpty()&&(!blankTimetableField(v,"cdmc")||!blankTimetableField(v,"jxdd")))
                            throw new IOException("unrecognized timetable");
                        row.put("sksj",text).put("jxdd",first(v,"cdmc","jxdd"));
                    }else{
                        String day=need(v,"xqj"),section=notation(need(v,"jcs")).replaceAll("\\s*([-—~至])\\s*","$1")
                                .replaceFirst("^第([0-9]{1,2}(?:[-—~至][0-9]{1,2})?)节$","$1");
                        String week=weeks(need(v,"zcd")),room=first(v,"cdmc","jxdd");
                        if(!day.matches("[1-7]")||!section.matches("[0-9]{1,2}(?:[-—~至][0-9]{1,2})?"))throw new IOException("unknown timetable slot");
                        row.put("sksj","周"+"一二三四五六日".charAt(Integer.parseInt(day)-1)+"第"+section+"节{"+week+"}").put("jxdd",room);
                    }
                    normalized.put(row);
                }catch(IOException invalid){
                    if("wrong timetable semester".equals(invalid.getMessage()))throw invalid;
                    normalized.put(new JSONObject());if(firstProblem==null)firstProblem=failureCode(invalid);
                }
            }
        }
        JSONObject response=new JSONObject().put("items",normalized);
        if(complete)response.put("totalResult",normalized.length());
        try{return parseSchedule(requested,response.toString());}catch(IOException failure){if(firstProblem!=null&&"row_shape".equals(failureCode(failure)))throw new IOException(firstProblem);throw failure;}
    }
    static Ranking parseRank(String raw)throws Exception{
        JSONArray rows=all(raw,100);Ranking best=null;LocalDateTime latest=null;
        for(int i=0;i<rows.length();i++){
            JSONObject v=rows.optJSONObject(i);if(v==null||!"1".equals(value(v,"TJLX")))throw new IOException("not official ranking result");
            int score=integer(need(v,"PM")),total=integer(need(v,"NJZYRS"));if(score<=0||total<score||total>100000)throw new IOException("invalid major rank");
            if(thirdTermCode(v))throw new IOException("unknown term");
            String t=term(v,"XNMC","XQMC"),stamp=need(v,"CZSJ");LocalDateTime st=LocalDateTime.parse(stamp,DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss",Locale.ROOT).withResolverStyle(java.time.format.ResolverStyle.STRICT));
            Ranking candidate=new Ranking(score,total,t,stamp);if(latest==null||st.isAfter(latest)){best=candidate;latest=st;}
            else if(st.equals(latest)&&!candidate.equals(best))throw new IOException("ambiguous latest ranking");
        }
        if(best==null)throw new IOException("no official rank");return best;
    }
}