package org.unione.app;

import java.time.Instant;
import java.util.List;
import static org.unione.app.SyncState.*;

public class SyncStateTest {
    private static final Instant FIRST = Instant.parse("2026-12-23T00:00:00Z");
    private static final Instant SECOND = FIRST.plusSeconds(60);

    public static void main(String[] args) {
        check(classify("To be Submitted")==Submission.NOT_SUBMITTED,"real CX English state");
        check(classify("To be marked")==Submission.SUBMITTED&&classify("Completed")==Submission.SUBMITTED,"real English completed statuses");
        check(classify("Not submitted")==Submission.NOT_SUBMITTED&&classify("unknown submitted maybe")==Submission.UNKNOWN,"exact status classification");
        SyncState state = new SyncState();
        Item first = item("1", "第一次作业", Submission.UNKNOWN);
        Item updated = item("1", "第一次作业", Submission.SUBMITTED);
        Item second = item("2", "第二次作业", Submission.NOT_SUBMITTED);
        state.update(Source.CHAOXING, new Result(Outcome.COMPLETE, List.of(first, second), false, ""), FIRST);
        state.update(Source.USST, new Result(Outcome.COMPLETE, List.of(first), false, ""), FIRST);

        state.update(Source.CHAOXING, new Result(Outcome.PARTIAL, List.of(updated), false, "课程读取失败"), SECOND);
        check(state.get(Source.CHAOXING).items().equals(List.of(updated, second)), "partial must retain missing items");
        check(state.get(Source.CHAOXING).lastComplete().equals(FIRST), "partial must retain last complete time");
        check(state.get(Source.USST).items().equals(List.of(first)), "sources must be isolated");

        for (Outcome outcome : List.of(Outcome.FAILED, Outcome.SIGN_IN_REQUIRED)) {
            state.update(Source.CHAOXING, new Result(outcome, List.of(), false, ""), SECOND);
            check(state.get(Source.CHAOXING).items().size() == 2, "failure must retain cache");
        }
        state.update(Source.CHAOXING, new Result(Outcome.COMPLETE, List.of(), false, ""), SECOND);
        check(state.get(Source.CHAOXING).outcome() == Outcome.FAILED, "unconfirmed empty must fail");
        check(state.get(Source.CHAOXING).items().size() == 2, "unconfirmed empty must retain cache");
        state.update(Source.CHAOXING, new Result(Outcome.COMPLETE, List.of(), true, ""), SECOND);
        check(state.get(Source.CHAOXING).items().isEmpty(), "confirmed empty must replace cache");
        check(state.get(Source.CHAOXING).lastComplete().equals(SECOND), "complete time must update");
        state.clear(Source.CHAOXING);
        check(state.get(Source.CHAOXING).outcome() == null, "clear must reset the source");
        check(state.get(Source.USST).items().size() == 1, "clear must retain the other source");
        String a="https://1906.usst.edu.cn/course/1/homework",b="https://1906.usst.edu.cn/course/2/homework";
        Item taskA=new Item("1/work/A","A","A",SECOND,"NOT",Submission.NOT_SUBMITTED,a,false);
        Item changedA=new Item("1/work/A","A","A",SECOND,"OK",Submission.SUBMITTED,a,false);
        Item taskB=new Item("2/work/B","B","B",SECOND,"NOT",Submission.NOT_SUBMITTED,b,false);
        Item noticeA=new Item("course-announcements/notice/a","News","A",null,"",Submission.UNKNOWN,"https://1906.usst.edu.cn/bulletin-list/?type=course",true);
        Item noticeB=new Item("platform-announcements/notice/b","News","B",null,"",Submission.UNKNOWN,"https://1906.usst.edu.cn/bulletin-list/?type=org",true);
        state.update(Source.USST,new Result(Outcome.COMPLETE,List.of(taskA,taskB,noticeA,noticeB),false,""),FIRST);
        state.mergeCourseWork(Source.USST,a,List.of(changedA),true);
        check(state.get(Source.USST).items().containsAll(List.of(changedA,taskB,noticeA,noticeB)),"course refresh preserves unrelated course and notices");
        state.mergeCourseWork(Source.USST,b,List.of(),false);
        check(state.get(Source.USST).items().contains(taskB),"partial empty cannot remove old work");
        state.mergeNotices(Source.USST,"course-announcements",List.of(),true);
        check(!state.get(Source.USST).items().contains(noticeA)&&state.get(Source.USST).items().containsAll(List.of(changedA,taskB,noticeB)),"notice refresh only replaces its proven category");
        check(state.updateOne(Source.USST,taskB.id(),"OK",Submission.SUBMITTED),"single update matches exact identity");
        check(state.get(Source.USST).items().stream().filter(x->x.id().equals(taskB.id())).findFirst().orElseThrow().submission()==Submission.SUBMITTED,"single update status");
        state.updateWork(Source.USST,new Result(Outcome.COMPLETE,List.of(changedA),false,""),SECOND);
        check(state.get(Source.USST).items().contains(noticeB)&&state.get(Source.USST).items().contains(changedA),"work-only complete preserves notices");
        Item exact=new Item("c/work/10","课程","任务",SECOND,"未交",Submission.NOT_SUBMITTED,"https://mooc1.chaoxing.com/mooc2-ans/mycourse/stu",false,"2026-2027-1","",false,false);
        Item noDate=new Item(exact.id(),exact.course(),exact.title(),null,"待批阅",Submission.SUBMITTED,exact.officialUrl(),false,exact.term(),"",false,false);
        Item retained=SyncState.preserveDeadline(List.of(exact),List.of(noDate)).get(0);check(retained.deadline().equals(SECOND)&&retained.deadlineRetained()&&retained.submission()==Submission.SUBMITTED,"missing date retains prior same task with stale flag and current status");
        Item near=new Item(exact.id(),exact.course(),exact.title(),SECOND.plusSeconds(60),"未交",Submission.NOT_SUBMITTED,exact.officialUrl(),false,exact.term(),"",true,false);
        Item verified=SyncState.preserveDeadline(List.of(exact),List.of(near)).get(0);check(verified.deadline().equals(SECOND)&&!verified.deadlineEstimated(),"rounded date agrees with prior exact deadline");
        Item changed=new Item(exact.id(),exact.course(),exact.title(),SECOND.plusSeconds(600),"未交",Submission.NOT_SUBMITTED,exact.officialUrl(),false,exact.term(),"",true,false);
        check(SyncState.preserveDeadline(List.of(exact),List.of(changed)).get(0).deadlineEstimated(),"changed estimated dates remain labeled");
        Item other=new Item(exact.id(),exact.course(),exact.title(),null,"未交",Submission.NOT_SUBMITTED,exact.officialUrl(),false,"2025-2026-1","",false,false);
        check(SyncState.preserveDeadline(List.of(exact),List.of(other)).get(0).deadline()==null,"no cross-term deadline reuse");
        Item partial=new Item(exact.id(),exact.course(),exact.title(),null,"未交",Submission.NOT_SUBMITTED,exact.officialUrl(),false,exact.term(),"",false,false,true);
        check(SyncState.preserveDeadline(List.of(exact),List.of(partial)).get(0).readOnly(),"global-only update stays read-only even when date retained");
        check(!SyncState.preserveDeadline(List.of(partial),List.of(exact)).get(0).readOnly(),"complete official course list restores detail eligibility");
        System.out.println("SyncState: all scenarios passed");
    }

    private static Item item(String id, String title, Submission submission) {
        return new Item(id, "课程", title, null, null, submission, null, false);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
