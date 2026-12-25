package org.unione.app;
public final class RegistrarOwnerIsolationTest {
 static void ok(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
   String one=RegistrarActivity.ownerFingerprint("1234567890","test-salt");
   String same=RegistrarActivity.ownerFingerprint("1234567890","test-salt");
   String another=RegistrarActivity.ownerFingerprint("1234567891","test-salt");
   ok(one.matches("[a-f0-9]{64}"));ok(RegistrarActivity.sameOwner(one,same));
   ok(!RegistrarActivity.sameOwner(one,another));ok(!RegistrarActivity.sameOwner("",same));
   ok(!RegistrarActivity.sameOwner("", ""));ok(!RegistrarActivity.sameOwner(null,one));
   ok(!one.equals(RegistrarActivity.ownerFingerprint("1234567890","other-install")));
   try{RegistrarActivity.ownerFingerprint("bad","test");throw new AssertionError();}catch(java.io.IOException expected){}
   ok(RegistrarPlanDirect.ownId("<label>\u5b66\u53f7</label><p class='form-control-static'>1234567890</p>").equals("1234567890"));
   try{RegistrarPlanDirect.ownId("<label>\u5b66\u53f7</label><p class='form-control-static'>1234567890</p><label>\u5b66\u53f7</label><p class='form-control-static'>1234567891</p>");throw new AssertionError();}catch(java.io.IOException expected){}
   System.out.println("RegistrarOwnerIsolationTest: 10 checks PASS");
 }
}
