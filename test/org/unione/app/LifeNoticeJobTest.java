package org.unione.app;
import java.time.LocalDate;
import java.util.*;

public final class LifeNoticeJobTest {
    private static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);}
    private static CampusLifeInfo.Notice row(String title,String day){return new CampusLifeInfo.Notice(title,day,"https://zwc.usst.edu.cn/"+title,"","");}
    public static void main(String[] args){
        LocalDate today=LocalDate.of(2026,12,25);
        var old=row("Dining update","2026-12-15");
        var current=row("Study update","2026-12-25");
        var next=row("New meal update","2026-12-25");
        var previousMissing=row("Earlier announcement","2026-12-20");
        var future=row("Future entry","2027-01-08");
        var baseline=LifeNoticeJob.changes(Set.of(),"",List.of(old,current),today);
        check(baseline.fresh().isEmpty(),"first run silent");
        check(baseline.seen().size()==2,"baseline records current rows");
        check(baseline.watermark().equals("2026-12-25"),"start day floor");
        var update=LifeNoticeJob.changes(baseline.seen(),baseline.watermark(),List.of(next,old,current,previousMissing,future),today);
        check(update.fresh().equals(List.of(next)),"only actual new same-day title");
        check(!update.seen().contains("Futureentry"),"future notice ignored");
        check(update.watermark().equals("2026-12-25"),"future cannot poison watermark");
        var changedLink=row("New meal   update","2026-12-25");
        var dup=LifeNoticeJob.changes(update.seen(),update.watermark(),List.of(changedLink),today);
        check(dup.fresh().isEmpty(),"spacing and URL change no duplicate");
        var missing=LifeNoticeJob.changes(update.seen(),update.watermark(),List.of(current),today);
        var returned=LifeNoticeJob.changes(missing.seen(),missing.watermark(),List.of(next,previousMissing),today);
        check(returned.fresh().isEmpty(),"removed then returned headlines not re-pushed");
        var tomorrow=row("New notice","2026-12-26");
        var newDay=LifeNoticeJob.changes(returned.seen(),returned.watermark(),List.of(tomorrow,next),today.plusDays(1));
        check(newDay.fresh().equals(List.of(tomorrow)),"next day publication");
        check(newDay.watermark().equals("2026-12-26"),"watermark advances");
        check(LifeNoticeJob.changes(Set.of(),"",List.of(tomorrow),today.plusDays(1)).fresh().isEmpty(),"re-enabled first run silent");
        System.out.println("11 life notification baseline/dedup/date fixtures passed.");
    }
}