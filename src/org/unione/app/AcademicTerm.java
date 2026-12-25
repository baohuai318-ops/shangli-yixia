package org.unione.app;

import java.time.*;
import java.util.regex.*;

record AcademicTerm(int year, int semester) {
    static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final Pattern LABEL = Pattern.compile(
            "(?<![0-9])([0-9]{4}|[0-9]{2})\\s*[-—–/]\\s*([0-9]{4}|[0-9]{2})"
                    + "\\s*(?:[-—–/]\\s*([12])(?![0-9])|(?:学年)?\\s*第?([一二12])学期)");
    private static final Pattern START = Pattern.compile(
            "开课时间\\s*[:：]\\s*([0-9]{4})[-./]([0-9]{1,2})[-./]([0-9]{1,2})");

    static AcademicTerm at(LocalDate date) {
        int month = date.getMonthValue();
        if (month >= 9) return new AcademicTerm(date.getYear(), 1);
        return new AcademicTerm(date.getYear() - 1, month == 1 ? 1 : 2);
    }

    static AcademicTerm now() {
        return at(LocalDate.now(SHANGHAI));
    }

    static AcademicTerm identify(String text) {
        Matcher label = LABEL.matcher(text);
        while (label.find()) {
            int firstYear = year(label.group(1));
            int secondYear = year(label.group(2));
            if (secondYear != firstYear + 1) continue;
            String number = label.group(3) == null ? label.group(4) : label.group(3);
            return new AcademicTerm(firstYear, number.equals("1") || number.equals("一") ? 1 : 2);
        }
        Matcher start = START.matcher(text);
        if (start.find()) {
            try {
                return at(LocalDate.of(Integer.parseInt(start.group(1)), Integer.parseInt(start.group(2)),
                        Integer.parseInt(start.group(3))));
            } catch (DateTimeException ignored) {
                return null;
            }
        }
        return null;
    }

    private static int year(String value) {
        int number = Integer.parseInt(value);
        return value.length() == 2 ? 2000 + number : number;
    }

    String key() {
        return year + "-" + (year + 1) + "-" + semester;
    }

    String label() {
        return year + "—" + (year + 1) + " 学年第 " + semester + " 学期";
    }
}

