package org.unione.app;
import org.json.JSONObject;
import java.lang.reflect.Method;
public final class GradeWatchCompatibilityTest {
    public static void main(String[] args)throws Exception{
        Method clean=GradeWatchJob.class.getDeclaredMethod("clean",JSONObject.class,AcademicTerm.class);
        clean.setAccessible(true);
        AcademicTerm term=new AcademicTerm(2025,1);
        JSONObject row=new JSONObject().put("code","M1").put("name","Test").put("term",term.key())
                .put("grade","60（补考）").put("credit",5).put("gpa",0);
        JSONObject result=(JSONObject)clean.invoke(null,row,term);
        if(result==null||GradeAttempts.effectivePoints(result)!=1||result.optDouble("gpa")!=0)
            throw new AssertionError("annotated makeup and raw points");
        row.put("grade","75").put("effectiveGpa",2.5);
        result=(JSONObject)clean.invoke(null,row,term);
        if(result==null||GradeAttempts.effectivePoints(result)!=2.5)throw new AssertionError("converted points preserved");
        System.out.println("GradeWatchCompatibility: 2 checks passed");
    }
}
