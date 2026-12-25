package org.unione.app;
import org.json.*;
import java.util.*;
final class CxDirectNoticesTest {
    static void check(boolean expr){if(!expr)throw new AssertionError();}
    static final String base="https://mooc2-ans.chaoxing.com/mycourse/studentcourse?courseid=42&clazzid=43&cpi=44&ut=s";
    static final String row="{\"id\":\"course_42\",\"course\":\"Math\",\"url\":\""+base+"\"}";
    public static void main(String[] args)throws Exception{
        var roster=CxDirectNotices.roster(new JSONArray("["+row+"]"));check(roster.get(0).sourceId().equals("42"));
        var result=CxDirectNotices.parse(roster,"{\"result\":1,\"notices\":{\"lastGetId\":\"123\",\"list\":[{\"id\":123,\"sourceId\":\"42\",\"sourceName\":\"Math\",\"title\":\"Reminder\"},{\"id\":999,\"sourceId\":99,\"sourceName\":\"Old\",\"title\":\"Old notice\"}]}}");
        check(!result.partial()&&!result.explicitEmpty()&&result.rows().length()==1);check(result.rows().getJSONObject(0).getString("id").equals("123"));check(result.rows().getJSONObject(0).getString("courseId").equals("course_42"));
        check(CxDirectNotices.parse(roster,"{\"result\":1,\"notices\":{\"list\":[]}}").explicitEmpty());
        check(CxDirectNotices.parse(roster,"{\"result\":1,\"notices\":{\"list\":[{\"id\":123,\"sourceId\":99,\"sourceName\":\"Math\",\"title\":\"Ambiguous\"}]}}").partial());
        check(CxDirectNotices.parse(roster,"{\"result\":1,\"notices\":{\"list\":[],\"hasMore\":true}}").partial());
        check(CxDirectNotices.parse(roster,"{\"result\":1,\"notices\":{\"list\":[{\"id\":123,\"sourceId\":42,\"title\":\"\"}]}}").partial());
        try{CxDirectNotices.parse(roster,"{\"result\":0,\"notices\":{\"list\":[]}}");throw new AssertionError();}catch(java.io.IOException expected){}
        try{CxDirectNotices.parse(roster,"{\"result\":1}");throw new AssertionError();}catch(JSONException expected){}
        try{CxDirectNotices.roster(new JSONArray("["+row.replace("mooc2-ans.chaoxing.com","example.org")+"]"));throw new AssertionError();}catch(java.io.IOException expected){}
        try{CxDirectNotices.roster(new JSONArray("["+row+","+row+"]"));throw new AssertionError();}catch(java.io.IOException expected){}
        var trace=new CxDirectNotices.Trace();check(CxDirectNotices.parse(roster,"\ufeff {\"result\":1,\"notices\":{\"list\":[]}}",trace).explicitEmpty());check(trace.leading.equals("json-object")&&trace.shape.equals("list-complete"));
        try{CxDirectNotices.parse(roster,"{\"result\":1,\"notices\":{\"list\":[]}}<html>");throw new AssertionError();}catch(java.io.IOException expected){}
        try{CxDirectNotices.parse(roster,"<html>login</html>");throw new AssertionError();}catch(java.io.IOException expected){}
        check(CxSessionGuard.sameAccount("UID=123; fid=8; route=a","UID=123; fid=8; route=b"));check(!CxSessionGuard.sameAccount("UID=123; fid=8","UID=123; fid=9"));
        System.out.println("CxDirectNotices: 18 checks passed");
    }
}
