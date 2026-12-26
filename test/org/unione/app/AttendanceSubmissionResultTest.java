package org.unione.app;
final class AttendanceSubmissionResultTest {
    private static int checks;
    private static void check(boolean condition) { if (!condition) throw new AssertionError("case "+checks); checks++; }
    public static void main(String[] args) {
        var C=AttendanceSubmissionResult.response(200);
        check(C==AttendanceSubmissionResult.Transport.ACCEPTED);
        check(AttendanceSubmissionResult.response(204)==C);
        check(AttendanceSubmissionResult.response(401)==AttendanceSubmissionResult.Transport.ACCESS_DENIED);
        check(AttendanceSubmissionResult.response(403)==AttendanceSubmissionResult.Transport.ACCESS_DENIED);
        check(AttendanceSubmissionResult.response(422)==AttendanceSubmissionResult.Transport.REJECTED);
        check(AttendanceSubmissionResult.response(429)==AttendanceSubmissionResult.Transport.RATE_LIMITED);
        for (int s:new int[]{0,301,409,500,503}) check(AttendanceSubmissionResult.response(s)==AttendanceSubmissionResult.Transport.UNCERTAIN);
        for (var t:AttendanceSubmissionResult.Transport.values()) {
            check(AttendanceSubmissionResult.message(t,AttendanceApi.State.UNKNOWN).contains("暂未取得"));
            check(AttendanceSubmissionResult.message(t,AttendanceApi.State.NOT_CONFIRMED).contains("尚未确认"));
            check(AttendanceSubmissionResult.message(t,AttendanceApi.State.CONFIRMED).equals("学校记录：已签到"));
        }
        System.out.println("AttendanceSubmissionResult: "+checks+" checks passed");
    }
}
