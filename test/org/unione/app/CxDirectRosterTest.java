package org.unione.app;

import org.json.*;
import java.util.*;

public final class CxDirectRosterTest {
    static int count;
    static void ok(boolean b,String why){count++;if(!b)throw new AssertionError(why);}
    static JSONObject channel(Object clazz,Object cpi,Object courseId,String title)throws Exception{
        return new JSONObject().put("cpi",cpi).put("content",new JSONObject().put("id",clazz)
            .put("course",new JSONObject().put("data",new JSONArray().put(new JSONObject().put("id",courseId).put("name",title)))));
    }
    static String body(JSONObject... channels)throws Exception{return new JSONObject().put("result",1).put("channelList",new JSONArray(Arrays.asList(channels))).toString();}
    static long deadline(){return System.nanoTime()+10_000_000_000L;}
    public static void main(String[] args)throws Exception{
        String raw=body(channel("11","22","33","概率论"),channel(44,55,66,"常微分方程"),channel("77","88","99","C程序设计"),channel("111","222","333","交互综合英语"));
        var result=CxDirectRoster.parse(raw,null);JSONArray rows=result.rows();
        ok(!result.partial()&&rows.length()==4,"four explicit channels");
        JSONObject first=rows.getJSONObject(0);
        ok(first.getString("id").equals("course_11_33")&&first.getString("title").equals("概率论"),"deterministic identity");
        ok(new CxDirectWorkList.Identity("33","11","22").equals(CxDirectWorkList.courseIdentity(first.getString("url"))),"reference route exact identity");
        JSONArray previous=new JSONArray().put(new JSONObject().put("id","course_existing_opaque").put("url",first.getString("url")));
        ok(CxDirectRoster.parse(raw,previous).rows().getJSONObject(0).getString("id").equals("course_existing_opaque"),"preserve exact previous opaque id");
        JSONArray wrong=new JSONArray().put(new JSONObject().put("id","course_wrong").put("url",first.getString("url").replace("cpi=22","cpi=23")));
        ok(CxDirectRoster.parse(raw,wrong).rows().getJSONObject(0).getString("id").equals("course_11_33"),"do not preserve other cpi identity");
        ok(CxDirectRoster.parse(body(channel("11","22","33","概率论"),channel("12",JSONObject.NULL,"34","无cpi")),null).partial(),"missing cpi row remains partial");
        ok(CxDirectRoster.parse(body(channel("11","22","33","概率论"),channel("12","33","abc","invalid course")),null).rows().length()==1,"no guess for nonnumeric course");
        try{CxDirectRoster.parse(body(channel("11",JSONObject.NULL,"33","缺失cpi")),null);throw new AssertionError("invalid roster");}catch(java.io.IOException expected){ok(true,"nonempty unverified roster fails");}
        try{CxDirectRoster.parse("{\"result\":0,\"channelList\":[]}",null);throw new AssertionError("invalid status");}catch(java.io.IOException expected){ok(true,"result failure no fake empty");}
        ok(!CxDirectRoster.parse(body(),null).partial()&&CxDirectRoster.parse(body(),null).rows().length()==0,"official explicit empty");
        ok(CxDirectRoster.parse(body(channel("11","22","33","概率论"),channel("11","22","33","概率论")),null).rows().length()==1,"identical duplicated channels dedupe");
        var conflict=CxDirectRoster.parse(body(channel("11","22","33","概率论"),channel("11","22","33","different"),channel("44","55","66","常微分方程")),null);
        ok(conflict.partial()&&conflict.rows().length()==1,"conflicting identity rejected");
        var term=channel("11","22","33","概率论");term.put("semesterName","2026-2027-1");
        ok(CxDirectRoster.parse(body(term),null).rows().getJSONObject(0).getString("termEvidence").equals("2026-2027-1"),"explicit official term only");
        ok(first.getString("termEvidence").equals("概率论"),"no invented term");
        List<String> requests=new ArrayList<>();
        var live=CxDirectRoster.fetch(deadline(),u->"UID=123; sid=syntheticCookie",null,(url,cookie,d)->{
            requests.add(url);ok(url.equals(CxDirectRoster.URL)&&cookie.equals("UID=123; sid=syntheticCookie"),"exact official GET and destination session");return new CxDirectRoster.Response(200,raw);
        });
        ok(live.rows().length()==4&&requests.equals(List.of(CxDirectRoster.URL)),"one read-only roster request");
        int[] cookies={0};
        ok(CxDirectRoster.fetch(deadline(),u->"UID="+(++cookies[0]),null,(u,c,d)->new CxDirectRoster.Response(200,raw))==null,"changed session cannot accept roster");
        ok(CxDirectRoster.fetch(deadline(),u->"UID=123",null,(u,c,d)->new CxDirectRoster.Response(302,raw))==null,"redirect rejected");
        cookies[0]=0;ok(CxDirectRoster.fetch(deadline(),u->"UID=123; fid=9; sid="+(++cookies[0]),null,(u,c,d)->new CxDirectRoster.Response(200,raw))!=null,"same provider UID with rotating session cookie accepts roster");
        ok(CxDirectRoster.fetch(deadline(),u->"cookie\r\nbad",null,(u,c,d)->{throw new AssertionError("no network");})==null,"header injection rejected");
        System.out.println(count+" native CX roster identity/session/shape assertions passed");
    }
}
