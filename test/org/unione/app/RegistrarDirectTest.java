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
        JSONObject invalid=j(grade.toString()).put("kch","OTHER").put("jd","invalid");
        JSONObject mixedGrades=RegistrarDirect.parse("grades",t,page(grade,invalid));
        check(!mixedGrades.getBoolean("complete")&&mixedGrades.getJSONArray("rows").length()==1);
        check(mixedGrades.getJSONArray("rows").getJSONObject(0).getString("code").equals("M1"));
        rejects(()->RegistrarDirect.parse("grades",t,page(grade,j(grade.toString()).put("jd","invalid"))));
        rejects(()->RegistrarDirect.parse("grades",t,new JSONObject(page(grade,invalid)).put("totalPage",2).toString()));
        rejects(()->RegistrarDirect.parse("grades",t,new JSONObject(page(grade)).put("currentPage",2).toString()));
        JSONObject exam=j("{\"kcmc\":\"代数\",\"kch\":\"M1\",\"kssj\":\"2027-01-15 09:00-11:00\",\"cdmc\":\"A201\",\"zwh\":\"12\",\"xnmmc\":\"2026-2027\",\"xqmmc\":\"1\"}");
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
        JSONObject wrongMeta=new JSONObject(standardRaw.toString());wrongMeta.getJSONObject("xsxx").put("XQMMC","2");
        rejects(()->RegistrarDirect.parseStandardSchedule(t,wrongMeta.toString()));
        JSONObject missingPlan=new JSONObject(standardRaw.toString());missingPlan.remove("sjkList");
        check(!RegistrarDirect.parseStandardSchedule(t,missingPlan.toString()).getBoolean("complete"));
        JSONObject missingMeta=new JSONObject(standardRaw.toString());missingMeta.remove("xsxx");
        check(!RegistrarDirect.parseStandardSchedule(t,missingMeta.toString()).getBoolean("complete"));
        JSONObject wrongClass=new JSONObject(standardRaw.toString());wrongClass.getJSONArray("kbList").getJSONObject(0).put("jxbmc","(2026-2027-2)-Q1");
        rejects(()->RegistrarDirect.parseStandardSchedule(t,wrongClass.toString()));
        JSONObject malformedSlot=new JSONObject(standardRaw.toString());malformedSlot.getJSONArray("kbList").getJSONObject(0).put("xqj","9");
        check(!RegistrarDirect.parseStandardSchedule(t,malformedSlot.toString()).getBoolean("complete"));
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
        JSONObject old=j("{\"TJLX\":\"1\",\"PM\":\"9\",\"NJZYRS\":\"100\",\"XNMC\":\"2025-2026\",\"XQMC\":\"2\",\"CZSJ\":\"2026-05-01 10:00:00\"}");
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
        JSONArray pc=RegistrarPlanDirect.courses("[{\"KCMC\":\"测试课程\",\"KCH\":\"TEST\",\"XF\":\"2.5\",\"XDZT\":\"1\"}]",parsed.leaves().get(0));check(pc.length()==1);check(pc.getJSONObject(0).getString("studyStatus").equals("在修"));check(pc.getJSONObject(0).getString("module").equals("模块"));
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