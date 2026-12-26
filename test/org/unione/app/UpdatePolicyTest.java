package org.unione.app;
public final class UpdatePolicyTest {
    public static void main(String[] args){
        String sha="a".repeat(64);
        if(!UpdatePolicy.valid("https://example.org/app.apk",sha,6,7))throw new AssertionError();
        for(String bad:new String[]{"http://example.org/app.apk","https://name:password@example.org/app.apk","https://example.org/app.apk#fragment","file:///tmp/file.apk"})
            if(UpdatePolicy.valid(bad,sha,6,7))throw new AssertionError(bad);
        if(UpdatePolicy.valid("https://example.org/app.apk","",6,7)||UpdatePolicy.valid("https://example.org/app.apk",sha,7,7)||UpdatePolicy.valid("https://example.org/app.apk",sha,7,6))throw new AssertionError();
        if(!UpdatePolicy.redirectAllowed("https://github.com/x/y/releases/download/v1/app.apk","https://release-assets.githubusercontent.com/a?sig=123")||!UpdatePolicy.redirectAllowed("https://example.org/a","https://example.org/b"))throw new AssertionError("valid redirect");
        for(String bad:new String[]{"http://github.com/a","https://github.com.evil.test/file","https://evil.test/a","https://u:p@release-assets.githubusercontent.com/a","https://github.com:8443/a"})if(UpdatePolicy.redirectAllowed("https://github.com/a",bad))throw new AssertionError("unsafe redirect "+bad);
        if(UpdatePolicy.installed(17,39)||UpdatePolicy.installed(39,0)||!UpdatePolicy.installed(39,39)||!UpdatePolicy.installed(40,39))throw new AssertionError("installed version");
        String other="b".repeat(64),n1="1".repeat(32),n2="2".repeat(32);
        if(UpdatePolicy.updateFile(17,sha).equals(UpdatePolicy.updateFile(39,sha)))throw new AssertionError("version file collision");
        if(UpdatePolicy.updateFile(39,sha).equals(UpdatePolicy.updateFile(39,other)))throw new AssertionError("hash file collision");
        String u1=UpdatePolicy.installPath(39,sha,"0.7.0",n1),u2=UpdatePolicy.installPath(39,sha,"0.7.0",n2);
        if(u1==null||u1.equals(u2)||!u1.endsWith("/shangli-yixia-0.7.0.apk"))throw new AssertionError("installer URI not unique");
        if(UpdatePolicy.installPath(39,sha,"../0.7.0",n1)!=null||UpdatePolicy.installPath(39,"bad","0.7.0",n1)!=null||UpdatePolicy.installPath(39,sha,"0.7.0","../")!=null)throw new AssertionError("invalid update path");
        System.out.println("UpdatePolicy: 25 scenarios passed");
    }
}