package org.unione.app;
import static org.unione.app.AttendanceNativePolicy.*;
final class CasAttendancePolicyTest {
    static int checks;
    static void check(boolean x){if(!x)throw new AssertionError("case "+checks);checks++;}
    static AttendanceApi.Event event(AttendanceApi.Type type,AttendanceApi.State state,boolean ended){return new AttendanceApi.Event(11,22,"fixture",type,ended,state);}
    public static void main(String[] args){
        for(var type:AttendanceApi.Type.values()){
            var ready=casReadiness(event(type,AttendanceApi.State.NOT_CONFIRMED,false),42,42,1000,2000,true,true);
            check(ready.hasWriteTransport()==(type!=AttendanceApi.Type.OTHER));
            var noDevice=casReadiness(event(type,AttendanceApi.State.NOT_CONFIRMED,false),42,42,1000,2000,true,false);
            check(noDevice.hasWriteTransport()==(type==AttendanceApi.Type.SELF));
        }
        var number=event(AttendanceApi.Type.NUMBER,AttendanceApi.State.NOT_CONFIRMED,false);
        check(!casReadiness(number,42,43,1000,2000,true,true).mayOpenInput());
        check(!casReadiness(number,42,42,1000,2000,false,true).mayOpenInput());
        check(!casReadiness(number,42,42,1000,31001,true,true).mayOpenInput());
        check(!casReadiness(number,42,42,2000,1000,true,true).mayOpenInput());
        check(!casReadiness(number,0,0,1000,2000,true,true).mayOpenInput());
        check(!casReadiness(event(AttendanceApi.Type.NUMBER,AttendanceApi.State.UNKNOWN,false),42,42,1000,2000,true,true).mayOpenInput());
        check(!casReadiness(event(AttendanceApi.Type.NUMBER,AttendanceApi.State.CONFIRMED,false),42,42,1000,2000,true,true).mayOpenInput());
        check(!casReadiness(event(AttendanceApi.Type.NUMBER,AttendanceApi.State.NOT_CONFIRMED,true),42,42,1000,2000,true,true).mayOpenInput());
        var gate=casReadiness(number,42,42,1000,2000,true,true);
        check(digit(gate,Source.USER_TYPED,"1234")==Input.ACCEPTABLE_LOCAL_INPUT);
        check(digit(gate,Source.OTHER,"1234")==Input.WRONG_SOURCE);
        check(digit(gate,Source.USER_TYPED,"00000")==Input.INVALID_INPUT);
        check(completion(gate,true,true,true,42,11,AttendanceApi.State.CONFIRMED)==Completion.OFFICIALLY_CONFIRMED);
        check(completion(gate,true,true,true,43,11,AttendanceApi.State.CONFIRMED)==Completion.AWAITING_SCHOOL_VERIFICATION);
        check(CasInstallationIdentity.valid(java.util.UUID.randomUUID().toString()));
        check(!CasInstallationIdentity.valid(null));
        check(!CasInstallationIdentity.valid("foreign-client"));
        System.out.println("CasAttendancePolicy: "+checks+" checks passed");
    }
}