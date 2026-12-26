package org.unione.app;

import java.util.Locale;
import org.json.JSONObject;

/**
 * Independent Java response adapter, informed by the error taxonomy in
 * extrisha/litang (GPL-3.0), rollcall_api.dart, commit 9077b61.
 * HTTP delivery never substitutes for an authenticated personal attendance record.
 * Raw response text is not stored or displayed.
 */
final class AttendanceSubmissionResult {
    enum Transport { NOT_SENT, ACCEPTED, ACCESS_DENIED, REJECTED, RATE_LIMITED, UNCERTAIN,
        ACTIVITY_CLOSED, OUT_OF_RANGE, INVALID_POSITION, DEVICE_IN_USE, BEACON_REQUIRED }
    private AttendanceSubmissionResult() {}
    static Transport response(int status) {
        if (status >= 200 && status < 300) return Transport.ACCEPTED;
        if (status == 401 || status == 403) return Transport.ACCESS_DENIED;
        if (status == 429) return Transport.RATE_LIMITED;
        if (status == 404 || status == 410) return Transport.ACTIVITY_CLOSED;
        if (status == 400 || status == 422) return Transport.REJECTED;
        return Transport.UNCERTAIN;
    }
    static Transport response(int status, String body) {
        Transport basic=response(status);
        if(basic==Transport.ACCESS_DENIED||basic==Transport.RATE_LIMITED)return basic;
        if(body==null||body.isBlank())return basic;
        if(body.length()>65536)return Transport.UNCERTAIN;
        if(body.trim().startsWith("<"))return basic==Transport.ACCEPTED?Transport.ACCESS_DENIED:basic;
        try {
            JSONObject data=new JSONObject(body);
            String errorCode=data.optString("errorCode",data.optString("error_code",data.optString("code",""))).trim().toUpperCase(Locale.ROOT);
            Transport known=switch(errorCode){
                case "ROLLCALL_RADAR_OUT_OF_SCOPE" -> Transport.OUT_OF_RANGE;
                case "RADAR_ROLLCALL_POSITION_INVALID" -> Transport.INVALID_POSITION;
                case "ROLLCALL_DEVICE_ALREADY_IN_USE" -> Transport.DEVICE_IN_USE;
                case "RADAR_SIGNAL_INVALID_NO_SIGNAL" -> Transport.BEACON_REQUIRED;
                default -> null;
            };
            if(known!=null)return known;
            if(basic!=Transport.ACCEPTED)return basic;
            Object explicit=data.opt("error");
            boolean hasError=explicit!=null&&explicit!=JSONObject.NULL&&!Boolean.FALSE.equals(explicit)
                &&!String.valueOf(explicit).isBlank()&&!"0".equals(String.valueOf(explicit));
            String explicitCode=data.optString("errorCode",data.optString("error_code","")).trim();
            boolean hasCode=!explicitCode.isEmpty()&&!"0".equals(explicitCode);
            if(Boolean.FALSE.equals(data.opt("success"))||hasCode||hasError)return Transport.REJECTED;
            return Transport.ACCEPTED;
        }catch(Exception invalid){return basic==Transport.ACCEPTED?Transport.UNCERTAIN:basic;}
    }
    static String message(Transport transport, AttendanceApi.State record) {
        if (record == AttendanceApi.State.CONFIRMED) return "学校记录：已签到";
        String prefix = switch(transport) {
            case NOT_SENT -> "未提交：签到活动、身份或授权未通过核对";
            case ACCEPTED -> "请求已送达，等待学校记录确认";
            case ACCESS_DENIED -> "学校拒绝签到访问，请重新登录或核对授权";
            case REJECTED -> "学校拒绝本次提交，请核对签到方式与活动";
            case RATE_LIMITED -> "学校限制请求频率，请稍后手动核对";
            case UNCERTAIN -> "提交结果不确定，请先核对本人记录";
            case ACTIVITY_CLOSED -> "本次签到活动已结束或不可用";
            case OUT_OF_RANGE -> "不在课堂签到范围内，请到达教室后再签到";
            case INVALID_POSITION -> "本机定位无效，请重新获取真实位置";
            case DEVICE_IN_USE -> "设备已用于其他账号签到，请核对本人账号";
            case BEACON_REQUIRED -> "本活动需要教室蓝牙信标，请在现场按学校要求签到";
        };
        if (record == AttendanceApi.State.NOT_CONFIRMED) return prefix + "；学校记录尚未确认签到";
        return prefix + "；暂未取得可核实的学校记录";
    }
}
