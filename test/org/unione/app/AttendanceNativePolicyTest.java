package org.unione.app;

import static org.unione.app.AttendanceNativePolicy.*;

public final class AttendanceNativePolicyTest {
    private static int checks;
    private static void assertThat(boolean result){checks++;if(!result)throw new AssertionError("check "+checks);}
    private static AttendanceApi.Event event(AttendanceApi.Type type){
        return new AttendanceApi.Event(81,12,"fixture",type,false,AttendanceApi.State.NOT_CONFIRMED);
    }
    // Test fixture only. No production code creates a write authorization.
    private static AuthorizationEvidence proof(AttendanceApi.Type type){
        return new AuthorizationEvidence(true,true,true,42,81,type,10_000);
    }
    private static Readiness testGate(AttendanceApi.Type type){
        return readiness(event(type),42,990,1000,true,proof(type));
    }
    public static void main(String[] args){
        var number=event(AttendanceApi.Type.NUMBER);
        var noProof=readiness(number,42,990,1000,true,null);
        assertThat(noProof.block()==Block.UNAVAILABLE);
        assertThat(!noProof.mayOpenInput()&&!noProof.hasWriteTransport());
        assertThat(digit(noProof,Source.USER_TYPED,"1234")==Input.BLOCKED);
        assertThat(gps(noProof,Source.FRESH_DEVICE_GPS,false,"gps",31.0,121.0,10,990,1000)==Input.BLOCKED);
        assertThat(qr(noProof,Source.LIVE_CAMERA,"fixture")==Input.BLOCKED);
        assertThat(self(noProof,Source.USER_CONFIRMED,true)==Input.BLOCKED);
        assertThat(readiness(number,0,990,1000,true,proof(number.type())).block()==Block.UNKNOWN_IDENTITY);
        assertThat(readiness(number,43,990,1000,true,proof(number.type())).block()==Block.CHANGED_SESSION);
        assertThat(readiness(number,42,990,1000,false,proof(number.type())).block()==Block.CHANGED_SESSION);
        assertThat(readiness(number,42,2000,1000,true,proof(number.type())).block()==Block.STALE_EVENT);
        assertThat(readiness(number,42,0,31_000,true,proof(number.type())).block()==Block.STALE_EVENT);
        assertThat(readiness(number,42,990,1000,true,new AuthorizationEvidence(false,true,true,42,81,number.type(),10000)).block()==Block.UNAVAILABLE);
        assertThat(readiness(number,42,990,1000,true,new AuthorizationEvidence(true,false,true,42,81,number.type(),10000)).block()==Block.UNAVAILABLE);
        assertThat(readiness(number,42,990,1000,true,new AuthorizationEvidence(true,true,false,42,81,number.type(),10000)).block()==Block.MISSING_DEVICE_BINDING);
        assertThat(readiness(number,42,990,1000,true,new AuthorizationEvidence(true,true,true,42,82,number.type(),10000)).block()==Block.WRONG_ACTIVITY);
        assertThat(readiness(number,42,990,1000,true,proof(AttendanceApi.Type.QR)).block()==Block.WRONG_ACTIVITY);
        assertThat(readiness(number,42,990,1000,true,new AuthorizationEvidence(true,true,true,42,81,number.type(),1000)).block()==Block.EXPIRED_AUTHORIZATION);
        assertThat(readiness(new AttendanceApi.Event(81,12,"fixture",number.type(),true,AttendanceApi.State.UNKNOWN),42,990,1000,true,proof(number.type())).block()==Block.INACTIVE);
        assertThat(readiness(new AttendanceApi.Event(81,12,"fixture",number.type(),false,AttendanceApi.State.CONFIRMED),42,990,1000,true,proof(number.type())).block()==Block.INACTIVE);
        assertThat(readiness(new AttendanceApi.Event(81,12,"fixture",number.type(),false,AttendanceApi.State.UNKNOWN),42,990,1000,true,proof(number.type())).block()==Block.UNKNOWN_IDENTITY);
        var gate=testGate(AttendanceApi.Type.NUMBER);
        assertThat(gate.mayOpenInput()&&!gate.hasWriteTransport());
        assertThat(digit(gate,Source.USER_TYPED,"0012")==Input.ACCEPTABLE_LOCAL_INPUT);
        assertThat(digit(gate,Source.USER_TYPED,"１２３４")==Input.INVALID_INPUT);
        assertThat(digit(gate,Source.USER_TYPED,"12345")==Input.INVALID_INPUT);
        assertThat(digit(gate,Source.USER_TYPED,"123")==Input.INVALID_INPUT);
        assertThat(digit(gate,Source.USER_TYPED," 1234")==Input.INVALID_INPUT);
        assertThat(digit(gate,Source.OTHER,"1234")==Input.WRONG_SOURCE);
        assertThat(!gate.toString().contains("42")&&!proof(number.type()).toString().contains("42"));

        var selfGate=testGate(AttendanceApi.Type.SELF);
        assertThat(self(selfGate,Source.USER_CONFIRMED,true)==Input.ACCEPTABLE_LOCAL_INPUT);
        assertThat(self(selfGate,Source.USER_CONFIRMED,false)==Input.INVALID_INPUT);
        assertThat(self(selfGate,Source.OTHER,true)==Input.WRONG_SOURCE);
        assertThat(self(gate,Source.USER_CONFIRMED,true)==Input.BLOCKED);

        var qrGate=testGate(AttendanceApi.Type.QR);
        String valid="https://1906.usst.edu.cn/j?rollcall_id=81&course_id=12&data=fixture";
        assertThat(qr(qrGate,Source.LIVE_CAMERA,valid)==Input.ACCEPTABLE_LOCAL_INPUT);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,"https://1906.usst.edu.cn/scanner-jumper?p=4~29%213~fixture%210~c")==Input.ACCEPTABLE_LOCAL_INPUT);
        assertThat(qr(qrGate,Source.OTHER,valid)==Input.WRONG_SOURCE);
        assertThat(qr(qrGate,Source.USER_TYPED,valid)==Input.WRONG_SOURCE);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,valid.replace("81","82"))==Input.INVALID_INPUT);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,valid.replace("course_id=12","course_id=13"))==Input.INVALID_INPUT);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,valid.replace("1906.usst.edu.cn","1906.usst.edu.cn.other.example"))==Input.INVALID_INPUT);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,valid.replace("https:","http:"))==Input.INVALID_INPUT);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,valid+"&rollcallId=81")==Input.INVALID_INPUT);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,valid+"&data=fixture")==Input.INVALID_INPUT);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,valid+"&unknown=1")==Input.INVALID_INPUT);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,valid.replace("fixture","%0A"))==Input.INVALID_INPUT);
        assertThat(qr(qrGate,Source.LIVE_CAMERA,"4~29!3~fixture!0~c")==Input.INVALID_INPUT);

        var gpsGate=testGate(AttendanceApi.Type.RADAR);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,false,"gps",31.0,121.0,25,990,1000)==Input.ACCEPTABLE_LOCAL_INPUT);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,true,"gps",31.0,121.0,25,990,1000)==Input.MOCK_LOCATION);
        assertThat(gps(gpsGate,Source.OTHER,false,"gps",31.0,121.0,25,990,1000)==Input.WRONG_SOURCE);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,false,"network",31.0,121.0,25,990,1000)==Input.WRONG_SOURCE);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,false,"gps",31.0,121.0,25,0,20_000)==Input.STALE_LOCATION);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,false,"gps",31.0,121.0,25,2000,1000)==Input.STALE_LOCATION);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,false,"gps",Double.NaN,121.0,25,990,1000)==Input.INVALID_INPUT);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,false,"gps",31.0,181.0,25,990,1000)==Input.INVALID_INPUT);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,false,"gps",91.0,121.0,25,990,1000)==Input.INVALID_INPUT);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,false,"gps",31.0,121.0,-1,990,1000)==Input.INVALID_INPUT);
        assertThat(gps(gpsGate,Source.FRESH_DEVICE_GPS,false,"gps",31.0,121.0,120,990,1000)==Input.LOW_ACCURACY);
        // There is intentionally no write transport in the current product.
        assertThat(completion(noProof,true,true,true,42,81,AttendanceApi.State.CONFIRMED)==Completion.NOT_SUBMITTED);
        assertThat(completion(gate,true,true,true,42,81,AttendanceApi.State.CONFIRMED)==Completion.NOT_SUBMITTED);
        assertThat(completion(gpsGate,false,false,true,42,81,AttendanceApi.State.UNKNOWN)==Completion.NOT_SUBMITTED);
        System.out.println("AttendanceNativePolicy: "+checks+" checks passed");
    }
}
