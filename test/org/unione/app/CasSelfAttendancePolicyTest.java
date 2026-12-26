package org.unione.app;
final class CasSelfAttendancePolicyTest {
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError("case "+checks);checks++;}
    public static void main(String[] args){
        var active=new AttendanceApi.Event(11,22,"fixture",AttendanceApi.Type.SELF,false,AttendanceApi.State.NOT_CONFIRMED);
        check(CasSelfAttendancePolicy.maySubmit(active,1,1,100,200,true));
        check(!CasSelfAttendancePolicy.maySubmit(active,1,2,100,200,true));
        check(!CasSelfAttendancePolicy.maySubmit(active,0,0,100,200,true));
        check(!CasSelfAttendancePolicy.maySubmit(active,1,1,100,200,false));
        check(!CasSelfAttendancePolicy.maySubmit(active,1,1,100,30101,true));
        check(!CasSelfAttendancePolicy.maySubmit(active,1,1,200,100,true));
        check(!CasSelfAttendancePolicy.maySubmit(null,1,1,100,200,true));
        for(var type:AttendanceApi.Type.values())if(type!=AttendanceApi.Type.SELF)
            check(!CasSelfAttendancePolicy.maySubmit(new AttendanceApi.Event(11,22,"fixture",type,false,AttendanceApi.State.NOT_CONFIRMED),1,1,100,200,true));
        for(var state:AttendanceApi.State.values())if(state!=AttendanceApi.State.NOT_CONFIRMED)
            check(!CasSelfAttendancePolicy.maySubmit(new AttendanceApi.Event(11,22,"fixture",AttendanceApi.Type.SELF,false,state),1,1,100,200,true));
        check(!CasSelfAttendancePolicy.maySubmit(new AttendanceApi.Event(11,22,"fixture",AttendanceApi.Type.SELF,true,AttendanceApi.State.NOT_CONFIRMED),1,1,100,200,true));
        System.out.println("CasSelfAttendancePolicy: "+checks+" checks passed");
    }
}