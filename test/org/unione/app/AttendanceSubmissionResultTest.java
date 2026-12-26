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
        check(AttendanceSubmissionResult.response(200,"<html>login</html>")==AttendanceSubmissionResult.Transport.ACCESS_DENIED);
        check(AttendanceSubmissionResult.response(200,"{\"success\":false}")==AttendanceSubmissionResult.Transport.REJECTED);
        check(AttendanceSubmissionResult.response(200,"{\"error\":\"denied\"}")==AttendanceSubmissionResult.Transport.REJECTED);
        check(AttendanceSubmissionResult.response(200,"{\"error_code\":15}")==AttendanceSubmissionResult.Transport.REJECTED);
        check(AttendanceSubmissionResult.response(200,"{\"status_name\":\"present\"}")==C);
        check(AttendanceSubmissionResult.response(200,"not json")==AttendanceSubmissionResult.Transport.UNCERTAIN);
        check(AttendanceSubmissionResult.response(200,"{\"errorCode\":\"ROLLCALL_RADAR_OUT_OF_SCOPE\"}")==AttendanceSubmissionResult.Transport.OUT_OF_RANGE);
        check(AttendanceSubmissionResult.response(400,"{\"errorCode\":\"RADAR_ROLLCALL_POSITION_INVALID\"}")==AttendanceSubmissionResult.Transport.INVALID_POSITION);
        check(AttendanceSubmissionResult.response(200,"{\"errorCode\":\"ROLLCALL_DEVICE_ALREADY_IN_USE\"}")==AttendanceSubmissionResult.Transport.DEVICE_IN_USE);
        check(AttendanceSubmissionResult.response(400,"{\"errorCode\":\"RADAR_SIGNAL_INVALID_NO_SIGNAL\"}")==AttendanceSubmissionResult.Transport.BEACON_REQUIRED);
        check(AttendanceSubmissionResult.response(404,"")==AttendanceSubmissionResult.Transport.ACTIVITY_CLOSED);
        check(AttendanceSubmissionResult.response(200,"z".repeat(65537))==AttendanceSubmissionResult.Transport.UNCERTAIN);
        for (var t:AttendanceSubmissionResult.Transport.values()) {
            check(AttendanceSubmissionResult.message(t,AttendanceApi.State.UNKNOWN).contains("暂未取得"));
            check(AttendanceSubmissionResult.message(t,AttendanceApi.State.NOT_CONFIRMED).contains("尚未确认"));
            check(AttendanceSubmissionResult.message(t,AttendanceApi.State.CONFIRMED).equals("学校记录：已签到"));
        }
        System.out.println("AttendanceSubmissionResult: "+checks+" checks passed");
    }
}
