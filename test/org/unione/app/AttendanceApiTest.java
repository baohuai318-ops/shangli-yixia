package org.unione.app;

import java.util.*;

public final class AttendanceApiTest {
    private static int count;
    private static void check(boolean value){count++;if(!value)throw new AssertionError("check "+count);}
    private interface Throwing {void run()throws Exception;}
    private static void rejects(Throwing work)throws Exception{boolean rejected=false;try{work.run();}catch(Exception expected){rejected=true;}check(rejected);}
    public static void main(String[] args)throws Exception{
        check(AttendanceApi.allowed(AttendanceApi.ME));
        check(AttendanceApi.sessionHeader("session_id=syntheticABC;other=1").equals("syntheticABC"));
        check(AttendanceApi.sessionHeader("other=1").isEmpty());
        check(AttendanceApi.sessionHeader("session_id=syntheticABC;session_id=syntheticXYZ").isEmpty());
        check(AttendanceApi.sessionHeader("session_id=bad value").isEmpty());
        check(AttendanceApi.allowed(AttendanceApi.ONGOING));
        check(AttendanceApi.allowed(AttendanceApi.history(12,34)));
        check(!AttendanceApi.allowed("http://1906.usst.edu.cn/api/users/me"));
        check(!AttendanceApi.allowed("https://1906.usst.edu.cn.evil.test/api/users/me"));
        check(!AttendanceApi.allowed("https://1906.usst.edu.cn:444/api/users/me"));
        check(!AttendanceApi.allowed("https://user@1906.usst.edu.cn/api/users/me"));
        check(!AttendanceApi.allowed(AttendanceApi.ME+"#x"));
        check(!AttendanceApi.allowed("https://1906.usst.edu.cn/api/rollcall/77/student_rollcalls"));
        check(!AttendanceApi.allowed("https://1906.usst.edu.cn/api/rollcall/77/answer"));
        check(AttendanceApi.ownId("{\"id\":34,\"user\":{\"id\":34}}")==34);
        rejects(()->AttendanceApi.ownId("{\"id\":34,\"user\":{\"id\":35}}"));
        rejects(()->AttendanceApi.ownId("{\"message\":\"login\"}"));
        String active="{\"rollcalls\":[{\"id\":81,\"course_id\":12,\"course_title\":\"Physics\",\"type\":\"qr_code\",\"student_status\":\"absent\",\"number_code\":\"9876\"},{\"id\":82,\"course_id\":12,\"is_radar\":true,\"status\":\"present\"},{\"id\":83,\"course_id\":12,\"is_number\":true,\"student_status\":\"on_call_fine\"}]}";
        var parsed=AttendanceApi.parseOngoing(active);
        check(parsed.size()==3);
        check(parsed.get(0).type()==AttendanceApi.Type.QR);
        check(parsed.get(0).state()==AttendanceApi.State.NOT_CONFIRMED);
        check(!parsed.get(0).toString().contains("9876"));
        check(parsed.get(1).type()==AttendanceApi.Type.RADAR);
        check(parsed.get(1).state()==AttendanceApi.State.UNKNOWN);
        check(parsed.get(2).type()==AttendanceApi.Type.NUMBER);
        check(parsed.get(2).state()==AttendanceApi.State.CONFIRMED);
        check(AttendanceApi.parseOngoing("{\"rollcalls\":[]}").isEmpty());
        rejects(()->AttendanceApi.parseOngoing("{}"));
        rejects(()->AttendanceApi.parseOngoing("{\"rollcalls\":[{\"id\":1,\"rollcall_id\":2}]}"));
        rejects(()->AttendanceApi.parseOngoing("{\"rollcalls\":[{\"id\":1},{\"id\":1}]}"));
        rejects(()->AttendanceApi.parseOngoing("{\"rollcalls\":[{\"id\":1,\"student_status\":\"present\",\"student_rollcall_status\":\"absent\"}]}"));
        check(AttendanceApi.parseHistory("[{\"id\":99,\"rollcall_id\":81,\"student_status\":\"on_call_fine\"}]",81)==AttendanceApi.State.CONFIRMED);
        check(AttendanceApi.parseHistory("[{\"rollcall_id\":81,\"status\":\"present\",\"student_status\":\"absent\"}]",81)==AttendanceApi.State.NOT_CONFIRMED);
        check(AttendanceApi.parseHistory("[{\"rollcall_id\":80,\"student_status\":\"present\"}]",81)==AttendanceApi.State.UNKNOWN);
        rejects(()->AttendanceApi.parseHistory("[{\"rollcall_id\":81,\"student_status\":\"present\"},{\"rollcall_id\":81,\"student_status\":\"absent\"}]",81));
        List<String> calls=new ArrayList<>();
        AttendanceApi.Reader fixture=url->{calls.add(url);if(url.equals(AttendanceApi.ME))return "{\"id\":34}";if(url.equals(AttendanceApi.ONGOING))return active;if(url.equals(AttendanceApi.history(12,34)))return "[{\"rollcall_id\":81,\"student_status\":\"present\"}]";throw new AssertionError("unexpected URL");};
        var snap=AttendanceApi.refresh(fixture);
        check(snap.userId()==34&&snap.events().size()==3);
        check(calls.equals(List.of(AttendanceApi.ME,AttendanceApi.ONGOING)));
        calls.clear();
        check(AttendanceApi.verify(fixture,34,snap.events().get(0))==AttendanceApi.State.CONFIRMED);
        check(calls.equals(List.of(AttendanceApi.ME,AttendanceApi.history(12,34))));
        calls.clear();rejects(()->AttendanceApi.verify(fixture,35,snap.events().get(0)));
        check(calls.equals(List.of(AttendanceApi.ME)));
        check(AttendanceApi.acceptableMediaType("application/json;charset=UTF-8"));
        check(AttendanceApi.acceptableMediaType("application/problem+json"));
        check(AttendanceApi.acceptableMediaType("text/plain"));
        check(!AttendanceApi.acceptableMediaType("text/html"));
        check(!AttendanceApi.acceptableMediaType("text/x-json-something"));
        check(!AttendanceApi.acceptableMediaType(null));
        rejects(()->AttendanceApi.jsonValue("{\"rollcalls\":[]}garbage"));
        rejects(()->AttendanceApi.jsonValue("{\"rollcalls\":[]}{}"));
        rejects(()->AttendanceApi.jsonValue("<html>login</html>"));
        check(AttendanceApi.parseOngoing("  {\"rollcalls\":[]} \n").isEmpty());
        try{AttendanceApi.refresh(url->"{}");throw new AssertionError("expected identity error");}
        catch(AttendanceApi.ReadFailure f){check(f.stage==AttendanceApi.Stage.IDENTITY);check(f.category==AttendanceApi.Category.FORMAT);}
        try{AttendanceApi.refresh(url->url.equals(AttendanceApi.ME)?"{\"id\":34}":"{}");throw new AssertionError("expected list error");}
        catch(AttendanceApi.ReadFailure f){check(f.stage==AttendanceApi.Stage.ONGOING);check(f.diagnostic().equals("stage=ONGOING category=FORMAT http=200"));}
        try{AttendanceApi.refresh(url->{if(url.equals(AttendanceApi.ME))return "{\"id\":34}";throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.ONGOING,AttendanceApi.Category.DENIED,403);});throw new AssertionError("expected deny");}
        catch(AttendanceApi.ReadFailure f){check(f.status==403);check(f.diagnostic().equals("stage=ONGOING category=DENIED http=403"));}
        var webList=AttendanceApi.refresh(url->{if(url.equals(AttendanceApi.ME))throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.IDENTITY,AttendanceApi.Category.HTTP,404);return active;});
        check(webList.userId()==0&&webList.events().stream().allMatch(e->e.state()==AttendanceApi.State.UNKNOWN));
        rejects(()->AttendanceApi.verify(url->"{\"id\":34}",0,webList.events().get(0)));
        try{AttendanceApi.refresh(url->{throw new AttendanceApi.ReadFailure(AttendanceApi.stage(url),AttendanceApi.Category.HTTP,404);});throw new AssertionError("expected ongoing error");}catch(AttendanceApi.ReadFailure ex){check(ex.stage==AttendanceApi.Stage.ONGOING);}
        check(AttendanceWebIdentity.parse("<input id='userId' value='34'>")==34);
        check(AttendanceWebIdentity.parse("<input value=34 id=\"userId\" type=hidden>")==34);
        rejects(()->AttendanceWebIdentity.parse("<script>var html=\"<input id='userId' value='34'>\";</script>"));
        rejects(()->AttendanceWebIdentity.parse("<input id='userId' value='34'><input id='userId' value='35'>"));
        var recovered=AttendanceApi.refreshWeb(url->{if(url.equals(AttendanceApi.ME))throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.IDENTITY,AttendanceApi.Category.HTTP,404);return active;},()->34);
        check(recovered.userId()==34&&recovered.events().size()==3);
        rejects(()->AttendanceApi.refreshWeb(url->{throw new AttendanceApi.ReadFailure(AttendanceApi.Stage.IDENTITY,AttendanceApi.Category.DENIED,403);},()->34));
        System.out.println("AttendanceApi: "+count+" checks passed");
    }
}
