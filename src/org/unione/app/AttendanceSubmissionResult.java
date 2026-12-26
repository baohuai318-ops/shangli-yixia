package org.unione.app;

/**
 * Separate transport response from the authenticated personal record.
 * Inspired by LiTang's SignResult presentation; no response body or secret is retained.
 */
final class AttendanceSubmissionResult {
    enum Transport { NOT_SENT, ACCEPTED, ACCESS_DENIED, REJECTED, RATE_LIMITED, UNCERTAIN }
    private AttendanceSubmissionResult() {}
    static Transport response(int status) {
        if (status >= 200 && status < 300) return Transport.ACCEPTED;
        if (status == 401 || status == 403) return Transport.ACCESS_DENIED;
        if (status == 429) return Transport.RATE_LIMITED;
        if (status == 400 || status == 404 || status == 410 || status == 422) return Transport.REJECTED;
        return Transport.UNCERTAIN;
    }
    static String message(Transport transport, AttendanceApi.State record) {
        if (record == AttendanceApi.State.CONFIRMED) return "学校记录：已签到";
        String prefix = switch(transport) {
            case NOT_SENT -> "未提交：签到活动、身份或授权未通过核对";
            case ACCEPTED -> "请求已送达，等待学校记录确认";
            case ACCESS_DENIED -> "学校拒绝签到访问，请核对平台授权";
            case REJECTED -> "学校拒绝本次提交，请核对签到方式与活动";
            case RATE_LIMITED -> "学校限制请求频率，请稍后手动核对";
            case UNCERTAIN -> "提交结果不确定，请先核对本人记录";
        };
        if (record == AttendanceApi.State.NOT_CONFIRMED) return prefix + "；学校记录尚未确认签到";
        return prefix + "；暂未取得可核实的学校记录";
    }
}
