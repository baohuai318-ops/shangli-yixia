package org.unione.app;
public final class ScheduleSyncNoticeTest {
    public static void main(String[] args){
        assert ScheduleSyncNotice.suppress("schedule",true,"partial");
        assert ScheduleSyncNotice.suppress("schedule@2025-2026-1",true,"partial");
        assert !ScheduleSyncNotice.suppress("schedule",false,"partial");
        assert !ScheduleSyncNotice.suppress("schedule",true,"timeout");
        assert !ScheduleSyncNotice.suppress("schedule",false,"network");
        assert !ScheduleSyncNotice.suppress("schedule",false,"cache");
        assert !ScheduleSyncNotice.suppress("plan",true,"partial");
        assert !ScheduleSyncNotice.suppress("grades",true,"partial");
        System.out.println("ScheduleSyncNotice: 8 presentation checks passed");
    }
}
