package org.unione.app;

import org.json.JSONObject;
import java.util.concurrent.atomic.AtomicInteger;

public class AttendanceOAuthTest {
    interface Action { void run() throws Exception; }
    static void check(boolean result) { if (!result) throw new AssertionError(); }
    static void reject(Action action) throws Exception {
        try { action.run(); } catch (SecurityException expected) { return; }
        throw new AssertionError("Accepted invalid callback");
    }
    public static void main(String[] args) throws Exception {
        String base = "https://fixture.usst.edu.cn/";
        var config = new AttendanceOAuth.Config("fixture",base+"auth",base+"token",base+"me","profile","uid");
        check(config.enabled());
        String realm = "https://1906.usst.edu.cn:8600/auth/realms/usst/protocol/openid-connect/";
        check(new AttendanceOAuth.Config("fixture", realm+"auth", realm+"token",
            realm+"userinfo", "profile", "uid").enabled());
        for (String invalid : new String[]{"https://other.usst.edu.cn:8600/",
                "https://x.1906.usst.edu.cn:8600/", "https://1906.usst.edu.cn:8601/",
                "http://1906.usst.edu.cn:8600/", "https://1906.usst.edu.cn@other.usst.edu.cn:8600/"}) {
            check(!new AttendanceOAuth.Config("fixture", invalid+"auth", realm+"token",
                base+"me", "profile", "uid").enabled());
        }
        check(!new AttendanceOAuth.Config("fixture",base+"auth","https://invalid.example/token",
            base+"me","profile","uid").enabled());
        check(AttendanceOAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
            .equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
        var attempt = new AttendanceOAuth.Attempt(config, 10);
        String url = attempt.authorizationUrl();
        String state = url.substring(url.indexOf("&state=")+7);
        String callback = AttendanceOAuth.CALLBACK+"?state="+state+"&code=test%2Bvalue";
        reject(()->attempt.take(callback.replace("attendance","other"),11));
        reject(()->attempt.take(callback.replace(state,"wrong"),11));
        reject(()->attempt.take(callback+"&%63ode=other",11));
        reject(()->attempt.take(callback+"#x",11));
        reject(()->attempt.take(callback,300010));
        String body = attempt.take(callback,12);
        check(body.contains("code=test%2Bvalue"));
        check(url.contains("code_challenge="+AttendanceOAuth.challenge(body.split("code_verifier=")[1])));
        reject(()->attempt.take(callback,13));
        AtomicInteger calls = new AtomicInteger();
        long uid = attempt.verifyAccount(body,(endpoint,form,bearer)->{
            if (calls.getAndIncrement()==0) {
                check(endpoint.equals(config.token()) && form.equals(body) && bearer==null);
                return new JSONObject().put("token_type","Bearer").put("access_token","fixture");
            }
            check(endpoint.equals(config.account()) && form==null && "fixture".equals(bearer));
            return new JSONObject().put("uid",42);
        });
        check(calls.get()==2 && AttendanceOAuth.sameAccount(uid,42));
        check(!AttendanceOAuth.sameAccount(uid,43) && !AttendanceOAuth.sameAccount(0,0));
        reject(()->attempt.verifyAccount(body,(endpoint,form,bearer)->new JSONObject()
            .put("token_type","Bearer").put("access_token","fixture").put("expires_in",0)));
        String json=new JSONObject().put("user_id",41).toString();
        var none=java.util.List.<String>of();
        var issued=java.util.List.of("session_id=example41; Secure; HttpOnly");
        var classroom=AttendanceOAuth.Classroom.from(json,null,issued);
        check(classroom.uid==41&&classroom.cookie.equals("session_id=example41"));
        check(AttendanceOAuth.Classroom.from(json,"example41",none).uid==41);
        reject(()->AttendanceOAuth.Classroom.from(json,"different",issued));
        reject(()->AttendanceOAuth.Classroom.from(json,null,none));
        reject(()->AttendanceOAuth.Classroom.from(json,"example41;other=value",none));
        reject(()->AttendanceOAuth.Classroom.from(new JSONObject(json).put("success",false).toString(),"example41",none));
        AttendanceOAuth.Transport provider=(endpoint,request,access)->endpoint.equals(config.token())?
            new JSONObject().put("token_type","Bearer").put("access_token","fixture"):
            new JSONObject().put("uid",41);
        check(attempt.verifySession(body,provider,1,(token,org)->{
            check(org==1&&"fixture".equals(token));return classroom;
        }).uid==41);
        reject(()->attempt.verifySession(body,provider,1,(token,org)->new AttendanceOAuth.Classroom(42,"wrong")));
        check(attempt.verifySession(body,provider,0,(token,org)->{throw new AssertionError();}).cookie==null);
        System.out.println("AttendanceOAuth offline checks passed");
    }
}
