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
    static String todo(String cid,String clazz,String title,String extra){
        return "<li data='https://mooc1-api.chaoxing.com/mooc-ans/android/mtaskmsgspecial?taskrefId=10&amp;courseId="+cid+"&amp;clazzId="+clazz+"&amp;type=work'><div role='option'><p>Test</p><span>\u672a\u4ea4</span><span>"+title+"</span></div><span class='time'>"+extra+"</span></li>";
    }
    static void aliases()throws Exception{
        var now=java.time.Instant.parse("2026-12-26T03:00:00Z");var current=new AcademicTerm(2026,1);
        var base=CxDirectRoster.parse(body(channel("11","22","33","Old classroom label"),channel("44","55","66","Another old label")),null);
        var trace=new CxDirectRoster.Trace();
        String claimed="Current English",deadline="\u5269\u4f59 375\u5c0f\u65f6 21\u5206\u949f";
        String item=todo("33","11","\u3010"+claimed+"\u3011",deadline);
        var result=CxDirectRoster.applyAliases(base,item,now,List.of(claimed),current,trace);
        ok(result.rows().getJSONObject(0).getString("title").equals(claimed)&&trace.summary().contains("aliasApplied=1"),"verified alias applies");
        ok(result.rows().getJSONObject(0).getString("url").equals(base.rows().getJSONObject(0).getString("url"))&&result.rows().length()==base.rows().length(),"alias preserves identity and roster count");
        ok(CxDirectRoster.applyAliases(base,todo("33","99",claimed,deadline),now,List.of(claimed),current,new CxDirectRoster.Trace())==base,"wrong class rejected");
        ok(CxDirectRoster.applyAliases(base,todo("99","11",claimed,deadline),now,List.of(claimed),current,new CxDirectRoster.Trace())==base,"wrong course rejected");
        ok(CxDirectRoster.applyAliases(base,item,now,List.of("English"),current,new CxDirectRoster.Trace())==base,"substring rejected");
        ok(CxDirectRoster.applyAliases(base,todo("33","11","Current...",""+deadline),now,List.of(claimed),current,new CxDirectRoster.Trace())==base,"truncated title rejected");
        String titled=todo("33","11","Current...",deadline).replace("<span>Current...</span>","<span title='\u300aCurrent English\u300b'>Current...</span>");
        ok(CxDirectRoster.applyAliases(base,titled,now,List.of(claimed),current,new CxDirectRoster.Trace()).rows().getJSONObject(0).getString("title").equals(claimed),"full official title recovers truncated visible course");
        String wrapped=todo("33","11","\u300a"+claimed+"\u300b",deadline);
        ok(CxDirectRoster.applyAliases(base,wrapped,now,List.of(claimed),current,new CxDirectRoster.Trace()).rows().getJSONObject(0).getString("title").equals(claimed),"book-title wrapper exact");
        String inconsistent=todo("33","11",claimed,deadline).replace("<span>"+claimed+"</span>","<span title='Different'>"+claimed+"</span>");
        ok(CxDirectRoster.applyAliases(base,inconsistent,now,List.of(claimed),current,new CxDirectRoster.Trace())==base,"conflicting nontruncated metadata rejected");
        var directTrace=new CxDirectRoster.Trace();
        var directBase=CxDirectRoster.parse(body(channel("11","22","33",claimed)),null);
        CxDirectRoster.applyAliases(directBase,wrapped,now,List.of(claimed),current,directTrace);
        ok(directTrace.summary().contains("rosterTitleWhitelistRows=1"),"direct roster match count only");
        ok(CxDirectRoster.applyAliases(base,item+todo("66","44",claimed,deadline),now,List.of(claimed),current,new CxDirectRoster.Trace())==base,"duplicate claims rejected");
        ok(CxDirectRoster.applyAliases(base,item,now,List.of(claimed),new AcademicTerm(2025,1),new CxDirectRoster.Trace())==base,"wrong term rejected");
        ok(CxDirectRoster.applyAliases(base,todo("33","11",claimed,"2024-12-26"),now,List.of(claimed),current,new CxDirectRoster.Trace())==base,"no active deadline rejected");
        var established=CxDirectRoster.parse(body(channel("11","22","33","Old classroom label"),channel("44","55","66",claimed)),null);
        ok(CxDirectRoster.applyAliases(established,item,now,List.of(claimed),current,new CxDirectRoster.Trace())==established,"never overwrite established current label");
        var old=channel("11","22","33","Old classroom label");old.put("semesterName","2025-2026-1");
        var historical=CxDirectRoster.parse(body(old),null);
        ok(CxDirectRoster.applyAliases(historical,item,now,List.of(claimed),current,new CxDirectRoster.Trace())==historical,"explicit past course rejected");
    }
    static void duplicateEvidence()throws Exception{
        var now=java.time.Instant.parse("2026-12-26T03:00:00Z");var current=new AcademicTerm(2026,1);
        String title="Current English",deadline="\u5269\u4f59 375\u5c0f\u65f6 21\u5206\u949f";
        var base=CxDirectRoster.parse(body(channel("11","22","33",title),channel("44","55","66",title)),null);
        var own=CxSessionGuard.capture("UID=999; fid=1");
        String first=todo("33","11","Unknown...",deadline).replace("type=work","type=work&amp;userId=999");
        String second=todo("66","44",title,deadline).replace("type=work","type=work&amp;userId=999");
        var trace=new CxDirectRoster.Trace();
        var result=CxDirectRoster.applyAliases(base,first,now,List.of(title),current,trace,own);
        ok(result.rows().getJSONObject(0).getBoolean("verifiedActiveCurrent")&&current.key().equals(result.rows().getJSONObject(0).optString("termEvidence")),"unique own active current disambiguation even without global label");
        ok(!result.rows().getJSONObject(1).optBoolean("verifiedActiveCurrent")&&trace.summary().contains("activeDisambiguated=1"),"other duplicate not guessed");
        ok(CxDirectRoster.applyAliases(base,first+second,now,List.of(title),current,new CxDirectRoster.Trace(),own)==base,"two active duplicate IDs remain ambiguous");
        ok(CxDirectRoster.applyAliases(base,first,now,List.of(title),current,new CxDirectRoster.Trace(),CxSessionGuard.capture("UID=998"))==base,"different user rejected");
        ok(CxDirectRoster.applyAliases(base,first,now,List.of(title),current,new CxDirectRoster.Trace(),null)==base,"no UID verified rejected");
        var old=channel("11","22","33",title);old.put("semesterName","2025-2026-1");
        var historical=CxDirectRoster.parse(body(old,channel("44","55","66",title)),null);trace=new CxDirectRoster.Trace();
        ok(CxDirectRoster.applyAliases(historical,first,now,List.of(title),current,trace,own)==historical&&trace.summary().contains("activeExplicitOther=1"),"explicit other term not overridden");
        var existing=channel("44","55","66",title);existing.put("semesterName",current.key());
        var explicit=CxDirectRoster.parse(body(channel("11","22","33",title),existing),null);
        ok(CxDirectRoster.applyAliases(explicit,first,now,List.of(title),current,new CxDirectRoster.Trace(),own)==explicit,"existing explicit current competitor not duplicated");
        ok(CxDirectRoster.applyAliases(base,first.replace(deadline,"\u5269\u4f59 2000\u5c0f\u65f6 21\u5206\u949f"),now,List.of(title),current,new CxDirectRoster.Trace(),own)==base,"future deadline from different semester rejected");
    }
    public static void main(String[] args)throws Exception{
        aliases();duplicateEvidence();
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
        var mislabeled=CxDirectRoster.fetch(deadline(),u->"UID=123",null,(u,c,d)->new CxDirectRoster.Response(200,raw,"html"));
        ok(mislabeled!=null&&mislabeled.rows().length()==4,"HTML MIME verified JSON object accepted");
        try{CxDirectRoster.fetch(deadline(),u->"UID=123",null,(u,c,d)->new CxDirectRoster.Response(200,"<html><input type='password'></html>","html"));throw new AssertionError("html login");}catch(java.io.IOException expected){ok(true,"HTML login body rejected");}
        try{CxDirectRoster.parse(raw+"<html>",null);throw new AssertionError("trailing HTML");}catch(java.io.IOException expected){ok(true,"trailing HTML rejected");}        System.out.println(count+" native CX roster identity/session/shape assertions passed");
    }
}
