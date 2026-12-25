package org.unione.app;
import java.nio.file.*;
import java.util.*;

public final class CxNativeDraftsTest {
    static void ok(boolean x,String reason){if(!x)throw new AssertionError(reason);}
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory("cx-native-draft-fixture").toFile();
        var a=new CxNativeDrafts.Store(dir);var b=new CxNativeDrafts.Store(dir);
        String scope=a.scope(),key="CHAOXING-"+"a".repeat(64),other="CHAOXING-"+"b".repeat(64);
        String bind=CxNativeDrafts.hash("term","course","class","work"),form=CxNativeDrafts.hash("qid","kind","stem");
        Map<String,String> draft=Map.of("1","TRUE","2","Synthetic free response");
        ok(!scope.isBlank()&&scope.equals(b.scope()),"same current session scope");
        ok(a.save(scope,key,bind,form,draft),"save");
        ok(b.load(scope,key,bind,form).exists(),"cross-instance durable reopen");
        ok(b.load(scope,key,bind,form).values().equals(draft),"exact per-question contents");
        ok(!b.load(scope,other,bind,form).exists(),"distinct work");
        ok(!b.load(scope,key,CxNativeDrafts.hash("other term"),form).exists(),"different course/term/account scope");
        ok(!b.load(scope,key,bind,CxNativeDrafts.hash("new question")).exists(),"edited form");
        ok(a.save(scope,key,bind,form,Map.of()),"clear local sentinel");
        ok(b.load(scope,key,bind,form).exists()&&b.load(scope,key,bind,form).values().isEmpty(),"clear retained across reopen");
        ok(a.save(scope,key,bind,form,draft),"save again");
        ok(a.clearWork(scope,key)&&!b.load(scope,key,bind,form).exists(),"clear exact verified work");
        ok(a.save(scope,key,bind,form,draft)&&a.save(scope,other,bind,form,draft),"multiple work files");
        ok(!a.save(scope,key,bind,form,Map.of("not-question","bad")),"reject wrong question id");
        ok(!a.save(scope,key,bind,form,Map.of("1","x".repeat(50001))),"bounded answer size");
        ok(a.clearWork(scope,key)&&b.load(scope,other,bind,form).exists(),"exact clear not affecting other draft");
        ok(a.clearAll(),"logout clear/rotate");
        String next=b.scope();ok(!scope.equals(next)&&!a.current(scope),"new account scope");
        ok(!a.save(scope,key,bind,form,draft),"old activity cannot rewrite after logout");
        ok(!b.load(next,other,bind,form).exists(),"no cross-account restore");
        ok(!a.clearWork(scope,other),"stale receipt cannot clear new session");
        ok(b.save(next,key,bind,form,draft),"new scope can write own draft");
        ok(!a.load(scope,key,bind,form).exists(),"stale scope cannot read new draft");
        ok(CxNativeDrafts.hash("ab","c").equals(CxNativeDrafts.hash("ab","c"))&&!CxNativeDrafts.hash("ab","c").equals(CxNativeDrafts.hash("a","bc")),"length-prefixed binding hash");
        Files.write(dir.toPath().resolve(key+".draft"),new byte[]{1,2,3});
        ok(!b.load(next,key,bind,form).exists(),"bad file rejected safely");
        ok(b.save(next,key,bind,form,Map.of("2","公式草稿\nsynthetic")),"unicode after corruption");
        ok(b.load(next,key,bind,form).values().get("2").contains("公式草稿"),"unicode retained");
        System.out.println("26 private native draft persistence/scope/corruption assertions passed");
    }
}