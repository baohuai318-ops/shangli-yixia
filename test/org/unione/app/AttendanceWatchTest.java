package org.unione.app;

import java.util.*;

public final class AttendanceWatchTest {
    private static int count;
    private static void check(boolean value){count++;if(!value)throw new AssertionError("check "+count);}
    private static AttendanceApi.Event e(long id,boolean expired,AttendanceApi.State state){
        return new AttendanceApi.Event(id,20L,"Test",AttendanceApi.Type.QR,expired,state);
    }
    private static AttendanceApi.Snapshot s(long uid,AttendanceApi.Event...events){
        return new AttendanceApi.Snapshot(uid,List.of(events));
    }
    public static void main(String[] args){
        var pending=e(1,false,AttendanceApi.State.UNKNOWN);
        var fresh=e(2,false,AttendanceApi.State.NOT_CONFIRMED);
        var verified=e(3,false,AttendanceApi.State.CONFIRMED);
        var expired=e(4,true,AttendanceApi.State.UNKNOWN);
        var watch=new AttendanceWatch(100,"T",s(42,pending));
        check(watch.canCheck(100));
        check(watch.accept(110,"T",s(42,pending)).newActivities()==0);
        check(watch.accept(120,"T",s(42,pending,fresh,verified,expired)).newActivities()==1);
        check(watch.accept(130,"T",s(42,pending,fresh)).newActivities()==0);
        check(watch.accept(140,"T",s(42)).newActivities()==0);
        check(watch.accept(150,"T",s(42,pending,fresh)).newActivities()==0);
        check(watch.accept(160,"T",s(43,e(5,false,AttendanceApi.State.UNKNOWN))).stop());
        check(watch.accept(170,"NEW",s(42)).stop());
        check(watch.accept(100+AttendanceWatch.DURATION_MS,"T",s(42)).stop());
        check(!watch.canCheck(100+AttendanceWatch.DURATION_MS));
        var first=new AttendanceWatch(100,"T",null);
        check(first.accept(120,"T",s(7,pending)).newActivities()==1);
        check(first.accept(130,"T",s(8,fresh)).stop());
        var cap=new AttendanceWatch(100,"T",null);
        for(int i=0;i<10;i++)check(!cap.accept(100+i,"T",s(7)).stop());
        check(cap.accept(120,"T",s(7)).stop());
        check(!cap.canCheck(121));

        for(var category:AttendanceApi.Category.values()){
            var error=new AttendanceApi.ReadFailure(AttendanceApi.Stage.SESSION,category,0);
            var action=AttendanceWatch.onFailure(error);
            check(action==(category==AttendanceApi.Category.CHANGED?AttendanceWatch.FailureAction.STOP:
                    category==AttendanceApi.Category.LOGIN||category==AttendanceApi.Category.DENIED?
                    AttendanceWatch.FailureAction.WAIT_FOR_LOGIN:AttendanceWatch.FailureAction.RETRY));
        }
        check(AttendanceWatch.onFailure(new java.io.IOException())==AttendanceWatch.FailureAction.RETRY);
        check(AttendanceWatch.onFailure(new AttendanceApi.LoginRequired())==AttendanceWatch.FailureAction.WAIT_FOR_LOGIN);
        // A failed read does not reset the observation window or discard its baseline.
        var retry=new AttendanceWatch(100,"T",s(42,pending));
        check(AttendanceWatch.onFailure(new java.io.IOException())==AttendanceWatch.FailureAction.RETRY);
        check(retry.canCheck(100+AttendanceWatch.PERIOD_MS));
        check(retry.accept(100+AttendanceWatch.PERIOD_MS,"T",s(42,pending,fresh)).newActivities()==1);
        check(retry.accept(100+AttendanceWatch.PERIOD_MS*2,"T",s(42,pending,fresh)).newActivities()==0);
        check(!retry.canCheck(100+AttendanceWatch.DURATION_MS));
        System.out.println("AttendanceWatch: "+count+" checks passed");
    }
}
