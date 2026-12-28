package org.unione.app;
import org.json.*;
public final class RegistrarDirectTest {
    private static int count;
    static void check(boolean ok){count++;if(!ok)throw new AssertionError("case "+count);}
    interface Thrower{void run() throws Exception;}
    static void rejects(Thrower task)throws Exception{try{task.run();throw new AssertionError("accepted unverified row");}catch(Exception expected){count++;}}
    static JSONObject j(String x)throws Exception{return new JSONObject(x);}
    static String page(JSONObject... rows)throws Exception{return new JSONObject().put("totalResult",rows.length).put("items",new JSONArray(java.util.Arrays.asList(rows))).toString();}
    public static void main(String[] args)throws Exception{
        AcademicTerm t=new AcademicTerm(2026,1);
        JSONObject grade=j("{\"kcmc\":\"代数\",\"kch\":\"M1\",\"xf\":\"3.5\",\"bfzcj\":\"82\",\"jd\":\"3.0\",\"xnmmc\":\"2026-2027\",\"xqmmc\":\"1\"}");
        JSONObject out=RegistrarDirect.parse("grades",t,page(grade));JSONObject r=out.getJSONArray("rows").getJSONObject(0);check(out.getBoolean("complete"));check(r.getString("grade").equals("82"));check(r.getString("term").equals("2026-2027-1"));check(r.getString("credit").equals("3.5"));
        rejects(()->RegistrarDirect.parse("grades",t,page(j(grade.toString()).put("jd","invalid"))));
        rejects(()->RegistrarDirect.parse("grades",t,page(grade,j(grade.toString()).put("bfzcj","70"))));
        rejects(()->RegistrarDirect.parse("grades",t,"{\"items\":[]}"));
        rejects(()->RegistrarDirect.parse("grades",t,new JSONObject(page(grade)).put("totalResult",2).toString()));
        // Real official grade-query field names: same-term original failure and explicit makeup pass.
        JSONObject failed=j(grade.toString()).put("bfzcj","45").put("jd","0").put("ksxz","正常考试");
        JSONObject makeup=j(grade.toString()).put("bfzcj","60").put("jd","1").put("ksxz","补考");
        JSONObject makeupAlt=j(makeup.toString()).put("ksxz","2").put("ksxzmc","补考");
        for(JSONObject pass:new JSONObject[]{makeup,makeupAlt}){
            for(String payload:new String[]{page(failed,pass),page(pass,failed)}){
                JSONObject captured=RegistrarDirect.parse("grades",t,payload);
                check(captured.getBoolean("complete")&&captured.getJSONArray("rows").length()==1);
                JSONObject effective=captured.getJSONArray("rows").getJSONObject(0);
                check(effective.getString("grade").equals("60")&&effective.getString("gpa").equals("1")&&effective.getString("examNature").equals("补考"));
            }
        }
        JSONObject sameResult=j(makeup.toString()).put("ksxz","");
        check(RegistrarDirect.parse("grades",t,page(sameResult,makeup)).getJSONArray("rows").getJSONObject(0).getString("examNature").equals("补考"));
        JSONObject repeatFail=j(failed.toString()).put("bfzcj","45.0").put("ksxz","补考").put("jd","0.00000");
        JSONObject secondFail=j(failed.toString()).put("bfzcj","55");
        for(String payload:new String[]{page(failed,repeatFail),page(repeatFail,failed)}){
            JSONObject retained=RegistrarDirect.parse("grades",t,payload);
            JSONObject zero=retained.getJSONArray("rows").getJSONObject(0);
            check(retained.getBoolean("complete")&&retained.getJSONArray("rows").length()==1);
            check(zero.getDouble("grade")==45&&zero.getDouble("gpa")==0&&!GradeAttempts.isMakeup(zero));
        }
        JSONObject longMark=j(makeup.toString()).put("ksxzmc","补考考试").put("xf","3.50000").put("jd","1.00000");
        for(String payload:new String[]{page(failed,sameResult,longMark),page(longMark,failed,sameResult),page(sameResult,longMark,failed)}){
            JSONObject resolved=RegistrarDirect.parse("grades",t,payload);
            check(resolved.getBoolean("complete")&&GradeAttempts.isMakeup(resolved.getJSONArray("rows").getJSONObject(0)));
        }
        check(RegistrarDirect.parse("grades",t,page(failed,makeup,secondFail)).getJSONArray("rows").getJSONObject(0).optString("grade").equals("60"));
        check(RegistrarDirect.parse("grades",t,page(secondFail,failed,makeup)).getJSONArray("rows").getJSONObject(0).optString("grade").equals("60"));
        check(RegistrarDirect.parse("grades",t,page(failed,makeup,j(makeup.toString()).put("ksxz","重修"))).getJSONArray("rows").getJSONObject(0).optString("grade").equals("60"));
        check(RegistrarDirect.parse("grades",t,page(failed,j(makeup.toString()).put("ksxzmc","重修"))).getJSONArray("rows").getJSONObject(0).optString("grade").equals("60"));
        check(RegistrarDirect.parse("grades",t,page(j(failed.toString()).put("kch_id","A"),j(makeup.toString()).put("kch_id","B"))).getJSONArray("rows").getJSONObject(0).optString("grade").equals("60"));
        rejects(()->RegistrarDirect.parse("grades",t,page(failed,j(makeup.toString()).put("kch",JSONObject.NULL).put("kch_id","M1"))));
        JSONObject missingTerm=j(grade.toString()).put("xqmmc",JSONObject.NULL).put("kch","U");
        JSONObject isolated=RegistrarDirect.parse("grades",t,page(missingTerm,grade));
        check(!isolated.getBoolean("complete")&&isolated.getJSONArray("rows").length()==1);
        check(RegistrarDirect.parse("grades",t,page(j(missingTerm.toString()).put("xqm","3"))).getBoolean("complete"));
        rejects(()->RegistrarDirect.parse("grades",t,page(j(grade.toString()).put("xqm","16").put("xqmmc","3"))));
        rejects(()->RegistrarDirect.parse("grades",t,page(j(grade.toString()).put("xqm","12"))));
        rejects(()->RegistrarDirect.parse("grades",t,page(j(grade.toString()).put("xf","100"))));
        rejects(()->RegistrarDirect.parse("grades",t,page(j(grade.toString()).put("jd","5.000000000000001"))));
        JSONObject crossTerm=j(makeup.toString()).put("xqmmc","2");
        check(RegistrarDirect.parse("grades",t,page(failed,crossTerm)).getJSONArray("rows").length()==2);
        check(RegistrarDirect.parse("grades",t,page(failed,j(makeup.toString()).put("ksxz","正常考试"))).getJSONArray("rows").getJSONObject(0).optString("grade").equals("60"));
        check(RegistrarDirect.parse("grades",t,page(failed,j(makeup.toString()).put("xf","4"))).getJSONArray("rows").getJSONObject(0).optString("grade").equals("60"));
        check(RegistrarDirect.parse("grades",t,page(failed,j(makeup.toString()).put("jd","0"))).getJSONArray("rows").getJSONObject(0).optString("grade").equals("60"));
        rejects(()->RegistrarDirect.parse("grades",t,page(failed,j(makeup.toString()).put("bfzcj","未公布"))));
        JSONObject invalid=j(grade.toString()).put("kch","OTHER").put("jd","invalid");
        JSONObject mixedGrades=RegistrarDirect.parse("grades",t,page(grade,invalid));
        check(!mixedGrades.getBoolean("complete")&&mixedGrades.getJSONArray("rows").length()==1);
        check(mixedGrades.getJSONArray("rows").getJSONObject(0).getString("code").equals("M1"));
        rejects(()->RegistrarDirect.parse("grades",t,page(grade,j(grade.toString()).put("jd","invalid"))));
        rejects(()->RegistrarDirect.parse("grades",t,new JSONObject(page(grade,invalid)).put("totalPage",2).toString()));
        rejects(()->RegistrarDirect.parse("grades",t,new JSONObject(page(grade)).put("currentPage",2).toString()));
        JSONObject exam=j("{\"kcmc\":\"代数\",\"kch\":\"M1\",\"kssj\":\"2027-01-15 09:00-11:00\",\"cdmc\":\"A201\",\"zwh\":\"12\",\"xnmmc\":\"2026-2027\",\"xqmmc\":\"1\"}");
        rejects(()->RegistrarDirect.parse("exams",t,page(j(exam.toString()).put("xqm","16").put("xqmmc","3"))));
        r=RegistrarDirect.parse("exams",t,page(exam)).getJSONArray("rows").getJSONObject(0);check(r.getString("room").equals("A201 · 座位 12"));check(r.getString("time").startsWith("2027-01-15"));
        check(RegistrarDirect.parse("exams",t,page(j(exam.toString()).put("kssj","待定"))).getJSONArray("rows").getJSONObject(0).getString("time").equals("待定"));
        JSONObject noTerm=j(exam.toString());noTerm.remove("xnmmc");noTerm.remove("xqmmc");check(RegistrarDirect.parse("exams",t,page(noTerm)).getJSONArray("rows").getJSONObject(0).getString("term").equals(t.key()));
        rejects(()->RegistrarDirect.parse("exams",t,page(j(noTerm.toString()).put("kssj","待定"))));
        rejects(()->RegistrarDirect.parse("exams",t,page(j(exam.toString()).put("kssj","something"))));
        JSONObject examPartial=RegistrarDirect.parse("exams",t,page(exam,j(exam.toString()).put("kssj","unrecognized")));check(!examPartial.optBoolean("complete")&&examPartial.getJSONArray("rows").length()==1);
        JSONObject schedule=j("{\"kcmc\":\"代数\",\"kch\":\"M1\",\"xf\":\"3.5\",\"jxbmc\":\"(2026-2027-1)-M1\",\"sksj\":\"星期一第1-2节{3-18周};星期三第4-5节{3-18周}\",\"jxdd\":\"A201;B103\"}");
        JSONObject pending=j("{\"kcmc\":\"实验\",\"kch\":\"M2\",\"xf\":\"1\",\"sksj\":null,\"jxdd\":null}");
        JSONArray q=RegistrarDirect.parse("schedule",t,page(schedule,pending)).getJSONArray("rows");check(q.length()==3);check(q.getJSONObject(0).getString("meeting").equals("周一 第1-2节 3-18周"));check(q.getJSONObject(1).getString("room").equals("B103"));check(q.getJSONObject(2).getString("meeting").equals("待排课"));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(schedule.toString()).put("jxdd","A201"))));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(schedule.toString()).put("jxbmc","(2026-2027-2)-M1"))));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(schedule.toString()).put("sksj","星期八第1节{3-18周}"))));
        // A single unexpected course does not discard other verified timetable rows.
        JSONObject mixed=RegistrarDirect.parse("schedule",t,page(schedule,j(pending.toString()).put("sksj","未识别的课表格式")));
        check(!mixed.getBoolean("complete")&&mixed.getJSONArray("rows").length()==2);
        check(RegistrarDirect.parse("schedule",t,page(j(schedule.toString()).put("sksj",schedule.getString("sksj")+"；").put("jxdd","A201;B103;"))).getBoolean("complete"));
        JSONObject missingRoom=RegistrarDirect.parse("schedule",t,page(j(schedule.toString()).put("jxdd","A201;")));
        check(missingRoom.getBoolean("complete")&&missingRoom.getJSONArray("rows").getJSONObject(1).getString("room").isEmpty());
        rejects(()->RegistrarDirect.parse("schedule",t,page(schedule,j(schedule.toString()).put("jxbmc","(2026-2027-2)-M1"))));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(pending.toString()).put("sksj","x".repeat(4097)))));
        JSONObject malformed=RegistrarDirect.parse("schedule",t,page(schedule,j(pending.toString()).put("sksj",new JSONArray())));
        check(!malformed.getBoolean("complete")&&malformed.getJSONArray("rows").length()==2);
        check(RegistrarDirect.parse("schedule",t,page(j(pending.toString()).put("sksj","待排课"))).getJSONArray("rows").getJSONObject(0).getString("meeting").equals("待排课"));
        int[] attempts={0};
        JSONObject retryResult=RegistrarDirect.retryRead(()->{if(++attempts[0]==1)throw new java.net.SocketTimeoutException();return new JSONObject().put("ok",true);});
        check(attempts[0]==2&&retryResult.getBoolean("ok"));
        attempts[0]=0;rejects(()->RegistrarDirect.retryRead(()->{attempts[0]++;throw new java.io.IOException("session");}));check(attempts[0]==1);
        attempts[0]=0;rejects(()->RegistrarDirect.retryRead(()->{attempts[0]++;throw new java.io.IOException("temporary_http");}));check(attempts[0]==2);
        check(RegistrarDirect.failureLabel(RegistrarDirect.failureCode(new java.io.IOException("tree_shape"))).equals("教务返回格式未兼容"));
        // Malformed weeks cannot crash the timetable renderer, or be marked as a valid course.
        JSONObject badWeek=j(pending.toString()).put("sksj","星期三第1-2节{999999999999999999999999周}");
        rejects(()->RegistrarDirect.parse("schedule",t,page(badWeek)));
        JSONObject safeWeek=RegistrarDirect.parse("schedule",t,page(schedule,badWeek));
        check(!safeWeek.getBoolean("complete")&&safeWeek.getJSONArray("rows").length()==2);
        check(RegistrarDirect.parse("schedule",t,page(j(schedule.toString()).put("sksj","星期一第1节{1-16周(单周)}").put("jxdd","A201"))).getBoolean("complete"));
        // The second, first-party timetable endpoint has a different structured schema.
        JSONObject standardClass=j("{\"kcmc\":\"测试课程\",\"kch\":\"Q1\",\"xf\":\"2.5\",\"xqj\":\"3\",\"jcs\":\"4-5\",\"zcd\":\"3-18周\",\"cdmc\":\"A201\",\"jxbmc\":\"(2026-2027-1)-Q1\"}");
        JSONObject standardPending=j("{\"kcmc\":\"测试待排课\",\"kch\":\"Q2\",\"xf\":\"1.0\"}");
        JSONObject standardRaw=new JSONObject().put("xsxx",new JSONObject().put("XNMC","2026-2027").put("XQMMC","1")).put("kbList",new JSONArray().put(standardClass)).put("sjkList",new JSONArray().put(standardPending));
        JSONObject standardCapture=RegistrarDirect.parseStandardSchedule(t,standardRaw.toString());
        check(standardCapture.getBoolean("complete")&&standardCapture.getJSONArray("rows").length()==2);
        check(standardCapture.getJSONArray("rows").getJSONObject(0).getString("meeting").equals("周三 第4-5节 3-18周"));
        check(standardCapture.getJSONArray("rows").getJSONObject(1).getString("meeting").equals("待排课"));
        JSONObject campusStandard=new JSONObject(standardRaw.toString());
        JSONObject campusClass=campusStandard.getJSONArray("kbList").getJSONObject(0);campusClass.remove("jxbmc");campusClass.put("xqmc","军工路校区");
        check(RegistrarDirect.parseStandardSchedule(t,campusStandard.toString()).getBoolean("complete"));
        JSONObject pendingInStandard=new JSONObject(standardRaw.toString());
        pendingInStandard.getJSONArray("kbList").put(j(standardPending.toString()).put("kch","Q3").put("xqj","").put("jcs",""));
        check(RegistrarDirect.parseStandardSchedule(t,pendingInStandard.toString()).getBoolean("complete"));
        JSONObject invalidPending=new JSONObject(pendingInStandard.toString());
        invalidPending.getJSONArray("kbList").getJSONObject(1).put("xqj",new JSONObject());
        check(!RegistrarDirect.parseStandardSchedule(t,invalidPending.toString()).getBoolean("complete"));
        JSONObject upperNull=j(standardPending.toString()).put("XQJ",JSONObject.NULL).put("JCS",JSONObject.NULL);
        JSONObject explicit=j(standardRaw.toString()).put("kbList",new JSONArray().put(upperNull)).put("sjkList",new JSONArray());
        check(RegistrarDirect.parseStandardSchedule(t,explicit.toString()).getJSONArray("rows").getJSONObject(0).getString("meeting").equals("待排课"));
        upperNull.put("sksj","星期一第1-2节{1-5；7-16周}");
        String actualSlot=RegistrarDirect.parseStandardSchedule(t,explicit.toString()).getJSONArray("rows").getJSONObject(0).getString("meeting");
        check(Agenda.occurs(actualSlot,5)&&!Agenda.occurs(actualSlot,6)&&Agenda.occurs(actualSlot,7));
        upperNull.put("sksj",new JSONObject());
        rejects(()->RegistrarDirect.parseStandardSchedule(t,explicit.toString()));
        JSONObject wrapped=j(standardRaw.toString());
        JSONObject labeled=wrapped.getJSONArray("kbList").getJSONObject(0).put("jcs","第4-5节");
        check(RegistrarDirect.parseStandardSchedule(t,wrapped.toString()).getJSONArray("rows").getJSONObject(0).getString("meeting").equals("周三 第4-5节 3-18周"));
        labeled.put("jcs","第4-15节");
        check(!RegistrarDirect.parseStandardSchedule(t,wrapped.toString()).getBoolean("complete"));
        JSONObject wrongMeta=new JSONObject(standardRaw.toString());wrongMeta.getJSONObject("xsxx").put("XQMMC","2");
        rejects(()->RegistrarDirect.parseStandardSchedule(t,wrongMeta.toString()));
        JSONObject missingPlan=new JSONObject(standardRaw.toString());missingPlan.remove("sjkList");
        check(RegistrarDirect.parseStandardSchedule(t,missingPlan.toString()).getBoolean("complete"));
        JSONObject missingArranged=j(standardRaw.toString()).put("sjkList",new JSONArray());missingArranged.remove("kbList");
        rejects(()->RegistrarDirect.parseStandardSchedule(t,missingArranged.toString()));
        JSONObject pagedStandard=j(standardRaw.toString()).put("totalPage",2);
        check(!RegistrarDirect.parseStandardSchedule(t,pagedStandard.toString()).getBoolean("complete"));
        JSONObject singlePage=new JSONObject().put("items",new JSONArray().put(schedule)).put("totalPage",1).put("currentPage",1);
        check(RegistrarDirect.parse("schedule",t,singlePage.toString()).getBoolean("complete"));
        JSONObject aliasFast=j(standardClass.toString()).put("kch_id","ID1").put("sksj","周三第4-5节{3-18周}").put("jxdd","A201");
        aliasFast.remove("kch");
        var aliasCapture=RegistrarDirect.parse("schedule",t,new JSONObject().put("items",new JSONArray().put(aliasFast)).toString());
        JSONObject aliasStandard=j(standardRaw.toString()).put("kbList",new JSONArray()).put("sjkList",new JSONArray().put(j(standardClass.toString()).put("kch_id","ID1")));
        var aliasMerged=RegistrarDirect.scheduleWithFallback(()->aliasCapture,()->RegistrarDirect.parseStandardSchedule(t,aliasStandard.toString()));
        check(aliasMerged.getJSONArray("rows").length()==1&&aliasMerged.getJSONArray("rows").getJSONObject(0).getString("code").equals("Q1")&&aliasMerged.getJSONArray("rows").getJSONObject(0).getString("meeting").startsWith("周三"));
        JSONObject missingMeta=new JSONObject(standardRaw.toString());missingMeta.remove("xsxx");
        check(RegistrarDirect.parseStandardSchedule(t,missingMeta.toString()).getBoolean("complete"));
        JSONObject wrongClass=new JSONObject(standardRaw.toString());wrongClass.getJSONArray("kbList").getJSONObject(0).put("jxbmc","(2026-2027-2)-Q1");
        rejects(()->RegistrarDirect.parseStandardSchedule(t,wrongClass.toString()));
        JSONObject malformedSlot=new JSONObject(standardRaw.toString());malformedSlot.getJSONArray("kbList").getJSONObject(0).put("xqj","9");
        check(!RegistrarDirect.parseStandardSchedule(t,malformedSlot.toString()).getBoolean("complete"));
        // Regression: scoped rows may have only one school term component,
        // auxiliary opaque teaching IDs, or a localized semester label.
        JSONObject oneComponent=j(schedule.toString()).put("xnm","2026");
        check(RegistrarDirect.parse("schedule",t,page(oneComponent)).getBoolean("complete"));
        JSONObject semesterOnly=j(pending.toString()).put("xqmmc","秋季学期");
        check(RegistrarDirect.parse("schedule",t,page(semesterOnly)).getBoolean("complete"));
        JSONObject opaque=j(schedule.toString()).put("jxb_id","(2025-2026-2)-internal").put("xnmc","2026-2027").put("xqmc","opaque");
        check(RegistrarDirect.parse("schedule",t,page(opaque)).getBoolean("complete"));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(oneComponent.toString()).put("xqm","12"))));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(semesterOnly.toString()).put("xnm","2025"))));
        // On school timetable responses xqmc is the campus name, not the semester.
        // It is an optional auxiliary field; official xqmmc/xqm still validate the term.
        JSONObject campusOnly=j(schedule.toString());campusOnly.remove("jxbmc");campusOnly.put("xqmc","军工路校区");
        check(RegistrarDirect.parse("schedule",t,page(campusOnly)).getBoolean("complete"));
        check(RegistrarDirect.parse("schedule",t,page(j(pending.toString()).put("xqmc","申江校区"))).getBoolean("complete"));
        check(RegistrarDirect.parse("schedule",t,page(j(pending.toString()).put("xqmc","opaque"))).getBoolean("complete"));
        check(RegistrarDirect.parse("schedule",t,page(j(campusOnly.toString()).put("XQMC","不同校区标签"))).getBoolean("complete"));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(campusOnly.toString()).put("xqmmc","2"))));
        check(RegistrarDirect.parse("schedule",t,page(j(campusOnly.toString()).put("xf","3.50000000000000"))).getBoolean("complete"));
        check(RegistrarDirect.parse("schedule",t,page(j(pending.toString()).put("xqmc","2026-2027学年第1学期"))).getBoolean("complete"));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(pending.toString()).put("xqmc","2026-2027学年第2学期"))));
        JSONObject standardOne=new JSONObject(standardRaw.toString());
        standardOne.getJSONObject("xsxx").remove("XQMMC");
        standardOne.getJSONArray("kbList").getJSONObject(0).put("xnm","2026");
        standardOne.getJSONArray("sjkList").getJSONObject(0).put("xqm","3");
        check(RegistrarDirect.parseStandardSchedule(t,standardOne.toString()).getBoolean("complete"));
        // Live next-term regression: one genuine enrolled course has no
        // sksj property yet. Keep the course as pending, never invent a slot.
        AcademicTerm future=TeachingCalendar.next(TeachingCalendar.termFor(java.time.LocalDate.now(AcademicTerm.SHANGHAI)));
        JSONObject noSlot=j(pending.toString());noSlot.remove("sksj");noSlot.remove("jxdd");
        JSONObject nextPending=RegistrarDirect.parse("schedule",future,page(noSlot));
        check(nextPending.getBoolean("complete")&&nextPending.getJSONArray("rows").getJSONObject(0).getString("meeting").equals("待排课"));
        rejects(()->RegistrarDirect.parse("schedule",future,page(j(noSlot.toString()).put("jxdd","A201"))));
        AcademicTerm activeTerm=TeachingCalendar.termFor(java.time.LocalDate.now(AcademicTerm.SHANGHAI));
        AcademicTerm historical=new AcademicTerm(activeTerm.year()-1,1);
        for(AcademicTerm shortTerm:java.util.List.of(activeTerm,historical)){
            JSONObject validPending=RegistrarDirect.parse("schedule",shortTerm,page(noSlot));
            check(validPending.getBoolean("complete")&&validPending.getJSONArray("rows").length()==1&&validPending.getJSONArray("rows").getJSONObject(0).getString("meeting").equals("\u5f85\u6392\u8bfe"));
            rejects(()->RegistrarDirect.parse("schedule",shortTerm,page(j(noSlot.toString()).put("xqj","2"))));
            rejects(()->RegistrarDirect.parse("schedule",shortTerm,page(j(noSlot.toString()).put("jcs",new JSONObject()))));
            rejects(()->RegistrarDirect.parse("schedule",shortTerm,page(j(noSlot.toString()).put("jxdd","A201"))));
        }
        JSONObject genuineFailure=RegistrarDirect.parse("schedule",t,page(schedule,j(noSlot.toString()).put("sksj",new JSONArray())));
        check(!genuineFailure.getBoolean("complete")&&genuineFailure.getJSONArray("rows").length()==2);
        JSONObject olderStandard=new JSONObject(standardRaw.toString());olderStandard.getJSONArray("kbList").put(j(standardPending.toString()).put("kch","Q3"));
        check(RegistrarDirect.parseStandardSchedule(t,olderStandard.toString()).getBoolean("complete"));
        JSONObject invalidRoom=new JSONObject(olderStandard.toString());invalidRoom.getJSONArray("kbList").getJSONObject(1).put("cdmc","A101");
        check(!RegistrarDirect.parseStandardSchedule(t,invalidRoom.toString()).getBoolean("complete"));
        int[] fallbackCalls={0};
        JSONObject fastComplete=RegistrarDirect.parse("schedule",t,page(schedule));
        check(RegistrarDirect.scheduleWithFallback(()->fastComplete,()->{fallbackCalls[0]++;return standardCapture;})==fastComplete&&fallbackCalls[0]==0);
        check(RegistrarDirect.scheduleWithFallback(()->{throw new java.io.IOException("invalid response");},()->{fallbackCalls[0]++;return standardCapture;})==standardCapture&&fallbackCalls[0]==1);
        rejects(()->RegistrarDirect.scheduleWithFallback(()->{throw new java.io.IOException("session changed");},()->{fallbackCalls[0]++;return standardCapture;}));
        check(fallbackCalls[0]==1);
        JSONObject fastPending=RegistrarDirect.parse("schedule",t,page(pending));
        JSONObject standardEmpty=RegistrarDirect.parse("schedule",t,page());
        check(RegistrarDirect.scheduleWithFallback(()->fastPending,()->standardEmpty)==fastPending);
        check(RegistrarDirect.scheduleWithFallback(()->standardEmpty,()->standardCapture)==standardCapture);
        check(RegistrarDirect.standardScheduleFields(new AcademicTerm(2026,2)).get("xqm").equals("12")&&RegistrarDirect.standardScheduleFields(t).get("kzlx").equals("ck"));
        check(RegistrarDirect.allowed(RegistrarDirect.STANDARD_TIMETABLE));
        // Both public timetable formats may carry semicolons inside one week list.
        JSONObject weekly=j(standardClass.toString()).put("zcd","1-5;7-16周");
        JSONObject structured=j(standardRaw.toString()).put("kbList",new JSONArray().put(weekly));
        String slot=RegistrarDirect.parseStandardSchedule(t,structured.toString()).getJSONArray("rows").getJSONObject(0).getString("meeting");
        check(Agenda.occurs(slot,5)&&!Agenda.occurs(slot,6)&&Agenda.occurs(slot,7));
        JSONObject repeatedSchedule=j(schedule.toString()).put("xf","3.500000");
        check(RegistrarDirect.parse("schedule",t,page(schedule,repeatedSchedule)).getJSONArray("rows").length()==2);
        check(RegistrarDirect.parse("schedule",t,page(j(schedule.toString()).put("XF","3.50000"))).getBoolean("complete"));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(schedule.toString()).put("xnm","2026").put("xqm","16"))));
        JSONObject third=j(standardRaw.toString()).put("kbList",new JSONArray()).put("sjkList",new JSONArray());
        third.getJSONObject("xsxx").put("XQM","16");
        rejects(()->RegistrarDirect.parseStandardSchedule(t,third.toString()));
        rejects(()->RegistrarDirect.parse("schedule",t,page(j(schedule.toString()).put("xqmc","2026-2027学年第3学期"))));
        JSONObject awaiting=j(standardClass.toString()).put("sksj",JSONObject.NULL);
        JSONObject mixedFast=RegistrarDirect.parse("schedule",t,new JSONObject(page(schedule,awaiting)).put("totalResult",3).toString());
        JSONObject halfStandard=j(standardRaw.toString());halfStandard.remove("xsxx");
        JSONObject mixedCapture=RegistrarDirect.scheduleWithFallback(()->mixedFast,()->RegistrarDirect.parseStandardSchedule(t,halfStandard.toString()));
        check(!mixedCapture.getBoolean("complete")&&mixedCapture.getJSONArray("rows").length()==4);
        check(mixedCapture.getJSONArray("rows").toString().contains("周三"));
        int[] tries={0,0};
        JSONObject retried=RegistrarDirect.retryRead(()->RegistrarDirect.scheduleWithFallback(()->{
            if(++tries[0]==1)throw new java.io.IOException("temporary_http");
            return fastComplete;
        },()->{tries[1]++;throw new java.io.IOException("unknown timetable slot");}));
        check(retried==fastComplete&&tries[0]==2&&tries[1]==1);
        tries[0]=tries[1]=0;
        JSONObject retriedStandard=RegistrarDirect.retryRead(()->RegistrarDirect.scheduleWithFallback(()->{tries[0]++;return mixedFast;},()->{
            if(++tries[1]==1)throw new java.net.SocketTimeoutException();
            return standardCapture;
        }));
        check(tries[0]==1&&tries[1]==2&&retriedStandard.getJSONArray("rows").length()==4);
        tries[0]=tries[1]=0;
        rejects(()->RegistrarDirect.retryRead(()->RegistrarDirect.scheduleWithFallback(()->{
            tries[0]++;throw new java.io.IOException("temporary_http");
        },()->{tries[1]++;throw new java.io.IOException("temporary_http");})));
        check(tries[0]==2&&tries[1]==2);
        tries[0]=tries[1]=0;
        rejects(()->RegistrarDirect.retryRead(()->RegistrarDirect.scheduleWithFallback(()->{
            tries[0]++;throw new java.io.IOException("temporary_http");
        },()->{tries[1]++;throw new java.io.IOException("session changed");})));
        check(tries[0]==1&&tries[1]==1);
        JSONObject pendingBoth=RegistrarDirect.parse("schedule",t,page(awaiting,pending));
        JSONObject mergedPending=RegistrarDirect.scheduleWithFallback(()->pendingBoth,()->standardCapture);
        check(mergedPending.getBoolean("complete")&&mergedPending.getJSONArray("rows").length()==3);
        JSONObject noCredit=j(schedule.toString());noCredit.remove("xf");
        JSONObject withCredit=RegistrarDirect.parse("schedule",t,page(noCredit,schedule));
        check(withCredit.getBoolean("complete")&&withCredit.getJSONArray("rows").length()==2&&withCredit.getJSONArray("rows").getJSONObject(0).getDouble("credit")==3.5);
        JSONObject disputed=RegistrarDirect.parse("schedule",t,page(schedule,j(schedule.toString()).put("xf","4"),schedule));
        check(!disputed.getBoolean("complete")&&disputed.getJSONArray("rows").length()==2&&!disputed.getJSONArray("rows").getJSONObject(0).has("credit"));
        JSONObject unweighted=RegistrarDirect.parse("schedule",t,page(noCredit));
        check(unweighted.getBoolean("complete")&&!unweighted.getJSONArray("rows").getJSONObject(0).has("credit"));
        JSONObject filled=RegistrarDirect.scheduleWithFallback(()->unweighted,()->fastComplete);
        check(filled.getBoolean("complete")&&filled.getJSONArray("rows").getJSONObject(0).getDouble("credit")==3.5);
        JSONObject old=j("{\"TJLX\":\"1\",\"PM\":\"9\",\"NJZYRS\":\"100\",\"XNMC\":\"2025-2026\",\"XQMC\":\"2\",\"CZSJ\":\"2026-05-01 10:00:00\"}");
        rejects(()->RegistrarDirect.parseRank(page(j(old.toString()).put("XQMC","3").put("XQM","16"))));
        JSONObject current=j(old.toString()).put("PM",8).put("CZSJ","2026-07-01 10:00:00");RegistrarDirect.Ranking rank=RegistrarDirect.parseRank(page(old,current));check(rank.rank()==8);check(rank.total()==100);check(rank.term().equals("2025-2026-2"));check(rank.statTime().equals("2026-07-01 10:00:00"));
        rejects(()->RegistrarDirect.parseRank(page(j(current.toString()).put("TJLX","2"))));rejects(()->RegistrarDirect.parseRank(page(current,j(current.toString()).put("PM",9))));rejects(()->RegistrarDirect.parseRank(page(j(current.toString()).put("PM",101))));
        check(RegistrarDirect.allowed(RegistrarDirect.RANK));check(!RegistrarDirect.allowed("http://jwgl.usst.edu.cn/jwglxt/cjcx/cjcx_cxXsfxcjIndex.html?doType=query"));check(!RegistrarDirect.allowed(RegistrarDirect.PLAN));check(!RegistrarDirect.allowed("https://jwgl.usst.edu.cn.evil.test/"));check(!RegistrarDirect.sessionSame(u->"safe","changed"));check(!RegistrarDirect.sessionSame(u->"bad\r\n","bad\r\n"));
        String tree="<li fxfyqjd_id=''><p class='title1' id='pROOT' yxxf='5' yqzdxf='10' sftg='0'>\" + \"测试专业&nbsp;</li>"+
            "<li fxfyqjd_id='ROOT'><p class='title1' id='pN1' yxxf='5' yqzdxf='10' sftg='0'>\" + \"模块&nbsp;</li>";
        RegistrarPlanDirect.Tree parsed=RegistrarPlanDirect.tree(tree);check(parsed.leaves().size()==1);check(parsed.modules().getJSONObject(0).getDouble("left")==5);check(parsed.modules().getJSONObject(0).getString("title").equals("模块"));
        String sibling=tree.substring(tree.lastIndexOf("<li")).replace("pN1","pN2").replace("模块","模块&amp;模块");
        RegistrarPlanDirect.Tree escaped=RegistrarPlanDirect.tree(tree+sibling);
        check(escaped.leaves().size()==2&&escaped.leaves().get(1).name().equals("模块&模块"));
        rejects(()->RegistrarPlanDirect.tree(tree+sibling.replace("fxfyqjd_id='ROOT'","").replace("&amp;","")));
        rejects(()->RegistrarPlanDirect.tree(tree+sibling.replace("yxxf='5'","yxxf='?'").replace("&amp;","")));
        rejects(()->RegistrarPlanDirect.tree(tree.replace("fxfyqjd_id='ROOT'","fxfyqjd_id='missing'")));
        check(RegistrarPlanDirect.ownId("<label>学号：</label><p class='form-control-static'>1234567890</p>").equals("1234567890"));
        rejects(()->RegistrarPlanDirect.ownId("<label>姓名</label><p class='form-control-static'>1234567890</p>"));
        String branch=tree.substring(tree.lastIndexOf("<li"));
        String twin=tree+sibling+branch.replace("pN1","pL1").replace("'ROOT'","'N1'").replace("模块","同名")
            +branch.replace("pN1","pL2").replace("'ROOT'","'N2'").replace("模块","同名");
        RegistrarPlanDirect.Tree twins=RegistrarPlanDirect.tree(twin);
        check(twins.leaves().size()==2);
        JSONArray pc=RegistrarPlanDirect.courses("[{\"KCMC\":\"测试课程\",\"KCH\":\"TEST\",\"XF\":\"2.5\",\"XDZT\":\"1\"}]",parsed.leaves().get(0)).rows();check(pc.length()==1);check(pc.getJSONObject(0).getString("studyStatus").equals("在修"));check(pc.getJSONObject(0).getString("module").equals("模块"));
        JSONObject sample=new JSONObject().put("KCMC","测试课程").put("KCH","TEST").put("XF","2.5").put("XDZT","1");
        JSONObject badCourse=j(sample.toString()).put("KCH","BAD").put("XDZT","?");
        var leftLeaf=twins.leaves().get(0);var rightLeaf=twins.leaves().get(1);
        JSONObject thirdCourse=j(sample.toString()).put("XQMMC","3").put("XNM","2026").put("XQM","16");
        var unknownTerm=RegistrarPlanDirect.courses(new JSONArray().put(thirdCourse).toString(),leftLeaf);
        check(!unknownTerm.complete()&&unknownTerm.rows().length()==1&&unknownTerm.rows().getJSONObject(0).getString("term").isEmpty());
        var firstTerm=RegistrarPlanDirect.courses(new JSONArray().put(thirdCourse.put("XQM","3").put("XQMMC","1")).toString(),leftLeaf);
        check(firstTerm.complete()&&firstTerm.rows().getJSONObject(0).getString("term").equals(t.key()));
        var part=RegistrarPlanDirect.courses(new JSONArray().put(sample).put(badCourse).toString(),leftLeaf);
        check(!part.complete()&&part.rows().length()==1);
        rejects(()->RegistrarPlanDirect.courses(new JSONArray().put(badCourse).toString(),leftLeaf));
        rejects(()->RegistrarPlanDirect.courses(new JSONArray().put(sample).put(j(sample.toString()).put("XF","3")).toString(),leftLeaf));
        var decimalCourse=RegistrarPlanDirect.courses(new JSONArray().put(j(sample.toString()).put("XF","2.50000000000000000")).toString(),leftLeaf);
        check(decimalCourse.complete()&&decimalCourse.rows().getJSONObject(0).getDouble("credit")==2.5);
        var decimalDuplicate=RegistrarPlanDirect.courses(new JSONArray().put(j(sample.toString()).put("XF","2.5")).put(j(sample.toString()).put("XF","2.500000000000")).toString(),leftLeaf);
        check(decimalDuplicate.complete()&&decimalDuplicate.rows().length()==1);
        rejects(()->RegistrarPlanDirect.courses(new JSONArray().put(j(sample.toString()).put("XF","-1")).toString(),leftLeaf));
        rejects(()->RegistrarPlanDirect.courses(new JSONArray().put(j(sample.toString()).put("XF","1000.00001")).toString(),leftLeaf));
        var rightPage=RegistrarPlanDirect.courses(new JSONArray().put(sample).put(sample).toString(),rightLeaf);
        check(rightPage.complete()&&rightPage.rows().length()==1);
        JSONObject leftRow=part.rows().getJSONObject(0),rightRow=rightPage.rows().getJSONObject(0);
        JSONObject leftModule=twins.modules().getJSONObject(1),rightModule=twins.modules().getJSONObject(3);
        String leftKey=RegistrarPlanDirect.moduleKey(leftModule),rightKey=RegistrarPlanDirect.moduleKey(rightModule);
        check(!leftKey.equals(rightKey)&&leftKey.equals(RegistrarPlanDirect.moduleKey(leftRow))&&rightKey.equals(RegistrarPlanDirect.moduleKey(rightRow)));
        var labels=RegistrarPlanDirect.moduleLabels(java.util.List.of(leftModule,rightModule));
        check(!labels.get(leftKey).equals(labels.get(rightKey)));
        check(RegistrarPlanDirect.uniqueCourses(java.util.List.of(leftRow,rightRow)).get("测试课程")==null);
        check(RegistrarPlanDirect.uniqueCourses(java.util.List.of(leftRow)).get("测试课程")==leftRow);
        JSONObject parentPass=new JSONObject().put("depth",1).put("left",0).put("passed",true);
        JSONObject childFail=new JSONObject().put("depth",2).put("left",0).put("passed",false);
        check(!RegistrarPlanDirect.moduleSatisfied(parentPass,java.util.List.of(parentPass,childFail)));
        check(!RegistrarPlanDirect.moduleSatisfied(childFail,java.util.List.of(parentPass,childFail)));
        childFail.put("passed",true);check(RegistrarPlanDirect.moduleSatisfied(parentPass,java.util.List.of(parentPass,childFail)));
        JSONObject cache=new JSONObject().put("plan",pc).put("modules",new JSONArray().put(new JSONObject().put("title","同名"))).put("updated-plan",1);
        JSONObject summary=new JSONObject().put("modules",twins.modules()).put("rows",new JSONArray()).put("complete",false);
        RegistrarPlanDirect.cachePlan(cache,summary);
        check(cache.getJSONArray("plan").length()==0&&!cache.has("updated-plan")&&!cache.optBoolean("planVerified"));
        JSONObject partialPlan=j(summary.toString()).put("rows",part.rows());
        RegistrarPlanDirect.cachePlan(cache,partialPlan);
        check(cache.getJSONArray("plan").length()==1&&!cache.optBoolean("planVerified"));
        JSONObject full=j(summary.toString()).put("rows",new JSONArray().put(leftRow).put(rightRow)).put("complete",true);
        RegistrarPlanDirect.cachePlan(cache,full);
        RegistrarPlanDirect.cachePlan(cache,full);
        RegistrarPlanDirect.cachePlan(cache,summary);
        check(cache.getJSONArray("plan").length()==2&&cache.optBoolean("planVerified"));
        RegistrarPlanDirect.cachePlan(cache,j(summary.toString()).put("detailsAttempted",true));
        check(cache.getJSONArray("plan").length()==2&&!cache.optBoolean("planVerified"));
        RegistrarPlanDirect.cachePlan(cache,partialPlan);
        check(cache.getJSONArray("plan").length()==2&&!cache.optBoolean("planVerified"));
        RegistrarPlanDirect.cachePlan(cache,j(summary.toString()).put("modules",parsed.modules()));
        check(cache.getJSONArray("plan").length()==0&&!cache.optBoolean("planVerified"));
        // Changing earned credits must not discard the same tree's cached course details.
        RegistrarPlanDirect.cachePlan(cache,full);
        JSONObject changedSummary=j(summary.toString());changedSummary.getJSONArray("modules").getJSONObject(0).put("earned",6);
        RegistrarPlanDirect.cachePlan(cache,changedSummary);
        check(cache.getJSONArray("plan").length()==2&&!cache.optBoolean("planVerified"));
        JSONObject changedPartial=j(changedSummary.toString()).put("detailsAttempted",true).put("rows",part.rows());
        RegistrarPlanDirect.cachePlan(cache,changedPartial);
        check(cache.getJSONArray("plan").length()==2&&!cache.optBoolean("planVerified"));
        JSONObject badIdentity=j(changedPartial.toString());badIdentity.getJSONArray("rows").getJSONObject(0).put("moduleId","UNKNOWN");
        rejects(()->RegistrarPlanDirect.cachePlan(cache,badIdentity));
        RegistrarPlanDirect.cachePlan(cache,full);
        check(cache.optBoolean("planVerified")&&!cache.has("plan-retained"));
        rejects(()->RegistrarPlanDirect.courses("{\"error\":1}",parsed.leaves().get(0)));
        JSONObject hidden=j("{\"kssj\":\"未放开不可查\"}");
        JSONObject shown=j(exam.toString()).put("kssj","2027-01-15(09:00-11:00)");JSONObject filtered=RegistrarDirect.parse("exams",t,page(shown,hidden));check(filtered.getBoolean("complete"));check(filtered.getJSONArray("rows").length()==1);check(filtered.getJSONArray("rows").getJSONObject(0).getString("time").equals("2027-01-15(09:00-11:00)"));
        JSONObject allHidden=RegistrarDirect.parse("exams",t,page(hidden,hidden));check(allHidden.getBoolean("empty")&&allHidden.getBoolean("complete")&&allHidden.getJSONArray("rows").length()==0);check(allHidden.getString("term").equals(t.key()));
        rejects(()->RegistrarDirect.parse("exams",t,page(hidden,j("{\"kssj\":\"未知格式\"}"))));
        String blank="fxfyqjd_id='UNKNOWN'<p class='title1' id='pTMP' yxxf='' yqzdxf='' sftg=''>\" + \"模板&nbsp;";
        RegistrarPlanDirect.Tree repeated=RegistrarPlanDirect.tree((tree+blank+blank).repeat(3));check(repeated.leaves().size()==1);check(repeated.modules().length()==1);
        rejects(()->RegistrarPlanDirect.tree(tree+tree.replace("sftg='0'>\" + \"模块","sftg='1'>\" + \"模块")));
        rejects(()->RegistrarPlanDirect.tree(tree+blank.replace("yxxf=''","yxxf='1'")));
        StringBuilder actualShape=new StringBuilder();for(int repeat=0;repeat<3;repeat++){
            actualShape.append("fxfyqjd_id=''<p class='title1' id='pROOT' yxxf='25' yqzdxf='50' sftg='0'>\" + \"测试专业&nbsp;");
            for(int i=1;i<=25;i++)actualShape.append("fxfyqjd_id='ROOT'<p class='title1' id='pC").append(i).append("' yxxf='1' yqzdxf='2' sftg='0'>\" + \"模块").append(i).append("&nbsp;");actualShape.append(blank).append(blank);
        }RegistrarPlanDirect.Tree liveLike=RegistrarPlanDirect.tree(actualShape.toString());check(liveLike.modules().length()==25&&liveLike.leaves().size()==25);
        // Another major may have more than 30 leaf modules: summary must still display.
        StringBuilder many=new StringBuilder("fxfyqjd_id=''<p class='title1' id='pROOT' yxxf='36' yqzdxf='72' sftg='0'>\" + \"课程结构&nbsp;");
        for(int i=1;i<=36;i++)many.append("fxfyqjd_id='ROOT'<p class='title1' id='pN").append(i).append("' yxxf='1' yqzdxf='2' sftg='0'>\" + \"类别").append(i).append("&nbsp;");
        check(RegistrarPlanDirect.tree(many.toString()).modules().length()==36);
        int[] generation={1};
        java.util.function.BooleanSupplier active=()->generation[0]==1;
        check(RegistrarDirect.currentRead(active,u->"test=a","test=a"));
        check(!RegistrarDirect.currentRead(active,u->"test=b","test=a"));
        check(!RegistrarDirect.currentRead(active,u->{generation[0]++;return "test=a";},"test=a"));
        check(!RegistrarDirect.currentRead(active,u->"test=a","test=a"));
        check(RegistrarDirect.sameCookies("JSESSIONID=abc; route=x", "route=x; JSESSIONID=abc"));
        check(!RegistrarDirect.sameCookies("JSESSIONID=abc; route=x", "route=y; JSESSIONID=abc"));
        check(!RegistrarDirect.sameCookies("JSESSIONID=a; JSESSIONID=b", "JSESSIONID=b; JSESSIONID=a"));
        check(!RegistrarDirect.sameCookies("JSESSIONID=abc", "JSESSIONID=abc; other=1"));
        check(RegistrarDirect.parse("grades",t,page(j(grade.toString()).put("xqmmc","第一学期"))).getJSONArray("rows").getJSONObject(0).getString("term").equals(t.key()));
        check(RegistrarDirect.parse("grades",t,page(j(grade.toString()).put("xnmmc","2026").put("xqmmc","3"))).getJSONArray("rows").getJSONObject(0).getString("term").equals(t.key()));
        JSONObject partialPage=new JSONObject().put("items",new JSONArray(java.util.List.of(grade)));
        JSONObject realRows=RegistrarDirect.parse("grades",t,partialPage.toString());
        check(realRows.getJSONArray("rows").length()==1&&!realRows.getBoolean("complete"));
        JSONObject emptyPage=RegistrarDirect.parse("exams",t,page());
        check(emptyPage.getBoolean("empty")&&emptyPage.getBoolean("complete"));
        rejects(()->RegistrarDirect.parse("grades",t,partialPage.put("success",false).toString()));
        System.out.println("RegistrarDirect: "+count+" checks passed");
    }
}