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
        assert lessons.get(0).end()==570;
        assert Agenda.parse("第8-10节").time().equals("14:45–17:00");
        assert Agenda.parse("第11-13节").time().equals("18:00–20:15");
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
