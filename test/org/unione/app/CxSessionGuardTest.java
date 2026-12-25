package org.unione.app;

public final class CxSessionGuardTest {
    static int count;
    static void ok(boolean b,String why){count++;if(!b)throw new AssertionError(why);}
    public static void main(String[] args){
        String original="UID=123; _uid=123; fid=99; sid=volatileA; route=one";
        ok(CxSessionGuard.sameAccount(original,"route=one; fid=99; _uid=123; sid=volatileA; UID=123"),"cookie header order benign");
        ok(CxSessionGuard.sameAccount(original,"_uid=123; fid=99; sid=volatileB; route=two"),"reference same UID with cookie rotation");
        ok(!CxSessionGuard.sameAccount(original,"UID=999; fid=99; sid=volatileB"),"different UID denied");
        ok(!CxSessionGuard.sameAccount(original,"UID=123; _uid=999; fid=99; sid=volatileB"),"conflicting UID aliases denied");
        ok(!CxSessionGuard.sameAccount(original,"fid=99; sid=volatileB"),"missing UID with changed cookie denied");
        ok(!CxSessionGuard.sameAccount(original,"UID=123; fid=11; sid=volatileB"),"changed school denied");
        ok(!CxSessionGuard.sameAccount(original,"UID=123; sid=volatileB"),"missing school denied");
        ok(CxSessionGuard.sameAccount("sid=only; a=b","a=b; sid=only"),"no UID only exact normalized cookie");
        ok(!CxSessionGuard.sameAccount("sid=one","sid=two"),"no UID cannot relax changed session");
        ok(CxSessionGuard.capture("UID=123; UID=555")==null,"conflicting duplicates refused");
        ok(CxSessionGuard.capture("UID=abc; sid=x")==null,"unverified UID refused");
        ok(CxSessionGuard.capture("UID=123\r\nbad") == null,"header injection refused");
        CxSessionGuard.Snapshot snap=CxSessionGuard.capture(original);
        ok(CxSessionGuard.destinationAllowed(snap,"UID=123; fid=99; hostCookie=local"),"own destination cookie");
        ok(CxSessionGuard.destinationAllowed(snap,"hostCookie=local"),"host-specific cookie without explicit identity remains scoped by source guard");
        ok(!CxSessionGuard.destinationAllowed(snap,"UID=999; hostCookie=local"),"explicit different destination UID denied");
        ok(!CxSessionGuard.destinationAllowed(snap,"UID=123; fid=11"),"explicit different destination school denied");
        System.out.println(count+" Chaoxing scoped session assertions passed");
    }
}
