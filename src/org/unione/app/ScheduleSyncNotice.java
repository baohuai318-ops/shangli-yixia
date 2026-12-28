package org.unione.app;

/** Presentation policy only. Accepted timetable records keep their original completeness
 * and cache semantics; no user-facing failure banner for a saved partial timetable. */
final class ScheduleSyncNotice {
    private ScheduleSyncNotice(){}
    static boolean suppress(String kind,boolean accepted,String diagnostic){
        return accepted&&("schedule".equals(kind)||kind.startsWith("schedule@"))&&"partial".equals(diagnostic);
    }
}
