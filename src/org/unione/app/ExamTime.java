package org.unione.app;

import java.time.*;
import java.util.regex.*;

final class ExamTime {
    private static final Pattern START = Pattern.compile(
            "(?<![0-9])([0-9]{4})[-./年]([0-9]{1,2})[-./月]([0-9]{1,2})日?"
                    + "[\\s(（]*([0-9]{1,2}):([0-9]{2})(?![0-9])");

    static Instant read(String text) {
        Matcher match = START.matcher(text);
        if (!match.find()) return null;
        try {
            return LocalDateTime.of(number(match, 1), number(match, 2), number(match, 3),
                    number(match, 4), number(match, 5)).atZone(AcademicTerm.SHANGHAI).toInstant();
        } catch (DateTimeException ignored) {
            return null;
        }
    }

    private static int number(Matcher match, int group) {
        return Integer.parseInt(match.group(group));
    }
}
