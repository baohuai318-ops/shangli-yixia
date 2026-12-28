package org.unione.app;

import org.json.JSONObject;
import java.util.*;

/** Only confirmed, unambiguous makeup passes replace the original failure in GPA.
 * Never infer equivalence from a course title alone or from estimated grades.
 */
final class GradeAttempts {
    private GradeAttempts() {}

    static String examNature(String first, String second) {
        first=first.trim();second=second.trim();
        boolean a=knownNature(first),b=knownNature(second);
        if(a&&b&&!first.equals(second))return "";
        return a?first:b?second:"";
    }
    private static boolean knownNature(String s) {
        return Set.of("正常考试","正常","正考","补考","补考考试","缓考","重修","重修考试").contains(s);
    }
    static boolean isMakeup(JSONObject r) {
        String s=r.optString("examNature").trim();
        return s.equals("补考")||s.equals("补考考试");
    }
    static boolean sameCourse(JSONObject a,JSONObject b) {
        String code=a.optString("code").trim(),name=a.optString("name").trim();
        double ac=a.optDouble("credit", -1),bc=b.optDouble("credit", -1);
        return !code.isEmpty()&&!name.isEmpty()&&code.equals(b.optString("code").trim())&&
                name.equals(b.optString("name").trim())&&Double.isFinite(ac)&&ac>0&&ac==bc;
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
        if(!sameCourse(a,b)||!grade(a).equals(grade(b))||
                a.optDouble("gpa",-1)!=b.optDouble("gpa",-1))return null;
        AcademicTerm t=term(a);
        if(t==null||!t.equals(term(b)))return null;
        if(passedMakeup(a)&&b.optString("examNature").isBlank())return a;
        if(passedMakeup(b)&&a.optString("examNature").isBlank())return b;
        return null;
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
