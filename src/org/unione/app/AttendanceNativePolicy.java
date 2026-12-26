package org.unione.app;

import java.net.URI;
import java.net.URLDecoder;
import java.util.*;

/**
 * Local validation for active classroom events.
 * QR field names and compact Base36 interpretation independently implemented from
 * BigSilverFish/usst-jwgl-client (GPL-3.0), TronClassQrParser.kt / RollcallWriteResult.kt,
 * commit 0eba3fa0d5c3edd1e2f7fc7250bdc97a18f5f79e. Only the bound submission path receives scanned data.
 */
final class AttendanceNativePolicy {
    private static final long MAX_EVENT_AGE_MS=30_000, MAX_LOCATION_AGE_MS=15_000;
    private static final double MAX_LOCAL_ACCURACY_METERS=100;
    enum Block {
        READY("本地输入可用，实际签到仍需学校确认"),
        UNAVAILABLE("应用内提交尚未接通：学校移动签到授权未验证"),
        UNKNOWN_IDENTITY("本人身份尚未核实"),
        CHANGED_SESSION("校园会话已变化"),
        STALE_EVENT("请刷新实际课堂签到活动"),
        INACTIVE("当前活动不允许继续签到"),
        UNSUPPORTED("该签到方式尚未支持"),
        MISSING_DEVICE_BINDING("学校尚未验证实际设备绑定"),
        WRONG_ACTIVITY("授权与本次签到活动不匹配"),
        EXPIRED_AUTHORIZATION("学校授权已过期");
        final String message;
        Block(String message){this.message=message;}
    }
    enum Source { USER_TYPED, LIVE_CAMERA, FRESH_DEVICE_GPS, USER_CONFIRMED, OTHER }
    enum Input { ACCEPTABLE_LOCAL_INPUT, BLOCKED, WRONG_SOURCE, INVALID_INPUT, STALE_LOCATION, MOCK_LOCATION, LOW_ACCURACY }
    enum Completion { NOT_SUBMITTED, AWAITING_SCHOOL_VERIFICATION, NOT_CONFIRMED, OFFICIALLY_CONFIRMED }

    /** Internal evidence contract. Only school-issued facts qualify.
     * No raw session, device identifier, or code belongs here.
     * No field or boolean may be synthesized as an authorization substitute.
     */
    static final class AuthorizationEvidence {
        final boolean independentClientGranted, authenticatedSessionVerified, realDeviceBound;
        final long userId,eventId,validUntilElapsedMs;
        final AttendanceApi.Type method;
        AuthorizationEvidence(boolean independentClientGranted,boolean authenticatedSessionVerified,
                              boolean realDeviceBound,long userId,long eventId,AttendanceApi.Type method,long validUntilElapsedMs){
            this.independentClientGranted=independentClientGranted;this.authenticatedSessionVerified=authenticatedSessionVerified;
            this.realDeviceBound=realDeviceBound;this.userId=userId;this.eventId=eventId;this.method=method;
            this.validUntilElapsedMs=validUntilElapsedMs;
        }
        @Override public String toString(){return "AuthorizationEvidence[redacted]";}
    }
    static final class Readiness {
        private final Block block;
        private final AttendanceApi.Type type;
        private final long eventId,courseId,userId;
        private boolean transport;
        private Readiness(Block block,AttendanceApi.Event event,long user){
            this.block=block;this.type=event==null?AttendanceApi.Type.OTHER:event.type();
            this.eventId=event==null?0:event.id();this.courseId=event==null?0:event.courseId();this.userId=user;
        }
        Block block(){return block;}
        boolean mayOpenInput(){return block==Block.READY;}
        boolean hasWriteTransport(){return transport;}
        boolean bind(AttendanceOAuth.Classroom session){
            transport=mayOpenInput()&&session!=null&&session.boundDevice!=null&&session.uid==userId;
            return transport;
        }
        @Override public String toString(){return "Readiness["+block+"]";}
    }

    private AttendanceNativePolicy(){}

    /** Caller must supply only a fresh activity from the authenticated provider. */
    static Readiness readiness(AttendanceApi.Event event,long uid,long eventObservedElapsedMs,long nowElapsedMs,
                               boolean sameSession,AuthorizationEvidence evidence){
        Block blocker;
        if(event==null||event.id()<=0||event.courseId()<=0||event.expired()||event.state()==AttendanceApi.State.CONFIRMED)
            blocker=Block.INACTIVE;
        else if(event.type()==null||event.type()==AttendanceApi.Type.OTHER)blocker=Block.UNSUPPORTED;
        else if(evidence==null||!evidence.independentClientGranted||!evidence.authenticatedSessionVerified)
            blocker=Block.UNAVAILABLE;
        else if(uid<=0||evidence.userId<=0||event.state()==AttendanceApi.State.UNKNOWN)blocker=Block.UNKNOWN_IDENTITY;
        else if(!sameSession||uid!=evidence.userId)blocker=Block.CHANGED_SESSION;
        else if(eventObservedElapsedMs<0||nowElapsedMs<eventObservedElapsedMs||
                nowElapsedMs-eventObservedElapsedMs>MAX_EVENT_AGE_MS)blocker=Block.STALE_EVENT;
        else if(!evidence.realDeviceBound)blocker=Block.MISSING_DEVICE_BINDING;
        else if(event.id()!=evidence.eventId||event.type()!=evidence.method)blocker=Block.WRONG_ACTIVITY;
        else if(evidence.validUntilElapsedMs<=nowElapsedMs)blocker=Block.EXPIRED_AUTHORIZATION;
        else blocker=Block.READY;
        return new Readiness(blocker,event,uid);
    }

    /**
     * CAS is a school-authenticated user session, not a fabricated OAuth grant.
     * Local readiness validates the present user's event and real installation identity.
     * The submission server still decides whether the session and device are permitted.
     */
    static Readiness casReadiness(AttendanceApi.Event event,long expectedUser,long observedUser,
                                  long observedAt,long now,boolean sameSession,boolean installationPresent){
        Block blocker;
        if(event==null||event.id()<=0||event.courseId()<=0||event.expired()||event.state()==AttendanceApi.State.CONFIRMED)
            blocker=Block.INACTIVE;
        else if(event.type()==null||event.type()==AttendanceApi.Type.OTHER)blocker=Block.UNSUPPORTED;
        else if(expectedUser<=0||observedUser<=0||event.state()!=AttendanceApi.State.NOT_CONFIRMED)blocker=Block.UNKNOWN_IDENTITY;
        else if(!sameSession||observedUser!=expectedUser)blocker=Block.CHANGED_SESSION;
        else if(observedAt<0||now<observedAt||now-observedAt>MAX_EVENT_AGE_MS)blocker=Block.STALE_EVENT;
        else if(event.type()!=AttendanceApi.Type.SELF&&!installationPresent)blocker=Block.MISSING_DEVICE_BINDING;
        else blocker=Block.READY;
        var ready=new Readiness(blocker,event,expectedUser);
        ready.transport=ready.mayOpenInput();
        return ready;
    }

    static Input digit(Readiness gate,Source source,String entered){
        if(gate==null||!gate.mayOpenInput()||gate.type!=AttendanceApi.Type.NUMBER)return Input.BLOCKED;
        if(source!=Source.USER_TYPED)return Input.WRONG_SOURCE;
        // No autofill/paste/guessing/code-search: caller must obtain the code directly from
        // the present user's deliberate input; only four ASCII digits are locally acceptable.
        return entered!=null&&entered.matches("[0-9]{4}")?Input.ACCEPTABLE_LOCAL_INPUT:Input.INVALID_INPUT;
    }

    static Input self(Readiness gate,Source source,boolean deliberateConfirmation){
        if(gate==null||!gate.mayOpenInput()||gate.type!=AttendanceApi.Type.SELF)return Input.BLOCKED;
        if(source!=Source.USER_CONFIRMED)return Input.WRONG_SOURCE;
        return deliberateConfirmation?Input.ACCEPTABLE_LOCAL_INPUT:Input.INVALID_INPUT;
    }

    /** Validates the fresh on-device GPS sample, never substitutes teacher coordinates.
     * Source and mock status must be obtained from Android Location by the future permission-gated adapter.
     * The local accuracy threshold only rejects poor fixes; acceptance/range remains the school's decision.
     */
    static Input gps(Readiness gate,Source source,boolean mock,String provider,
                     double latitude,double longitude,double accuracyMeters,
                     long capturedElapsedMs,long nowElapsedMs){
        if(gate==null||!gate.mayOpenInput()||gate.type!=AttendanceApi.Type.RADAR)return Input.BLOCKED;
        if(source!=Source.FRESH_DEVICE_GPS||!"gps".equals(provider))return Input.WRONG_SOURCE;
        if(mock)return Input.MOCK_LOCATION;
        if(capturedElapsedMs<0||nowElapsedMs<capturedElapsedMs||nowElapsedMs-capturedElapsedMs>MAX_LOCATION_AGE_MS)
            return Input.STALE_LOCATION;
        if(!Double.isFinite(latitude)||latitude < -90||latitude > 90||
                !Double.isFinite(longitude)||longitude < -180||longitude > 180||
                !Double.isFinite(accuracyMeters)||accuracyMeters<=0)return Input.INVALID_INPUT;
        if(accuracyMeters>MAX_LOCAL_ACCURACY_METERS)return Input.LOW_ACCURACY;
        return Input.ACCEPTABLE_LOCAL_INPUT;
    }

    /** Local candidate recognition only. Unknown URI or conflicting IDs are rejected.
     * No QR code is a proof of attendance and a screenshot/copied code is not a live camera capture.
     */
    static Input qr(Readiness gate,Source source,String raw){
        if(gate==null||!gate.mayOpenInput()||gate.type!=AttendanceApi.Type.QR)return Input.BLOCKED;
        if(source!=Source.LIVE_CAMERA)return Input.WRONG_SOURCE;
        try{
            QrIds parsed=parseSchoolQr(raw);
            return parsed!=null&&parsed.eventId==gate.eventId&&(parsed.courseId==0||parsed.courseId==gate.courseId)
                    ?Input.ACCEPTABLE_LOCAL_INPUT:Input.INVALID_INPUT;
        }catch(RuntimeException invalid){return Input.INVALID_INPUT;}
    }

    private static final class QrIds {
        final long eventId,courseId;
        String token;
        QrIds(long eventId,long courseId){this.eventId=eventId;this.courseId=courseId;}
        @Override public String toString(){return "QrIds[redacted]";}
    }
    private static long readPositive(String raw,int radix){
        if(raw==null)return 0;
        String pattern=radix==36?"[0-9A-Za-z]{1,13}":"[0-9]{1,16}";
        if(!raw.matches(pattern))throw new IllegalArgumentException();
        long val=Long.parseLong(raw,radix);
        if(val<=0)throw new IllegalArgumentException();
        return val;
    }
    private static String single(Map<String,String> values,String... aliases){
        String result=null;
        for(String alias:aliases)if(values.containsKey(alias)){
            if(result!=null)throw new IllegalArgumentException();
            result=values.get(alias);
            if(result==null||result.isBlank())throw new IllegalArgumentException();
        }
        return result;
    }
    private static boolean tokenPresent(String value){
        return value!=null&&!value.isBlank()&&value.length()<=4096&&value.indexOf('\r')<0&&value.indexOf('\n')<0&&value.indexOf('\0')<0;
    }
    private static String decodeField(String value){
        try{return URLDecoder.decode(value,"UTF-8");}
        catch(java.io.UnsupportedEncodingException impossible){throw new IllegalStateException(impossible);}
    }
    private static Map<String,String> queryPairs(String raw){
        if(raw==null||raw.isEmpty())throw new IllegalArgumentException();
        Map<String,String> map=new HashMap<>();
        for(String pair:raw.split("&",-1)){
            int at=pair.indexOf('=');
            if(at<=0)throw new IllegalArgumentException();
            String key=decodeField(pair.substring(0,at));
            String value=decodeField(pair.substring(at+1));
            if(map.put(key,value)!=null)throw new IllegalArgumentException();
        }
        return map;
    }
    private static QrIds direct(Map<String,String> values,int radix){
        String code=single(values,"data","qr_token","3");
        String event=single(values,"rollcallId","rollcall_id","4");
        String course=single(values,"courseId","course_id","0");
        if(!tokenPresent(code)||event==null)return null;
        QrIds ids=new QrIds(readPositive(event,radix),course==null?0:readPositive(course,radix));
        ids.token=code;return ids;
    }

    // Only an HTTPS QR URI at the school's own origin is recognized as a school candidate.
    // Unwrapped raw data and non-school links are intentionally not accepted.
    static boolean matchesSchoolLink(AttendanceApi.Event event,String raw){
        if(event==null||event.expired()||event.type()!=AttendanceApi.Type.QR||event.courseId()<=0
                ||event.state()==AttendanceApi.State.CONFIRMED||raw==null||!raw.equals(raw.trim()))return false;
        try{
            QrIds ids=parseSchoolQr(raw);
            return ids!=null&&ids.eventId==event.id()&&(ids.courseId==0||ids.courseId==event.courseId());
        }catch(RuntimeException invalid){return false;}
    }
    static String scannedData(Readiness gate,String link){
        if(!gate.hasWriteTransport()||qr(gate,Source.LIVE_CAMERA,link)!=Input.ACCEPTABLE_LOCAL_INPUT)
            throw new SecurityException();
        return parseSchoolQr(link).token;
    }
    private static QrIds parseSchoolQr(String raw){
        if(raw==null||raw.length()>8192)return null;
        URI uri=URI.create(raw.trim());
        if(!"https".equals(uri.getScheme())||!"1906.usst.edu.cn".equals(uri.getHost())||uri.getPort()!=-1||
                uri.getRawUserInfo()!=null||uri.getRawFragment()!=null||
                !("/j".equals(uri.getRawPath())||"/scanner-jumper".equals(uri.getRawPath())))return null;
        Map<String,String> q=queryPairs(uri.getRawQuery());
        String compact=single(q,"p","_p");
        if(compact==null){
            if(!Set.of("rollcallId","rollcall_id","data","qr_token","courseId","course_id").containsAll(q.keySet()))return null;
            return direct(q,10);
        }
        if(q.size()!=1||compact.length()>4096)return null;
        if(compact.charAt(0)==16||compact.charAt(0)==26)compact=compact.substring(1);
        // Known compact source format: event ID, course ID, opaque data; never return token.
        Map<String,String> fields=new HashMap<>();
        for(String part:compact.split("!",-1)){
            int at=part.indexOf('~');
            if(at<=0)throw new IllegalArgumentException();
            String key=part.substring(0,at),value=part.substring(at+1);
            if(!Set.of("0","1","2","3","4").contains(key)||fields.put(key,value)!=null)
                throw new IllegalArgumentException();
        }
        return direct(fields,36);
    }

    /** A local input or HTTP success alone can never mark attendance confirmed.
     * An independent authenticated school read must match both this user's own identity and this event.
     */
    static Completion completion(Readiness gate,boolean userConfirmed,boolean actualWriteAttempted,
                                 boolean sameSession,long verifiedUid,long verifiedEventId,AttendanceApi.State persistedState){
        if(gate==null||!gate.mayOpenInput()||!gate.hasWriteTransport()||!userConfirmed||!actualWriteAttempted)
            return Completion.NOT_SUBMITTED;
        if(!sameSession||verifiedUid!=gate.userId||verifiedEventId!=gate.eventId||persistedState==null||persistedState==AttendanceApi.State.UNKNOWN)
            return Completion.AWAITING_SCHOOL_VERIFICATION;
        return persistedState==AttendanceApi.State.CONFIRMED?Completion.OFFICIALLY_CONFIRMED:Completion.NOT_CONFIRMED;
    }
}
