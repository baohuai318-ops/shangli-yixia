package org.unione.app;
import java.util.*;
import static org.unione.app.CourseTermMatcher.Decision.*;

public final class CourseTermMatcherTest {
    static void check(boolean value){if(!value)throw new AssertionError();}
    static CourseTermMatcher.Course row(String id,String title){return new CourseTermMatcher.Course(id,title,null);}
    static void eq(Map<String,CourseTermMatcher.Decision> result,String id,CourseTermMatcher.Decision d){check(result.get(id)==d);}
    public static void main(String[] args){
        AcademicTerm current=new AcademicTerm(2026,1),past=new AcademicTerm(2025,2);
        var courses=List.of(row("c","Ｃ程序设计"),row("p","概率 论"),row("o","常微分方程"),row("old","高等代数"),row("unknown","额外课程"),
                row("one","数学实验（上）"),row("two","数学实验(上)"),new CourseTermMatcher.Course("explicit","未知",current),
                new CourseTermMatcher.Course("past","C程序设计",past));
        var roster=List.of("C程序设计","概率论","常微分方程","数学实验(上)");
        var known=List.of("高等代数","C程序设计");
        var found=CourseTermMatcher.classify(courses,current,roster,known,List.of("old","unknown","one"),List.of("o","explicit"),true);
        eq(found,"c",CURRENT_MATCH);eq(found,"p",CURRENT_MATCH);eq(found,"o",CURRENT_MATCH);
        eq(found,"old",HISTORICAL_MATCH);eq(found,"unknown",UNMATCHED);eq(found,"one",AMBIGUOUS);eq(found,"two",AMBIGUOUS);
        eq(found,"explicit",UNMATCHED);eq(found,"past",EXPLICIT_OTHER);
        found=CourseTermMatcher.classify(List.of(row("c","Ｃ程序设计"),row("p","概率　论"),row("o","常微分方程")),current,roster,known,null,null,true);
        eq(found,"c",CURRENT_MATCH);eq(found,"p",CURRENT_MATCH);eq(found,"o",CURRENT_MATCH);
        found=CourseTermMatcher.classify(courses,current,null,known,List.of("p"),List.of("o"),true);
        eq(found,"p",MANUAL_ACCEPT);eq(found,"o",MANUAL_IGNORE);eq(found,"unknown",NEED_REGISTRAR);eq(found,"explicit",EXPLICIT_CURRENT);
        found=CourseTermMatcher.classify(List.of(row("p","概率论"),row("p","概率论")),current,roster,known,null,null,true);
        eq(found,"p",CURRENT_MATCH);
        found=CourseTermMatcher.classify(List.of(row("p","概率论")),current,roster,known,null,null,false);
        eq(found,"p",INCOMPLETE_ROSTER);
        check(!CourseTermMatcher.name("数字分析").equals(CourseTermMatcher.name("数值分析")));
        check(!CourseTermMatcher.name("数学分析(1)").equals(CourseTermMatcher.name("数学分析(2)")));
        check(CourseTermMatcher.name("Ｃ程序设计").equals(CourseTermMatcher.name("C程序设计")));
        check(CourseTermMatcher.name("交互综合英语（2026-2027-1）").equals("交互综合英语"));
        check(CourseTermMatcher.name("[2026-2027-1]交互综合英语").equals("交互综合英语"));
        check(!CourseTermMatcher.name("数学分析(2026-2028-1)").equals("数学分析"));
        System.out.println("CourseTermMatcherTest PASS: exact roster, duplicates, explicit terms, old/unknown skip, absent registrar, incomplete listing, conservative normalization");
    }
}
