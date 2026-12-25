package org.unione.app;
import java.time.*;
public final class LatestRequirementsTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        AcademicTerm t=new AcademicTerm(2026,1);
        check(!ForecastPolicy.editable(t,t,ForecastPolicy.reported("0",0,"")));
        check(!ForecastPolicy.editable(t,t,ForecastPolicy.reported("59",-1,"")));
        check(!ForecastPolicy.editable(t,t,ForecastPolicy.reported("合格",-1,"")));
        check(!ForecastPolicy.editable(t,t,ForecastPolicy.reported("",3.0,"")));
        check(!ForecastPolicy.editable(t,t,ForecastPolicy.reported("",-1,"已通过")));
        check(ForecastPolicy.editable(t,t,ForecastPolicy.reported("未出成绩",-1,"在读")));
        for(String missing:new String[]{"未见成绩","无成绩","暂无成绩","未查询到成绩","未录入成绩","未公布","待出成绩","未发布成绩"})
            check(ForecastPolicy.editable(t,t,ForecastPolicy.reported(missing,0,"在修")));
        check(!ForecastPolicy.editable(t,t,ForecastPolicy.reported("缺考",-1,"")));
        check(!ForecastPolicy.editable(t,t,ForecastPolicy.reported("不及格",-1,"")));
        check(!ForecastPolicy.editable(t,t,ForecastPolicy.reported("未见成绩",-1,"未通过")));
        check(ForecastPolicy.editable(t,t,ForecastPolicy.reported(" 未见　成绩 ",-1,"")));
        check(!ForecastPolicy.editable(t,new AcademicTerm(2025,2),false));
        check(!ForecastPolicy.editable(t,null,false));
        check(HomeGreeting.greet(LocalTime.of(8,0),"陈明远").equals("早上好，明远"));
        check(HomeGreeting.greet(LocalTime.NOON,"明远").equals("中午好，明远"));
        check(HomeGreeting.greet(LocalTime.of(16,0),"").equals("下午好，同学"));
        check(HomeGreeting.greet(LocalTime.of(18,0),"李雷").equals("晚上好，李雷"));
        check(HomeGreeting.greet(LocalTime.of(23,0),null).equals("夜深了，同学"));
        check(HomeGreeting.tomorrow(new Agenda.Slot(1,2)).equals("明天第一节 早八"));
        check(HomeGreeting.tomorrow(new Agenda.Slot(3,5)).equals("明天第一节 早十"));
        check(HomeGreeting.tomorrow(new Agenda.Slot(6,7)).contains("上午没课"));
        check(HomeGreeting.tomorrow(null).equals("明天没课"));
        System.out.println("LatestRequirements: 28 scenarios passed");
    }
}