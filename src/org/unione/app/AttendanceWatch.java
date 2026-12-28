package org.unione.app;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Visible-page, opt-in, bounded observation only. No account/session state survives the window. */
final class AttendanceWatch {
    static final long PERIOD_MS=30_000, DURATION_MS=5*60_000;
    private static final int MAX_CHECKS=11;
    record Result(int newActivities,boolean stop) {}
    enum FailureAction { RETRY, WAIT_FOR_LOGIN, STOP }
    static FailureAction onFailure(Exception error){
        if(error instanceof AttendanceApi.ReadFailure failure){
            return switch(failure.category){
                case CHANGED -> FailureAction.STOP;
                case LOGIN, DENIED -> FailureAction.WAIT_FOR_LOGIN;
                default -> FailureAction.RETRY;
            };
        }
        return FailureAction.RETRY;
    }
    private final Set<Long> seen=new HashSet<>();
    private final String term;
    private long user;
    private int checks;
    final long until;
    AttendanceWatch(long now,String term,AttendanceApi.Snapshot baseline){
        this.term=term;this.until=now+DURATION_MS;
        if(baseline!=null){user=baseline.userId();observe(baseline.events(),false);}
    }
    boolean canCheck(long now){return now<until&&checks<MAX_CHECKS;}
    Result accept(long now,String currentTerm,AttendanceApi.Snapshot snapshot){
        if(!canCheck(now)||snapshot==null||snapshot.userId()<=0||!term.equals(currentTerm)
                ||user!=0&&user!=snapshot.userId())return new Result(0,true);
        user=snapshot.userId();checks++;
        return new Result(observe(snapshot.events(),true),checks>=MAX_CHECKS);
    }
    private int observe(List<AttendanceApi.Event> events,boolean detect){
        int found=0;
        for(AttendanceApi.Event event:events){
            boolean added=seen.add(event.id());
            if(detect&&added&&!event.expired()&&event.state()!=AttendanceApi.State.CONFIRMED)found++;
        }
        return found;
    }
}
