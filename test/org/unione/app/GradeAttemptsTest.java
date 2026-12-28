package org.unione.app;

import org.json.JSONObject;
import java.util.*;

public final class GradeAttemptsTest {
    static int count;
    static void check(boolean ok){count++;if(!ok)throw new AssertionError("case "+count);}
    static JSONObject row(String code,String term,String grade,String gpa,String nature,double credit)throws Exception{
        return new JSONObject().put("name","高等数学").put("code",code).put("term",term)
                .put("grade",grade).put("gpa",gpa).put("credit",credit).put("examNature",nature);
    }
    static GradeMath math(List<JSONObject> rows){
        GradeMath total=new GradeMath();for(JSONObject r:GradeAttempts.effective(rows))total.add(r.optDouble("credit"),GradeAttempts.effectivePoints(r));return total;
    }
    public static void main(String[] args)throws Exception {
        String autumn="2025-2026-1",spring="2025-2026-2";
        JSONObject fail=row("M1",autumn,"45","0","正常考试",5);
        JSONObject makeup=row("M1",autumn,"60","1","补考",5);
        JSONObject other=row("M2",autumn,"85","3.5","正常考试",3);
        check(GradeAttempts.sameTermReplacement(fail,makeup)==makeup);
        check(GradeAttempts.sameTermReplacement(makeup,fail)==makeup);
        check(GradeAttempts.effective(List.of(fail,makeup)).equals(List.of(makeup)));
        JSONObject unlabeled=row("M1",autumn,"60","1","",5);
        check(GradeAttempts.sameResultWithMakeup(makeup,unlabeled)==makeup);
        check(GradeAttempts.sameResultWithMakeup(unlabeled,makeup)==makeup);
        check(GradeAttempts.sameResultWithMakeup(fail,makeup)==null);
        check(GradeAttempts.effective(List.of(makeup,fail)).equals(List.of(makeup)));
        GradeMath result=math(List.of(fail,makeup,other));check(result.weight==8&&result.sum==15.5&&result.mean().equals("1.94"));
        check(fail.optString("grade").equals("45")&&fail.optDouble("gpa")==0);
        check(math(List.of(fail,other)).mean().equals("1.31"));
        JSONObject next=row("M1",spring,"60","1","补考",5);
        check(GradeAttempts.effective(List.of(fail,next,other)).equals(List.of(next,other)));
        check(GradeAttempts.sameTermReplacement(fail,next)==null);
        check(GradeAttempts.effective(List.of(row("M1",spring,"45","0","正常考试",5),makeup)).size()==1);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"52","0","补考",5))).size()==2);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"待公布","0","补考",5))).size()==2);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"60","0","补考",5))).size()==1);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"60","","补考",5))).size()==1);
        check(GradeAttempts.effective(List.of(fail,row("M2",autumn,"60","1","补考",5))).size()==2);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"60","1","补考",4))).size()==1);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"60","1","正常考试",5))).size()==1);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"60","1","",5))).size()==1);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"60","1","重修",5))).size()==1);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"60","1","补考",5).put("name","不同课程"))).size()==1);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"60","1","补考",5).put("code",""))).size()==2);
        check(GradeAttempts.effective(List.of(fail,row("M1","未知","60","1","补考",5))).size()==1);
        check(GradeAttempts.effective(List.of(fail,makeup,next)).size()==1);
        check(GradeAttempts.effective(List.of(fail,other)).equals(List.of(fail,other)));
        check(GradeAttempts.effective(List.of()).isEmpty());
        check(GradeAttempts.examNature("2","补考").equals("补考"));
        check(GradeAttempts.examNature("补考","2").equals("补考"));
        check(GradeAttempts.examNature("正常考试","补考").isEmpty());
        check(GradeAttempts.examNature("2","").isEmpty());
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"及格","1","补考考试",5))).size()==1);
        check(GradeAttempts.effective(List.of(fail,row("M1",autumn,"45","1","补考",5))).size()==2);
        JSONObject noColumns=row("M1",spring,"60.0","","",5);
        noColumns.remove("credit");
        JSONObject preserved=GradeAttempts.newerObservation(next,noColumns);
        check(preserved.getDouble("credit")==5&&preserved.getDouble("gpa")==1&&GradeAttempts.isMakeup(preserved));
        check(!noColumns.has("credit")&&noColumns.optString("gpa").isEmpty());
        check(math(List.of(fail,preserved)).mean().equals("1.00")&&math(List.of(fail,preserved)).weight==5);
        check(GradeAttempts.newerObservation(fail,makeup)==makeup);
        check(GradeAttempts.newerObservation(makeup,fail)==makeup);
        JSONObject correction=GradeAttempts.newerObservation(next,row("M1",spring,"63","","",5));
        check(correction.optString("gpa").isEmpty()&&!GradeAttempts.isMakeup(correction));
        JSONObject normal=row("M1",spring,"60","1","重修",5);
        JSONObject conflict=GradeAttempts.resolve(List.of(normal,next));
        check(conflict.optBoolean("natureConflict")&&!GradeAttempts.isMakeup(conflict));
        check(math(List.of(fail,conflict)).weight==5);
        check(!GradeAttempts.isMakeup(GradeAttempts.newerObservation(next,conflict)));
        check(!GradeAttempts.isMakeup(GradeAttempts.newerObservation(next,normal)));
        check(!GradeAttempts.isMakeup(GradeAttempts.newerObservation(normal,next)));
        check(!GradeAttempts.isMakeup(GradeAttempts.newerObservation(conflict,next)));
        JSONObject idA=new JSONObject(fail.toString()).put("courseId","A"),idB=new JSONObject(next.toString()).put("courseId","B");
        check(GradeAttempts.effective(List.of(idA,idB)).size()==1);
        check(GradeAttempts.newerObservation(idA,new JSONObject(makeup.toString()).put("courseId","B")).optString("grade").equals("60"));
        JSONObject sameId=new JSONObject(next.toString()).put("courseId","A");
        check(GradeAttempts.effective(List.of(idA,sameId)).equals(List.of(sameId)));
        check(GradeAttempts.examNature("补考","补考考试").equals("补考"));
        org.json.JSONArray snapshot=new org.json.JSONArray(List.of(fail,other)),updatedSnapshot=new org.json.JSONArray(List.of(makeup));
        check(GradeAttempts.mergeOfficial(snapshot,updatedSnapshot,true).length()==1);
        check(GradeAttempts.mergeOfficial(snapshot,new org.json.JSONArray(),true).length()==0);
        check(GradeAttempts.mergeOfficial(snapshot,updatedSnapshot,false).length()==2);
        check(GradeAttempts.isMakeup(GradeAttempts.mergeOfficial(updatedSnapshot,new org.json.JSONArray(List.of(fail)),false).getJSONObject(0)));
        check(!GradeAttempts.mergeWatchObservation(true,100,99,false));
        check(!GradeAttempts.mergeWatchObservation(true,100,100,false));
        check(GradeAttempts.mergeWatchObservation(true,100,101,false));
        check(GradeAttempts.mergeWatchObservation(false,100,99,false));
        // Official course code and real result, irrespective of missing or differing nature/ID labels.
        check(math(List.of(fail,unlabeled)).mean().equals("1.00"));
        check(math(List.of(fail,row("M1",spring,"60.0","0","",5))).mean().equals("1.00"));
        check(math(List.of(fail,row("M1",spring,"60（补考）","","",5))).mean().equals("1.00"));
        check(GradeAttempts.effective(List.of(new JSONObject(idA.toString()).put("codeIsId",true),idB)).size()==2);
        var missing75=row("M1",spring,"75","","",5);
        check(math(List.of(fail,missing75)).mean().equals("2.50")&&GradeAttempts.effective(List.of(fail,missing75)).size()==1);
        var annotated=row("M1",autumn,"60（补考）","1","",5);
        check(GradeAttempts.resolve(List.of(fail,makeup,annotated))!=null&&GradeAttempts.effectivePoints(GradeAttempts.resolve(List.of(fail,makeup,annotated)))==1);
        var onlyMakeup=row("M1",autumn,"60","0","补考",5);
        check(GradeAttempts.effectivePoints(GradeAttempts.resolve(List.of(onlyMakeup)))==1);
        var equivalent=GradeAttempts.resolve(List.of(makeup,onlyMakeup));
        check(equivalent!=null&&equivalent.optDouble("gpa")==1);
        var loneZero=row("M1",autumn,"60","0","",5);
        var earlier=GradeAttempts.resolve(List.of(fail,loneZero));
        check(GradeAttempts.effectivePoints(GradeAttempts.newerObservation(earlier,loneZero))==1);
        System.out.println("GradeAttempts: "+count+" checks passed");
    }
}
