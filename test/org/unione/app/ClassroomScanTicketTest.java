package org.unione.app;
final class ClassroomScanTicketTest {
    private static int count;
    private static void check(boolean b){if(!b)throw new AssertionError("case "+count);count++;}
    public static void main(String[] args){
        var t=new ClassroomScanTicket();
        check(!t.open(1,2,3,1000));
        t.issue(1,2,3,1000);check(!t.open(1,2,4,1001));
        t.issue(1,2,3,1000);check(!t.open(1,2,3,31_001));
        t.issue(1,2,3,1000);check(t.open(1,2,3,2000));check(!t.open(1,2,3,2001));
        t.issue(1,2,3,1000);check(t.open(1,2,3,2000));
        check(!t.record(2,2,3,"fixture",2001));
        t.issue(1,2,3,1000);check(t.open(1,2,3,2000));
        check(!t.record(1,2,3,"fixture",122_001));
        t.issue(1,2,3,1000);check(t.open(1,2,3,2000));check(t.record(1,2,3,"fixture",2001));
        check(t.take(1,2,3,2002).equals("fixture"));check(t.take(1,2,3,2003)==null);
        t.issue(1,2,3,1000);check(t.open(1,2,3,2000));check(t.record(1,2,3,"fixture",2001));check(t.take(1,2,3,17_002)==null);
        t.issue(1,2,3,1000);check(t.open(1,2,3,2000));check(t.record(1,2,3,"fixture",2001));check(t.take(1,3,3,2002)==null);
        t.issue(1,2,3,1000);check(t.open(1,2,3,2000));check(t.record(1,2,3,"fixture",2001));t.expire(17_001);check(t.take(1,2,3,17_001)==null);
        System.out.println("ClassroomScanTicket: "+count+" checks passed");
    }
}
