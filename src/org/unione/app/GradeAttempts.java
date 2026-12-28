package org.unione.app;

import org.json.JSONObject;
import org.json.JSONArray;
import org.json.JSONException;
import java.math.BigDecimal;
import java.util.*;

/** Only confirmed, unambiguous makeup passes replace the original failure in GPA.
 * Never infer equivalence from a course title alone or from estimated grades.
 */
final class GradeAttempts {
    private GradeAttempts() {}
    private static String cacheIdentity(JSONObject row){
        AcademicTerm parsed=term(row);String code=row.optString("code");
        return (code.isBlank()?row.optString("name"):code)+"/"+(parsed==null?row.optString("term"):parsed.key());
    }
    /** The official grades query is unfiltered by year and semester. Only a
     * complete response can replace its prior full snapshot; partial results
     * preserve previous records, including confirmed makeup evidence. */
    static JSONArray mergeOfficial(JSONArray previous,JSONArray incoming,boolean complete)throws JSONException{
        if(complete)return new JSONArray(incoming.toString());
        LinkedHashMap<String,JSONObject> result=new LinkedHashMap<>();
        if(previous!=null)for(int i=0;i<previous.length();i++){
            JSONObject row=previous.getJSONObject(i);result.put(cacheIdentity(row),row);
        }
        for(int i=0;i<incoming.length();i++){
            JSONObject row=incoming.getJSONObject(i);String key=cacheIdentity(row);
            result.put(key,newerObservation(result.get(key),row));
        }
        return new JSONArray(result.values());
    }
    static boolean mergeWatchObservation(boolean haveCompleteSnapshot,long foregroundAt,long observedAt,boolean hasCourse){
        return observedAt>foregroundAt||!haveCompleteSnapshot&&!hasCourse;
    }

    private static String nature(String s) {
        return switch(s.trim()){
            case "正常考试","正常","正考" -> "正常考试";
            case "重修考试","重修" -> "重修";
            case "补考考试","补考" -> "补考";
            case "缓考" -> "缓考";
            default -> "";
        };
    }
    static String examNature(String first,String second) {
        String a=nature(first),b=nature(second);
        if(!a.isEmpty()&&!b.isEmpty()&&!a.equals(b))return "";
        return a.isEmpty()?b:a;
    }
    static boolean isMakeup(JSONObject r) {
        String s=r.optString("examNature").trim();
        return !r.optBoolean("natureConflict")&&nature(s).equals("补考");
    }
    private static String canonical(String text) {
        String s=text.trim();
        if(s.length()<=64&&s.matches("(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)"))
            return new BigDecimal(s).stripTrailingZeros().toPlainString();
        return s;
    }
    private static boolean sameIdentity(JSONObject a,JSONObject b) {
        String code=a.optString("code").trim(),name=a.optString("name").trim();
        String id=a.optString("courseId"),other=b.optString("courseId");
        return !code.isBlank()&&!name.isBlank()&&code.equals(b.optString("code").trim())&&
                name.equals(b.optString("name").trim())&&(id.isBlank()||other.isBlank()||id.equals(other))&&
                a.optBoolean("codeIsId")==b.optBoolean("codeIsId");
    }
    static boolean sameCourse(JSONObject a,JSONObject b) {
        double credit=a.optDouble("credit",-1);
        return sameIdentity(a,b)&&Double.isFinite(credit)&&credit>0&&
                canonical(a.optString("credit")).equals(canonical(b.optString("credit")));
    }
    private static AcademicTerm term(JSONObject row) {
        String raw=row.optString("term").replace(" ","").replace('–','-').replace('—','-');
        return AcademicTerm.identify(raw.replaceFirst("^([0-9]{4}-[0-9]{4})([12])$","$1-$2"));
    }
    private static String grade(JSONObject r) {return r.optString("grade").trim();}
    private static boolean numeric(String g,boolean pass) {
        if(!g.matches("[0-9]{1,3}(?:\\.[0-9]+)?"))return false;
        double score=Double.parseDouble(g);
        return score>=0&&score<=100&&(pass?score>=60:score<60);
    }
    private static boolean failed(JSONObject r) {
        String g=grade(r);
        return r.optDouble("gpa",-1)==0&&(numeric(g,false)||Set.of("不及格","不合格","不通过","缺考","F","NP").contains(g));
    }
    private static boolean passedMakeup(JSONObject r) {
        String g=grade(r);double p=r.optDouble("gpa",-1);
        return isMakeup(r)&&Double.isFinite(p)&&p>0&&p<=5&&
                (numeric(g,true)||Set.of("及格","合格","通过","优秀","良好","中等","P").contains(g));
    }
    /** Returns the passing row only when a pair is a confirmed replacement. */
    static JSONObject sameTermReplacement(JSONObject a,JSONObject b) {
        if(!sameCourse(a,b))return null;
        AcademicTerm t=term(a);
        if(t==null||!t.equals(term(b)))return null;
        if(passedMakeup(a)&&failed(b))return a;
        if(passedMakeup(b)&&failed(a))return b;
        return null;
    }
    /** Equivalent grade rows must not conflict merely because one source omits the label. */
    static JSONObject sameResultWithMakeup(JSONObject a,JSONObject b) {
        if(a.optBoolean("natureConflict")||b.optBoolean("natureConflict")||
                !sameCourse(a,b)||!canonical(grade(a)).equals(canonical(grade(b)))||
                a.optDouble("gpa",-1)!=b.optDouble("gpa",-1))return null;
        AcademicTerm t=term(a);
        if(t==null||!t.equals(term(b)))return null;
        if(passedMakeup(a)&&b.optString("examNature").isBlank())return a;
        if(passedMakeup(b)&&a.optString("examNature").isBlank())return b;
        return null;
    }
    private static void mergeNature(JSONObject result,JSONObject other)throws JSONException {
        String a=nature(result.optString("examNature")),b=nature(other.optString("examNature"));
        if(result.optBoolean("natureConflict")||other.optBoolean("natureConflict")||
                !a.isEmpty()&&!b.isEmpty()&&!a.equals(b)){
            result.remove("examNature");
            result.put("natureConflict",true);
        }else if(!b.isEmpty())result.put("examNature",b);
    }
    private record Result(String grade,String gpa){}
    /** Resolve one course and term only after all pages have been collected.
     * Equal failed scores have one weight. Conflicting labels never prove a pass. */
    static JSONObject resolve(List<JSONObject> attempts)throws JSONException {
        if(attempts.isEmpty())return null;
        if(attempts.size()==1)return attempts.get(0);
        JSONObject first=attempts.get(0);
        String credit=canonical(first.optString("credit")),id="";
        Map<Result,JSONObject> results=new LinkedHashMap<>();
        for(JSONObject row:attempts){
            if(!sameIdentity(first,row)||!first.optString("term").equals(row.optString("term"))||
                    !credit.equals(canonical(row.optString("credit"))))return null;
            String candidate=row.optString("courseId");
            if(!candidate.isBlank()){
                if(!id.isBlank()&&!id.equals(candidate))return null;
                id=candidate;
            }
            Result key=new Result(canonical(grade(row)),canonical(row.optString("gpa")));
            JSONObject prior=results.get(key);
            if(prior==null){
                if(results.size()==2)return null;
                results.put(key,new JSONObject(row.toString()));
                continue;
            }
            mergeNature(prior,row);
        }
        Iterator<JSONObject> it=results.values().iterator();
        JSONObject result=it.next();
        if(it.hasNext())result=sameTermReplacement(result,it.next());
        if(result!=null&&!id.isBlank())result.put("courseId",id);
        return result;
    }

    // A newer rendering of the same result may omit columns. Preserve evidence
    // only for the same verified course, term and grade, never on a changed mark.
    static JSONObject newerObservation(JSONObject prior,JSONObject fresh)throws JSONException {
        if(prior==null)return fresh;
        AcademicTerm previousTerm=term(prior);
        if(previousTerm==null||!previousTerm.equals(term(fresh))||!sameIdentity(prior,fresh))return prior;
        JSONObject replacement=sameTermReplacement(prior,fresh);
        if(replacement!=null)return replacement;
        if(!canonical(grade(prior)).equals(canonical(grade(fresh))))return fresh;
        JSONObject merged=new JSONObject(fresh.toString());
        for(String field:List.of("courseId","credit","gpa")){
            String before=prior.optString(field).trim(),now=fresh.optString(field).trim();
            if(before.isEmpty())continue;
            if(now.isEmpty())merged.put(field,before);
            else if(!canonical(before).equals(canonical(now)))return fresh;
        }
        mergeNature(merged,prior);
        return merged;
    }
    /** Keep original grade records intact; select the actual official rows to count.
     * Cross-term replacement requires precisely one failed and one confirmed passing
     * attempt for the same course, with consistent names/credits and chronological terms.
     */
    static List<JSONObject> effective(List<JSONObject> rows) {
        Map<String,List<JSONObject>> groups=new LinkedHashMap<>();
        for(JSONObject row:rows){
            String code=row.optString("code").trim();
            if(!code.isBlank())groups.computeIfAbsent(code,k->new ArrayList<>()).add(row);
        }
        Set<JSONObject> excluded=Collections.newSetFromMap(new IdentityHashMap<>());
        for(List<JSONObject> group:groups.values()){
            if(group.size()!=2)continue;
            JSONObject a=group.get(0),b=group.get(1);
            if(!sameCourse(a,b))continue;
            JSONObject pass=passedMakeup(a)&&failed(b)?a:passedMakeup(b)&&failed(a)?b:null;
            if(pass==null)continue;
            JSONObject fail=pass==a?b:a;
            AcademicTerm p=term(pass),f=term(fail);
            if(p!=null&&f!=null&&(p.year()>f.year()||p.year()==f.year()&&p.semester()>=f.semester()))excluded.add(fail);
        }
        List<JSONObject> result=new ArrayList<>();
        for(JSONObject row:rows)if(!excluded.contains(row))result.add(row);
        return result;
    }
}
