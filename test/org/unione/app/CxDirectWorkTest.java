package org.unione.app;

import java.util.*;

/** Synthetic provider-like HTML and transport; no live credentials or network. */
public final class CxDirectWorkTest {
    static final String COURSE="https://mooc1-1.chaoxing.com/mooc2-ans/mycourse/stu?courseid=123&clazzid=456&cpi=789";
    static final String LEGACY=COURSE.replace("/mooc2-ans/mycourse/stu","/mooc-ans/visit/stucoursemiddle");
    static final String LIST="https://mooc1.chaoxing.com/mooc2/work/list?courseId=123&classId=456&enc=synthetic&cpi=789&ut=s";
    static final String FORM="<input type='hidden' id='workEnc' value='synthetic'>";
    static final String FRAME="<iframe id='frame_content-zy' src='"+LIST.replace("&","&amp;")+"'></iframe>";
    static final String ROW="<li data='/mooc2/work/task?courseId=123&amp;workId=10&amp;enc=fake'><p class='overHidden2 fl'>作业 &amp; 练习</p><span class='status'>未交</span><div class='time'><span>截止时间：</span>2027/01/02 12:34</div></li>";
    static final String HTML="<ul class='work-list'>"+ROW+"</ul>";
    static int count=0;
    static void ok(boolean b,String s){count++;if(!b)throw new AssertionError(s);}
    static CxDirectWorkList.ListResult parse(String html){return CxDirectWorkList.parse(COURSE,LIST,html);}
    static long deadline(){return System.nanoTime()+10_000_000_000L;}
    public static void main(String[] args)throws Exception{
        ok(CxDirectWorkList.courseIdentity(COURSE)!=null,"canonical identity");
        ok(CxDirectWorkList.courseIdentity(LEGACY)!=null,"legacy identity");
        ok(CxDirectWorkList.sameCourseRedirect(LEGACY,COURSE),"same origin redirect");
        ok(!CxDirectWorkList.sameCourseRedirect(LEGACY,COURSE.replace("cpi=789","cpi=12")),"changed identity");
        ok(!CxDirectWorkList.sameCourseRedirect(LEGACY,COURSE.replace("mooc1-1.","mooc2-ans.")),"cross host redirect");
        for(String bad:List.of(COURSE.replace("https:","http:"),COURSE.replace("mooc1-1.chaoxing.com","evil.chaoxing.com"),COURSE.replace("mooc1-1.chaoxing.com","mooc1-1.chaoxing.com.evil.invalid"),COURSE+"#frag",COURSE.replace("mooc1-1.","name@mooc1-1."),COURSE.replace(".com/",".com:8443/"),COURSE+"&courseId=123",COURSE+"&classId=456",COURSE.replace("cpi=789","cpi=")))
            ok(CxDirectWorkList.courseIdentity(bad)==null,"origin rejection");
        ok(CxDirectWorkList.listUrl(COURSE,LIST),"list route");
        for(String bad:List.of(LIST+"&page=2",LIST+"&enc=duplicate",LIST.replace("cpi=789","cpi=12"),LIST.replace("courseId=123","courseId=44"),LIST.replace("classId=456","classId=44"),LIST.replace("mooc1.","bad."),LIST.replace("/list?","/task?")))
            ok(!CxDirectWorkList.listUrl(COURSE,bad),"invalid list");
        ok(LIST.equals(CxDirectWorkList.discoverList(COURSE,FORM)),"hidden work enc route");
        ok(LIST.equals(CxDirectWorkList.discoverList(COURSE,FRAME)),"verified frame");
        ok(LIST.equals(CxDirectWorkList.discoverList(COURSE,"<script>var workEnc = 'synthetic';</script>")),"literal script workEnc");
        ok(CxDirectWorkList.discoverList(COURSE,"<script>var workEnc = 'synthetic';\nvar workEnc = 'other';</script>")==null,"multiple script workEnc rejected");
        ok(CxDirectWorkList.discoverList(COURSE,FRAME.replace("mooc1.","bad."))==null,"frame blocks arbitrary hosts");
        ok(CxDirectWorkList.discoverList(COURSE,FORM+FORM)==null,"ambiguous enc");
        ok(CxDirectWorkList.discoverList(COURSE,"<script>var fake='"+FORM+"';</script>")==null,"ignore scripts");
        CxDirectWorkList.ListResult r=parse(HTML);
        ok(r!=null&&r.rows().size()==1&&!r.explicitEmpty(),"list recognized");
        ok(r.rows().get(0).equals(new CxDirectWorkList.Row("10","作业 & 练习","未交","2027-01-02 12:34")),"native exact values");
        ok(parse(HTML.replace("截止时间：","")).rows().get(0).date().isEmpty(),"lone unlabeled date not deadline");
        ok(parse(HTML.replace("未交","已批阅")).rows().get(0).status().equals("已批阅"),"literal submitted state");
        ok(parse(HTML.replace("courseId=123","courseId=999"))==null,"wrong course task");
        ok(parse(HTML.replace("workId=10","workId=10&amp;cpi=555"))==null,"wrong task cpi");
        ok(parse(HTML.replace("workId=10","workId=10&amp;workId=10"))==null,"duplicate task param");
        ok(parse(HTML.replace("workId=10","missing=10"))==null,"missing task id");
        ok(parse(HTML.replace("class='status'","class='status' style='display:none'"))==null,"hidden status");
        ok(parse(HTML.replace("class='overHidden2 fl'","class='other'"))==null,"unrecognized title");
        ok(parse("<ul class='work-list'>"+ROW+ROW+"</ul>")==null,"duplicate row cannot be complete");
        ok(parse(HTML+"<a href='?page=2'>下一页</a>")==null,"paginated list fallback");
        ok(parse(HTML+"<div class='pagination'><a>2</a></div>")==null,"enabled pagination fallback");
        ok(parse(HTML+"<div class='pagination'></div>")!=null,"empty pager wrapper has no next page");
        ok(parse(HTML.replace("</ul>",""))==null,"truncated list cannot be complete");
        ok(parse(HTML.replace("</li>",""))!=null,"valid HTML implicit li close at closed ul");
        ok(parse(HTML+"<ul><li><i class='work-icon'></i></li></ul>")==null,"incomplete visible work rows outside list");
        ok(parse("<ul><li><i class='work-icon'></i><span class='overHidden2'>课后习题</span><span class='status'>未交</span></li></ul>").rows().get(0).id().equals("课后习题"),"live visible row exact title identity");
        ok(parse("<ul>"+ROW.replace("<li data=","<li onclick='goTask(this)' data=")+"</ul>")!=null,"reference goTask row without arbitrary container");
        ok(parse("<body><div>暂无作业</div></body>").explicitEmpty(),"confirmed official body empty marker");
        ok(CxDirectWorkList.parseChecked(COURSE,LIST,"<form><input type='password'></form>").reject().equals("login-form"),"fixed rejection category");
        ok(CxDirectWorkList.routeShape(COURSE,LIST+"&privateName=privateValue").contains("otherKeys=1")&&!CxDirectWorkList.routeShape(COURSE,LIST+"&privateName=privateValue").contains("private"),"route shape logs known key names only");
        ok(parse("<html><form>请登录</form></html>")==null,"login never treated empty");
        ok(parse("<ul class='work-list'></ul>")==null,"implicitly empty list not accepted");
        ok(parse("<ul class='work-list'></ul><p>暂无作业</p>")==null,"unrelated empty text");
        ok(parse("<ul class='work-list'><p>暂无作业</p></ul>").explicitEmpty(),"explicit empty message in list");
        String middle=CxDirectWorkList.candidates(COURSE).get(0).url(),student=CxDirectWorkList.studentCourse(COURSE);
        ok(CxDirectWorkList.candidates(COURSE).size()==4,"four fixed candidate routes");
        for(CxDirectWorkList.Candidate c:CxDirectWorkList.candidates(COURSE))
            ok(CxDirectWorkList.courseIdentity(COURSE).equals(CxDirectWorkList.courseIdentity(c.url())),"candidate exact same identity");
        ok(CxDirectWorkList.courseReadRedirect(middle,student),"official cross-host course redirect");
        ok(!CxDirectWorkList.courseReadRedirect(middle,student.replace("cpi=789","cpi=999")),"cross-account redirect blocked");
        ok(!CxDirectWorkList.courseReadRedirect(middle,student+"&redirect=https://example.invalid"),"unexpected redirect query blocked");
        String aria="<ul class='work-list'><li data='/mooc2/work/task?workId=22' aria-label='自然语言; 待批阅'><div class='time'>截止 2027-01-01 12:00</div></li></ul>";
        ok(parse(aria).rows().get(0).equals(new CxDirectWorkList.Row("22","自然语言","待批阅","2027-01-01 12:00")),"literal aria label fallback, row may omit redundant course");
        ok(parse(aria.replace("待批阅","不能确认"))==null,"no fabricated aria status");
        String anchor="<div class='work-list'><ul><li><a class='item-title' href='/mooc2/work/task?workId=23'>锚链接</a><span class='state'>已提交</span></li></ul></div>";
        ok(parse(anchor).rows().get(0).equals(new CxDirectWorkList.Row("锚链接","锚链接","已提交","")),"anchor-only preserves legacy title identity");
        ok(parse(anchor.replace("workId=23","workId=23&amp;courseId=999"))==null,"anchor mismatched identity blocked");
        ok(parse(HTML.replace("data='","aria-label='错误标题; 已交' data='"))==null,"conflicting aria label");
        ok(LIST.equals(CxDirectWorkList.discoverList(COURSE,"<div class='a' class='b'></div>"+FORM)),"unrelated malformed markup does not prevent targeted discovery");
        ok(LIST.equals(CxDirectWorkList.discoverList(COURSE,"<script>const data={workEnc:'synthetic'}; const x='https://official.test/'</script>")),"literal object property");
        List<String> calls=new ArrayList<>();
        java.util.function.Function<String,String> cookies=u->u.equals(COURSE)?"sourceCookie":u.equals(LIST)?"listCookie":"candidateCookie";
        CxDirectWorkFetch.Transport good=(url,cookie,agent,referer,until)->{
            calls.add(url);
            ok(cookie.equals(cookies.apply(url)),"specific destination cookie");
            ok(Objects.equals(referer,url.equals(LIST)?student:null),"only list gets exact official referer");
            return new CxDirectWorkFetch.Response(200,null,url.equals(LIST)?HTML:FORM);
        };
        CxDirectWorkFetch.Trace trace=new CxDirectWorkFetch.Trace();
        ok(CxDirectWorkFetch.fetch(COURSE,deadline(),cookies,"ua",trace,good).rows().size()==1,"end-to-end synthetic native alternate path");
        ok(calls.equals(List.of(middle,LIST)),"just two authenticated GETs");
        ok(trace.summary().contains("nativeStage=success")&&!trace.summary().contains("synthetic")&&!trace.summary().contains("Cookie"),"diagnostics contain no sensitive values");
        calls.clear();
        CxDirectWorkFetch.Transport changed=(url,cookie,agent,referer,until)->{calls.add(url);return new CxDirectWorkFetch.Response(200,null,HTML.replace("未交","已批阅"));};
        ok(CxDirectWorkFetch.fetch(COURSE,deadline(),cookies,"ua",changed).rows().get(0).status().equals("已批阅")&&calls.equals(List.of(LIST)),"warm route fetches fresh state, not cached homework");
        calls.clear();
        java.util.function.Function<String,String> other=u->u.equals(COURSE)?"differentSource":u.equals(LIST)?"differentList":"otherCandidate";
        CxDirectWorkFetch.Transport newSession=(url,cookie,agent,referer,until)->{calls.add(url);ok(cookie.equals(other.apply(url)),"new session exact own cookie");return new CxDirectWorkFetch.Response(200,null,url.equals(LIST)?HTML:FORM);};
        ok(CxDirectWorkFetch.fetch(COURSE,deadline(),other,"ua",newSession)!=null&&calls.equals(List.of(middle,LIST)),"different session cannot reuse cached route");
        calls.clear();
        CxDirectWorkFetch.Transport noListCookie=(url,cookie,agent,referer,until)->{calls.add(url);return new CxDirectWorkFetch.Response(200,null,FORM);};
        ok(CxDirectWorkFetch.fetch(COURSE,deadline(),u->u.equals(LIST)?"":"source3","ua",noListCookie)==null&&!calls.contains(LIST),"missing destination cookie stops before list");
        calls.clear();
        CxDirectWorkFetch.Transport unsafe=(url,cookie,ag,referer,d)->{calls.add(url);return new CxDirectWorkFetch.Response(302,"https://example.invalid/login",null);};
        ok(CxDirectWorkFetch.fetch(COURSE,deadline(),u->"source4","ua",unsafe)==null&&calls.size()<=4&&calls.stream().noneMatch(x->x.contains("example.invalid")),"reject redirect and never forward cookie");
        calls.clear();
        CxDirectWorkFetch.Transport alternate=(url,cookie,ag,referer,d)->{calls.add(url);return new CxDirectWorkFetch.Response(200,null,url.equals(middle)?"no nonce":url.equals(student)?FORM:HTML);};
        ok(CxDirectWorkFetch.fetch(COURSE,deadline(),u->"source5","ua",alternate)!=null&&calls.equals(List.of(middle,student,LIST)),"studentcourse alternate when middle unavailable");
        calls.clear();
        CxDirectWorkFetch.Transport cross=(url,cookie,ag,referer,d)->{calls.add(url);ok(cookie.equals("own:"+url),"cross-host redirect rechecks exact own cookie");return url.equals(middle)?new CxDirectWorkFetch.Response(302,student,null):new CxDirectWorkFetch.Response(200,null,url.equals(student)?FRAME:HTML);};
        ok(CxDirectWorkFetch.fetch(COURSE,deadline(),u->"own:"+u,"ua",cross)!=null&&calls.equals(List.of(middle,student,LIST)),"bounded exact official redirect");
        calls.clear();
        ok(CxDirectWorkFetch.fetch(COURSE,deadline(),u->"cookie\r\nInjected: no","ua",unsafe)==null&&calls.isEmpty(),"cookie header injection rejected");
        try{CxDirectWorkFetch.fetch(COURSE,System.nanoTime()-1,u->"source7","ua",unsafe);throw new AssertionError("expired deadline");}
        catch(java.io.InterruptedIOException expected){ok(calls.isEmpty(),"expired deadline no network");}        System.out.println(count+" native Chaoxing read-only route/parser/transport assertions passed.");
    }
}
