package org.unione.app;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Verified 2026–2027 USST calendar from the bundled official calendar1.png. */
final class TeachingCalendar {
    record TermWeeks(LocalDate start,int weeks,int theoryStart,int theoryEnd,int examStart,int examEnd,int shortStart,int shortEnd){
        LocalDate end(){return start.plusWeeks(weeks).minusDays(1);}
        int clamp(int week){return Math.max(1,Math.min(weeks,week));}
        int weekOf(LocalDate date){if(date.isBefore(start)||date.isAfter(end()))return 0;return (int)(ChronoUnit.DAYS.between(start,date)/7)+1;}
        int nearestWeek(LocalDate date){return date.isBefore(start)?1:date.isAfter(end())?weeks:weekOf(date);}
        LocalDate monday(int week){return start.plusWeeks(clamp(week)-1L);}
        String phase(int week){
            if(week>=examStart&&week<=examEnd)return "考试周";
            if(week>=shortStart&&week<=shortEnd)return "短学期";
            if(week>=theoryStart&&week<=theoryEnd)return "理论教学";
            return "";
        }
    }
    private TeachingCalendar(){}
    static TermWeeks verified(AcademicTerm term){
        if(term==null||term.year()!=2026)return null;
        return term.semester()==1?new TermWeeks(LocalDate.of(2026,9,7),20,3,18,19,20,1,2):
            term.semester()==2?new TermWeeks(LocalDate.of(2027,2,22),20,1,16,17,18,19,20):null;
    }
    static AcademicTerm next(AcademicTerm term){return term.semester()==1?new AcademicTerm(term.year(),2):new AcademicTerm(term.year()+1,1);}
    static AcademicTerm previous(AcademicTerm term){return term.semester()==2?new AcademicTerm(term.year(),1):new AcademicTerm(term.year()-1,2);}
    static AcademicTerm termFor(LocalDate date){
        AcademicTerm term=AcademicTerm.at(date);
        TermWeeks previous=verified(previous(term));
        TermWeeks candidate=verified(term);
        // AcademicTerm.at uses months; the real calendar starts later after vacation.
        if(candidate!=null&&date.isBefore(candidate.start())&&previous!=null)return previous(term);
        return term;
    }
    static boolean future(AcademicTerm requested,AcademicTerm current){
        return requested.year()>current.year()||requested.year()==current.year()&&requested.semester()>current.semester();
    }
}
