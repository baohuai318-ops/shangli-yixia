package org.unione.app;
import java.time.*;
import java.util.*;
public final class AgendaTest {
    public static void main(String[] args){
        var lessons=List.of(Agenda.parse("周五 第1-2节 3-18周"),Agenda.parse("周五 第3-5节"));
        assert Agenda.labels(lessons,469).equals(List.of("下节"));
        assert Agenda.labels(lessons,470).equals(List.of("这节","下节"));
        assert Agenda.labels(lessons,510).equals(List.of("这节","下节"));
        assert Agenda.labels(List.of(),510).isEmpty();
        assert lessons.get(0).end()==565;
        assert Agenda.parse("第8-10节").time().equals("14:45–16:55");
        assert Agenda.parse("第11-13节").time().equals("18:00–20:10");
        // 2026-2027 official revised 13-period timetable, with 40-minute periods.
        String[] expected={"08:00–08:40","08:45–09:25","09:45–10:25","10:30–11:10","11:15–11:55","13:00–13:40","13:45–14:25","14:45–15:25","15:30–16:10","16:15–16:55","18:00–18:40","18:45–19:25","19:30–20:10"};
        for(int i=1;i<=13;i++){
            var slot=Agenda.parse("第"+i+"节");
            assert slot.time().equals(expected[i-1]);
            assert slot.end()-slot.begin()==40;
        }
        assert Agenda.parse("第1-2节").time().equals("08:00–09:25");
        assert Agenda.parse("第3-5节").time().equals("09:45–11:55");
        assert Agenda.parse("第0节")==null;
        assert !Agenda.occurs("周五 第1-2节 3-18周",19);
        assert Agenda.occurs("周五 第1-2节 3-18周",16);
        assert !Agenda.occurs("第1节 1-15单周",4);
        assert Agenda.occurs("周一 第1节 1-16周(单周)",3);
        assert !Agenda.occurs("周一 第1节 1-16周(单周)",4);
        assert Agenda.occurs("周一 第1节 2-16周（双）",4);
        assert Agenda.occurs("周一 第1节 1-3周，5-6周",5);
        assert !Agenda.occurs("周一 第1节 1-3周，5-6周",4);
        assert !Agenda.validWeeks("18-1周");
        assert !Agenda.validWeeks("999999999999999999999999999999周");
        assert !Agenda.occurs("周一 第1节 999999999999999999999999999999周",5);
        assert Agenda.parse("第9999999999999999999999999节")==null;
        var now=Instant.parse("2026-12-25T05:00:00Z");
        for(int i:new int[]{0,1,30,31}) assert Agenda.days(now,now.plusSeconds(60+86400L*i))==(i==31?-1:i);
        assert Agenda.days(now,now.minusSeconds(1))==-1;
        System.out.println("Agenda: all scenarios passed");
    }
}
