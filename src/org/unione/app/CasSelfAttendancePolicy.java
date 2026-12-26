package org.unione.app;

/** Only a real active, unconfirmed SELF event of the same authenticated student can be submitted. */
final class CasSelfAttendancePolicy {
    private CasSelfAttendancePolicy() {}
    static boolean maySubmit(AttendanceApi.Event event,long expectedUser,long observedUser,long observedAt,long now,boolean sameSession){
        return sameSession&&expectedUser>0&&expectedUser==observedUser&&event!=null
                &&event.id()>0&&event.courseId()>0&&event.type()==AttendanceApi.Type.SELF
                &&!event.expired()&&event.state()==AttendanceApi.State.NOT_CONFIRMED
                &&observedAt>=0&&now>=observedAt&&now-observedAt<=30000;
    }
}