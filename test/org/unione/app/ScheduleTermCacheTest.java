package org.unione.app;

import org.json.JSONArray;
import org.json.JSONObject;

public final class ScheduleTermCacheTest {
    static int checks;
    static void ok(boolean b){if(!b)throw new AssertionError("case "+checks);checks++;}
    static JSONObject row(AcademicTerm t,String name,String meeting)throws Exception{
        return new JSONObject().put("term",t.key()).put("name",name).put("code",name).put("meeting",meeting).put("room","");
    }
    static JSONObject capture(AcademicTerm term,boolean complete,JSONObject... rows)throws Exception{
        return new JSONObject().put("kind","schedule").put("term",term.key()).put("complete",complete)
            .put("empty",rows.length==0).put("rows",new JSONArray(java.util.List.of(rows)));
    }
    static int termCount(JSONObject cache,AcademicTerm term)throws Exception{
        int count=0;JSONArray rows=cache.getJSONArray("schedule");for(int i=0;i<rows.length();i++)if(term.key().equals(rows.getJSONObject(i).optString("term")))count++;return count;
    }
    public static void main(String[] args)throws Exception{
        AcademicTerm fall=new AcademicTerm(2026,1),spring=new AcademicTerm(2026,2),old=new AcademicTerm(2025,2);
        JSONObject cache=new JSONObject().put("verifiedOwner","owner-fixture");
        var available=ScheduleTermCache.availableTerms(fall,cache);
        ok(available.equals(java.util.List.of(fall,spring,old,new AcademicTerm(2025,1))));
        ok(available.size()==new java.util.HashSet<>(available).size());
        JSONObject historical=new JSONObject().put("schedule",new JSONArray().put(row(new AcademicTerm(2024,2),"Historical","周一 第1节 3-18周")))
                .put("schedule-states",new JSONObject().put("2024-2025-1",new JSONObject()).put("invalid",new JSONObject()));
        var known=ScheduleTermCache.availableTerms(fall,historical);
        ok(known.size()==6&&known.contains(new AcademicTerm(2024,1))&&known.contains(new AcademicTerm(2024,2)));
        ok(ScheduleTermCache.availableTerms(fall,null).equals(available));
        var targets=ScheduleTermCache.syncTargets(fall,null,false,historical);
        ok(targets.size()==known.size()&&new java.util.ArrayList<>(targets.values()).equals(known));
        ok(targets.get("schedule").equals(fall)&&targets.get("schedule@"+spring.key()).equals(spring));
        ok(ScheduleTermCache.syncTargets(fall,spring,false,historical).equals(java.util.Map.of("schedule",spring)));
        ok(ScheduleTermCache.syncTargets(fall,null,true,historical).isEmpty());
        ok(ScheduleTermCache.apply(cache,capture(fall,true,row(fall,"Fall course","周一 第1节 3-18周")),fall,fall,100));
        ok(ScheduleTermCache.apply(cache,capture(old,true,row(old,"Old course","周二 第3节 1-16周")),old,fall,101));
        ok(ScheduleTermCache.apply(cache,capture(spring,true,row(spring,"Enrolled course","待排课")),spring,fall,102));
        ok(termCount(cache,fall)==1&&termCount(cache,spring)==1&&termCount(cache,old)==1);
        ok(cache.getString("verifiedOwner").equals("owner-fixture"));
        ok(ScheduleTermCache.apply(cache,capture(spring,true),spring,fall,103));
        ok(termCount(cache,spring)==1&&termCount(cache,fall)==1&&termCount(cache,old)==1);
        ok(cache.getJSONObject("schedule-states").getJSONObject(spring.key()).getString("state").equals("future-empty"));
        ok(cache.getJSONObject("schedule-states").getJSONObject(fall.key()).getLong("updated")==100);
        String before=cache.toString();
        ok(!ScheduleTermCache.apply(cache,capture(spring,true,row(fall,"Wrong term","待排课")),spring,fall,104));
        ok(!ScheduleTermCache.apply(cache,capture(fall,true),spring,fall,105));
        ok(!ScheduleTermCache.apply(cache,capture(spring,false),spring,fall,106));
        ok(cache.toString().equals(before));
        ok(ScheduleTermCache.apply(cache,capture(spring,true,row(spring,"Enrolled course","周三 第3-4节 1-16周")),spring,fall,107));
        ok(termCount(cache,spring)==1&&termCount(cache,fall)==1&&termCount(cache,old)==1);
        ok(cache.getJSONObject("schedule-states").getJSONObject(spring.key()).getString("state").equals("complete"));
        ok(ScheduleTermCache.apply(cache,capture(spring,false,row(spring,"New course","待排课")),spring,fall,108));
        ok(termCount(cache,spring)==2);
        ok(ScheduleTermCache.apply(cache,capture(spring,true),spring,spring,109));
        ok(termCount(cache,spring)==0&&termCount(cache,fall)==1&&termCount(cache,old)==1);
        ok(cache.getJSONObject("schedule-states").getJSONObject(spring.key()).getString("state").equals("empty"));
        ok(RegistrarDirect.scheduleFields(fall).get("xnm").equals("2026")&&RegistrarDirect.scheduleFields(fall).get("xqm").equals("3"));
        ok(RegistrarDirect.scheduleFields(spring).get("xnm").equals("2026")&&RegistrarDirect.scheduleFields(spring).get("xqm").equals("12"));
        JSONObject official=new JSONObject().put("kcmc","Fixture selected").put("kch","M1").put("xf","2").put("sksj",JSONObject.NULL).put("jxdd",JSONObject.NULL);
        JSONObject parsed=RegistrarDirect.parse("schedule",spring,new JSONObject().put("totalResult",1).put("items",new JSONArray().put(official)).toString());
        ok(parsed.getJSONArray("rows").getJSONObject(0).getString("meeting").equals("待排课"));
        ok(parsed.getJSONArray("rows").getJSONObject(0).getString("term").equals(spring.key()));
        // A partly read, now-scheduled class must not leave a false pending label.
        ok(ScheduleTermCache.apply(cache,capture(spring,true,row(spring,"Same course","待排课")),spring,fall,110));
        ok(ScheduleTermCache.apply(cache,capture(spring,false,row(spring,"Same course","周三 第3-4节 1-16周")),spring,fall,111));
        ok(termCount(cache,spring)==1);
        ok(ScheduleTermCache.apply(cache,capture(spring,false,row(spring,"Same course","待排课")),spring,fall,112));
        ok(termCount(cache,spring)==1);
        ok(cache.getJSONObject("schedule-states").getJSONObject(spring.key()).getString("state").equals("partial"));
        ok(termCount(cache,fall)==1&&termCount(cache,old)==1);
        JSONObject moved=new JSONObject();
        JSONObject oldRoom=row(fall,"Same course","周一 第1-2节 3-18周").put("room","T101");
        JSONObject newRoom=new JSONObject(oldRoom.toString()).put("room","T202");
        ok(ScheduleTermCache.apply(moved,capture(fall,true,oldRoom),fall,fall,200));
        ok(ScheduleTermCache.apply(moved,capture(fall,false,newRoom),fall,fall,201));
        ok(moved.getJSONArray("schedule").length()==1&&moved.getJSONArray("schedule").getJSONObject(0).getString("room").equals("T202"));
        JSONObject oneWeek=new JSONObject(oldRoom.toString()).put("meeting","周一 第1-2节 6周").put("room","T202");
        ok(ScheduleTermCache.apply(moved,capture(fall,true,oldRoom),fall,fall,202));
        ok(ScheduleTermCache.apply(moved,capture(fall,false,oneWeek),fall,fall,203));
        int weekSix=0,otherWeeks=0;
        for(int i=0;i<moved.getJSONArray("schedule").length();i++){
            JSONObject item=moved.getJSONArray("schedule").getJSONObject(i);
            if(Agenda.occurs(item.optString("meeting"),6)){weekSix++;ok(item.getString("room").equals("T202"));}
            if(Agenda.occurs(item.optString("meeting"),7)){otherWeeks++;ok(item.getString("room").equals("T101"));}
        }
        ok(weekSix==1&&otherWeeks==1);
        ok(ScheduleTermCache.apply(moved,capture(fall,false,new JSONObject(oneWeek.toString()).put("room","")),fall,fall,204));
        ok(moved.getJSONArray("schedule").length()==2);
        System.out.println("ScheduleTermCacheTest: "+checks+" checks passed");
    }
}
