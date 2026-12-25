package org.unione.app;

import java.time.LocalDate;
import java.time.Instant;

public class AcademicTermTest {
    public static void main(String[] args) {
        AcademicTerm current = new AcademicTerm(2026, 1);
        check(current.equals(AcademicTerm.at(LocalDate.parse("2027-01-18"))));
        check(new AcademicTerm(2026, 2).equals(AcademicTerm.at(LocalDate.parse("2027-03-01"))));
        check(current.equals(AcademicTerm.identify("大学物理（26-27-1）")));
        check(current.equals(AcademicTerm.identify("2026-2027学年第一学期")));
        check(current.equals(AcademicTerm.identify("算法\n开课时间：2026-09-16～2028-09-16")));
        check(!current.equals(AcademicTerm.identify("开课时间：2025-12-02～2027-12-02")));
        check(AcademicTerm.identify("材料学") == null);
        check(AcademicTerm.identify("开课时间：2026-09-31") == null);
        check(Instant.parse("2027-01-11T01:00:00Z").equals(ExamTime.read("2027-01-11 (09:00-11:00)")));
        check(ExamTime.read("1月11日 09:00") == null);
        check(ExamTime.read("2027-02-31 09:00") == null);
        System.out.println("AcademicTerm and ExamTime: all scenarios passed");
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}

