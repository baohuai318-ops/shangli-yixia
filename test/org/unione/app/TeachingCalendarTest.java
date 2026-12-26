package org.unione.app;

import java.time.LocalDate;

public final class TeachingCalendarTest {
    private static int checks;
    private static void check(boolean b,String detail){if(!b)throw new AssertionError(detail);checks++;}
    public static void main(String[] args){
        AcademicTerm fall=new AcademicTerm(2026,1),spring=new AcademicTerm(2026,2);
        var f=TeachingCalendar.verified(fall);var s=TeachingCalendar.verified(spring);
        check(f.weeks()==20&&s.weeks()==20,"official academic calendar");
        check(f.start().equals(LocalDate.of(2026,9,7))&&f.end().equals(LocalDate.of(2027,1,24)),"fall bounds");
        check(s.start().equals(LocalDate.of(2027,2,22))&&s.end().equals(LocalDate.of(2027,7,11)),"spring bounds");
        check(f.phase(1).equals("短学期")&&f.phase(3).equals("理论教学")&&f.phase(19).equals("考试周"),"fall phases");
        check(s.phase(16).equals("理论教学")&&s.phase(17).equals("考试周")&&s.phase(20).equals("短学期"),"spring phases");
        for(int week=-40;week<=50;week++){
            for(var t:new TeachingCalendar.TermWeeks[]{f,s}){
                int clamped=t.clamp(week);
                check(clamped>=1&&clamped<=20,"week boundary");
                check(t.weekOf(t.monday(week))==clamped,"monday always in teaching term");
            }
        }
        check(f.weekOf(f.end().plusDays(1))==0,"no week 21 in vacation");
        check(s.weekOf(s.start().minusDays(1))==0,"no week zero");
        check(s.weekOf(s.end().plusDays(1))==0,"summer vacation excluded");
        check(f.nearestWeek(LocalDate.of(2027,2,17))==20,"fall viewing later clamps");
        check(s.nearestWeek(LocalDate.of(2026,12,27))==1,"future term first week");
        check(TeachingCalendar.termFor(LocalDate.of(2027,2,21)).equals(fall),"winter vacation retains prior semester");
        check(TeachingCalendar.termFor(LocalDate.of(2027,2,22)).equals(spring),"explicit spring boundary");
        check(TeachingCalendar.next(fall).equals(spring)&&TeachingCalendar.previous(spring).equals(fall),"adjacent term navigation");
        check(TeachingCalendar.future(spring,fall)&&!TeachingCalendar.future(fall,spring),"future empty classification");
        check(TeachingCalendar.verified(new AcademicTerm(2025,1))==null,"unknown calendar not fabricated");
        System.out.println("TeachingCalendarTest: "+checks+" checks passed");
    }
}
