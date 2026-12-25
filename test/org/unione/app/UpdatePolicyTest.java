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
        System.out.println("UpdatePolicy: 15 scenarios passed");
    }
}