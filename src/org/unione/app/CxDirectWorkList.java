package org.unione.app;

import java.net.URI;
import java.net.URLDecoder;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Conservative, read-only Chaoxing native homework list route/HTML decoder.
 * Endpoint and workEnc discovery are based on the public GPL-3.0
 * BigSilverFish/usst-jwgl-client ChaoXingCourseDetailClient.kt documentation/implementation
 * (https://github.com/BigSilverFish/usst-jwgl-client); independently implemented in Java.
 * Unrecognized responses return null so the authenticated WebView can take over.
 */
final class CxDirectWorkList {
    private CxDirectWorkList(){}
    static final int MAX_HTML=2_000_000;
    private static final Set<String> HOSTS=Set.of("mooc1-1.chaoxing.com","mooc1.chaoxing.com","mooc2-ans.chaoxing.com");
    private static final Set<String> COURSE_PATHS=Set.of("/mooc2-ans/mycourse/stu","/mooc-ans/visit/stucoursemiddle","/visit/stucoursemiddle","/mycourse/studentcourse");
    private static final Set<String> WORK_PATHS=Set.of("/mooc2/work/list","/mooc-ans/mooc2/work/list");
    private static final Set<String> TASK_PATHS=Set.of("/mooc2/work/task","/mooc-ans/mooc2/work/task","/mooc2/work/view","/mooc-ans/mooc2/work/view");
    private static final Pattern TOKEN=Pattern.compile("(?is)<!--.*?-->|<\\s*(script|style|noscript)\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*>.*?</\\s*\\1\\s*>|<![^>]*>|<\\s*(/?)\\s*([a-z][a-z0-9:-]*)\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*)>");
    private static final Pattern ATTR=Pattern.compile("(?is)([a-z_:][a-z0-9_.:-]*)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>]+)))?");
    private static final Pattern DATE=Pattern.compile("[0-9]{4}[-./][0-9]{2}[-./][0-9]{2} [0-9]{2}:[0-9]{2}");
    private static final Set<String> VOID=Set.of("area","base","br","col","embed","hr","img","input","link","meta","param","source","track","wbr");
    record Identity(String course,String clazz,String cpi){}
    record Row(String id,String title,String status,String date,boolean deadlineEstimated){
        Row(String id,String title,String status,String date){this(id,title,status,date,false);}
    }
    record ListResult(List<Row> rows,boolean explicitEmpty,boolean partial){
        ListResult(List<Row> rows,boolean explicitEmpty){this(rows,explicitEmpty,false);}
    }
    private static URI safe(String raw){
        try{
            URI u=URI.create(raw);
            if(!"https".equals(u.getScheme())||u.getHost()==null||!HOSTS.contains(u.getHost().toLowerCase(Locale.ROOT))||u.getRawUserInfo()!=null||u.getRawFragment()!=null||(u.getPort()!=-1&&u.getPort()!=443)||u.getRawPath()==null||raw.length()>4096)return null;
            return u;
        }catch(RuntimeException bad){return null;}
    }
    private static Map<String,String> query(URI uri){
        Map<String,String> result=new HashMap<>();
        try{if(uri.getRawQuery()==null)return result;
            for(String pair:uri.getRawQuery().split("&",-1)){
                int at=pair.indexOf('=');if(at<=0)return null;
                String key=urlDecode(pair.substring(0,at)).toLowerCase(Locale.ROOT);
                String val=urlDecode(pair.substring(at+1));
                if(result.put(key,val)!=null)return null;
            }
            if(result.containsKey("clazzid")&&result.containsKey("classid"))return null;
            return result;
        }catch(RuntimeException bad){return null;}
    }
    private static String urlDecode(String raw){try{return URLDecoder.decode(raw,"UTF-8");}catch(java.io.UnsupportedEncodingException impossible){throw new IllegalStateException(impossible);}}
    private static String clazz(Map<String,String> q){return q.getOrDefault("clazzid",q.getOrDefault("classid",""));}
    private static boolean numeric(String s){return s!=null&&s.matches("[0-9]{1,32}");}
    private static boolean nonce(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{1,256}");}
    static Identity courseIdentity(String raw){
        URI u=safe(raw);if(u==null||!COURSE_PATHS.contains(u.getRawPath()))return null;
        if("/mooc-ans/visit/stucoursemiddle".equals(u.getRawPath())&&!"mooc1-1.chaoxing.com".equals(u.getHost()))return null;
        if("/visit/stucoursemiddle".equals(u.getRawPath())&&!"mooc1.chaoxing.com".equals(u.getHost()))return null;
        if("/mycourse/studentcourse".equals(u.getRawPath())&&!"mooc2-ans.chaoxing.com".equals(u.getHost()))return null;
        Map<String,String> q=query(u);if(q==null)return null;
        String course=q.get("courseid"),cl=clazz(q),cpi=q.get("cpi");
        return numeric(course)&&numeric(cl)&&numeric(cpi)?new Identity(course,cl,cpi):null;
    }
    static boolean sameCourseRedirect(String source,String target){
        URI a=safe(source),b=safe(target);Identity i=courseIdentity(source);
        return a!=null&&b!=null&&i!=null&&a.getHost().equals(b.getHost())&&i.equals(courseIdentity(target))
                &&"/mooc-ans/visit/stucoursemiddle".equals(a.getRawPath())&&"/mooc2-ans/mycourse/stu".equals(b.getRawPath());
    }
    record Candidate(String category,String url){}
    // Reference's three exact authenticated course page routes. IDs come solely
    // from a previously matched course roster, never guessed or retrieved globally.
    static List<Candidate> candidates(String source){
        Identity i=courseIdentity(source);if(i==null)return List.of();
        String q="courseid="+i.course+"&clazzid="+i.clazz;
        LinkedHashMap<String,Candidate> out=new LinkedHashMap<>();
        for(Candidate c:List.of(
                new Candidate("middle1","https://mooc1-1.chaoxing.com/mooc-ans/visit/stucoursemiddle?"+q+"&vc=1&cpi="+i.cpi+"&ismooc2=1&v=2"),
                new Candidate("studentcourse",studentCourse(source)),
                new Candidate("saved",source),
                new Candidate("middle2","https://mooc1.chaoxing.com/visit/stucoursemiddle?"+q+"&vc=1&cpi="+i.cpi))){
            if(i.equals(courseIdentity(c.url)))out.putIfAbsent(c.url,c);
        }
        return List.copyOf(out.values());
    }
    static String studentCourse(String source){
        Identity i=courseIdentity(source);if(i==null)return null;
        return "https://mooc2-ans.chaoxing.com/mycourse/studentcourse?courseid="+i.course+"&clazzid="+i.clazz+"&cpi="+i.cpi+"&ut=s";
    }
    static boolean courseReadRedirect(String source,String target){
        Identity i=courseIdentity(source); URI to=safe(target);if(i==null||to==null||!i.equals(courseIdentity(target)))return false;
        // Only known fixed course page paths, with ordinary navigation query fields.
        Map<String,String> q=query(to);return q!=null&&Set.of("courseid","clazzid","classid","cpi","vc","ismooc2","v","ut","pageheader","hidehead","openc","mooc2").containsAll(q.keySet());
    }    static boolean listUrl(String source,String target){return "ok".equals(listRouteCheck(source,target));}
    private static String listRouteCheck(String source,String target){
        Identity i=courseIdentity(source);URI u=safe(target);
        if(i==null)return "source-identity";
        if(u==null)return "origin";
        if(!WORK_PATHS.contains(u.getRawPath()))return "path";
        Map<String,String> q=query(u);if(q==null)return "query-invalid";
        // Known benign flags from the fixed official navigation routes, not arbitrary
        // filters/pagination. Core state-changing and unknown query keys remain blocked.
        if(!Set.of("courseid","clazzid","classid","cpi","enc","ut","ismooc2","v","vc").containsAll(q.keySet()))return "query-extras";
        if(q.containsKey("ismooc2")&&!"1".equals(q.get("ismooc2"))||q.containsKey("v")&&!"2".equals(q.get("v"))||q.containsKey("vc")&&!"1".equals(q.get("vc")))return "query-flags";
        if(!i.course.equals(q.get("courseid")))return "course";
        if(!i.clazz.equals(clazz(q)))return "class";
        if(!i.cpi.equals(q.get("cpi")))return "cpi";
        if(!nonce(q.get("enc")))return "work-token";
        if(q.containsKey("ut")&&!"s".equals(q.get("ut")))return "user-type";
        return "ok";
    }
    /** Local diagnostics reveal only fixed known origin/path labels and predefined
     * query key names. Never log raw host/path, arbitrary field names, or values. */
    static String routeShape(String source,String target){
        String host="other",path="other";Set<String> keys=new TreeSet<>();int unknown=0;
        Set<String> allowedNames=Set.of("courseid","classid","clazzid","cpi","enc","workenc","ut","ismooc2","v","vc","mooc2","hidehead","pageheader","openc","page","pagesize","pageindex","pageno","from","source","type","status","isnew","isstudent","iswork","workid","taskrefid","schoolid","userid","memberid","feature","showhead","tab","isphonemode");
        try{URI u=URI.create(target);String h=u.getHost();if(h!=null&&Set.of("mooc1-1.chaoxing.com","mooc1.chaoxing.com","mooc2-ans.chaoxing.com","mooc1-api.chaoxing.com","mooc2.chaoxing.com","mooc1-2.chaoxing.com").contains(h.toLowerCase(Locale.ROOT)))host=h.toLowerCase(Locale.ROOT);
            if(WORK_PATHS.contains(u.getRawPath()))path=u.getRawPath().equals("/mooc2/work/list")?"list":"mooc-ans-list";
            if(u.getRawQuery()!=null)for(String item:u.getRawQuery().split("&")){
                int at=item.indexOf('=');String key=urlDecode(at<0?item:item.substring(0,at)).toLowerCase(Locale.ROOT);
                if(allowedNames.contains(key))keys.add(key);else unknown++;
            }
        }catch(RuntimeException ignored){}
        return "routeCheck="+listRouteCheck(source,target)+" hostCategory="+host+" pathCategory="+path+" keys="+String.join(",",keys)+" otherKeys="+unknown;
    }    static String discoverList(String source,String html){
        Identity i=courseIdentity(source);if(i==null||html==null||html.length()>MAX_HTML)return null;
        // Course pages often contain unrelated duplicate/invalid HTML attributes.
        // Inspect exact iframe/input elements rather than requiring the whole page
        // to be valid HTML. Scripts are never executed.
        Matcher tags=TOKEN.matcher(html);List<String> frameRoutes=new ArrayList<>();Set<String> encs=new HashSet<>();int encInputs=0;
        while(tags.find()){
            String name=tags.group(3);if(name==null||"/".equals(tags.group(2)))continue;
            name=name.toLowerCase(Locale.ROOT);if(!name.equals("iframe")&&!name.equals("input"))continue;
            Map<String,String> a=attrs(tags.group(4));if(a==null)continue;
            if(name.equals("iframe")&&"frame_content-zy".equals(a.get("id"))){
                String raw=a.getOrDefault("src","");
                if(raw.isBlank()||raw.startsWith("about:")||raw.equals("#")||raw.startsWith("javascript:"))continue;
                try{String resolved=URI.create(source).resolve(raw).toString();if(listUrl(source,resolved))frameRoutes.add(resolved);}
                catch(RuntimeException ignored){}
            }
            if(name.equals("input")&&("workEnc".equals(a.get("id"))||"workEnc".equals(a.get("name")))){
                if(++encInputs>1)return null;
                String value=a.get("value");if(nonce(value))encs.add(value);else return null;
            }
        }
        if(frameRoutes.stream().distinct().count()>1)return null;
        if(frameRoutes.size()==1)return frameRoutes.get(0);
        if(frameRoutes.size()>1)return null;
        Set<String> scripts=scriptWorkEncs(html);if(scripts==null)return null;encs.addAll(scripts);
        if(encs.size()!=1)return null;
        String enc=encs.iterator().next();
        String url="https://mooc1.chaoxing.com/mooc2/work/list?courseId="+i.course+"&classId="+i.clazz+"&enc="+enc+"&cpi="+i.cpi+"&ut=s";
        return listUrl(source,url)?url:null;
    }
    private static Set<String> scriptWorkEncs(String html){
        Matcher tags=Pattern.compile("(?is)<script\\b[^>]*>(.*?)</script\\s*>").matcher(html);
        Set<String> found=new HashSet<>();
        // Literal assignments/properties only. No eval, no generated signatures.
        Pattern assignment=Pattern.compile("(?m)(?<![A-Za-z0-9_$])(?:['\"]workEnc['\"]|workEnc)\\s*[:=,]\\s*(['\"])([A-Za-z0-9_-]{1,256})\\1");
        while(tags.find()){
            String body=tags.group(1);if(body.length()>200_000)continue;
            // Remove ordinary block/line comments conservatively (never execute them).
            body=body.replaceAll("(?s)/\\*.*?\\*/","").replaceAll("(?m)^\\s*//[^\\r\\n]*","");
            Matcher values=assignment.matcher(body);
            while(values.find())found.add(values.group(2));
            if(found.size()>1)return null;
        }
        return found;
    }
    record ParseCheck(ListResult result,String reject){}
    private static ParseCheck reject(String reason){return new ParseCheck(null,reason);}
    private static ParseCheck accept(ListResult result){return new ParseCheck(result,"ok");}
    static ListResult parse(String source,String responseUrl,String html){return parseChecked(source,responseUrl,html).result;}
    static ListResult parse(String source,String responseUrl,String html,java.time.Instant responseDate){return parseChecked(source,responseUrl,html,responseDate).result;}
    static ParseCheck parseChecked(String source,String responseUrl,String html){return parseChecked(source,responseUrl,html,null);}
    static ParseCheck parseChecked(String source,String responseUrl,String html,java.time.Instant responseDate){
        if(!listUrl(source,responseUrl))return reject("list-route");
        if(html==null||html.length()>MAX_HTML)return reject("body-limit");
        Element root=tree(html);if(root==null)return reject("html-tree");
        if(!root.find(e->"input".equals(e.name)&&"password".equalsIgnoreCase(e.a.get("type"))&&!e.hidden()).isEmpty())return reject("login-form");
        // Same pagination controls as the actual WebView fixture. Decorative empty
        // pager wrappers aren't evidence of another page. Enabled page links are.
        for(Element e:root.find(e->"a".equals(e.name)||"button".equals(e.name))){
            if(e.disabled())continue;
            if(e.text().matches("(?i)^(下一页|加载更多|查看更多|Next|Load more)(?:\\s*[>»›])?$"))return reject("pagination");
            if(e.has("next")||e.has("page-next")||e.has("pagination-next")||e.has("pager-next"))return reject("pagination");
            if(e.ancestor(x->x.has("pagination")||x.has("pageDiv")||x.has("page-list"))!=null)return reject("pagination");
        }
        for(Element e:root.find(e->e.has("pagination")||e.has("pageDiv")||e.has("page-list")))
            if(!e.hidden()&&!e.text().isBlank()&&!e.text().matches("1"))return reject("pagination");
        List<Element> containers=root.find(e->(e.has("work-list")||e.has("stu-work-list"))&&!e.hidden());
        for(Element e:containers)if(!e.closed||e.ambiguous)return reject("container-incomplete");
        // The live DOM script selects all visible li with .work-icon. The reference
        // also recognizes actual data links, goTask rows, and work-list wrappers.
        // Do not require an arbitrary particular container tag/parent structure.
        List<Element> visibleLi=root.find(e->"li".equals(e.name)&&!e.hidden());
        List<Element> entries=new ArrayList<>();
        for(Element li:visibleLi){
            boolean icon=!li.find(e->e.has("work-icon")&&!e.hidden()).isEmpty();
            boolean data=li.a.containsKey("data")&&taskId(source,responseUrl,li.a.get("data"))!=null;
            boolean action=li.a.getOrDefault("onclick","").contains("goTask");
            boolean inContainer=li.ancestor(e->containers.contains(e))!=null;
            boolean linked=!li.find(e->"a".equals(e.name)&&!e.hidden()&&taskId(source,responseUrl,e.a.get("href"))!=null).isEmpty();
            if(icon||data||action||inContainer&&linked)entries.add(li);
            else if(inContainer&&!li.text().isBlank()&&!empty(li.text()))return reject("unrecognized-list-row");
        }
        if(entries.isEmpty()){
            // Exactly the visible empty phrase and no work rows. If a recognized
            // container exists, the message must be within it; otherwise require
            // a complete body from the already bound official homework list URL.
            List<Element> scope=new ArrayList<>(containers);
            if(scope.isEmpty())scope=root.find(e->"body".equals(e.name)&&e.closed&&!e.hidden());
            for(Element e:scope){
                if(empty(e.text()))return accept(new ListResult(List.of(),true));
                for(Element marker:e.find(x->Set.of("div","p","span","li").contains(x.name)))
                    if(!marker.hidden()&&empty(marker.text())&&marker.closed)return accept(new ListResult(List.of(),true));
            }
            return reject("no-confirmed-rows");
        }
        List<Row> rows=new ArrayList<>();Set<String> ids=new HashSet<>(),taskIds=new HashSet<>();
        for(Element li:entries){
            if(!li.closed||li.ambiguous||li.parent==null||li.parent!=root&&!li.parent.closed)return reject("row-incomplete");
            if(!li.find(e->"li".equals(e.name)&&!e.hidden()).isEmpty())return reject("nested-rows");
            if(!li.find(e->e.ambiguous).isEmpty())return reject("row-ambiguous");
            String title=firstText(li,"overHidden2","title","item-title"),status=firstText(li,"status","state"),time=firstText(li,"time","end-time","status-time","date");
            String label=li.a.getOrDefault("aria-label","").trim();
            int sep=label.lastIndexOf(';');
            if(sep>0&&sep+1<label.length()){
                String labelTitle=label.substring(0,sep).trim(),labelStatus=label.substring(sep+1).trim();
                if(statusLabel(labelStatus)){
                    if(title!=null&&!title.isBlank()&&!normalize(title).equals(normalize(labelTitle)))return reject("title-conflict");
                    if(status!=null&&!status.isBlank()&&!normalize(status).equals(normalize(labelStatus)))return reject("status-conflict");
                    if(title==null||title.isBlank())title=labelTitle;
                    if(status==null||status.isBlank())status=labelStatus;
                }
            }
            String data=li.a.get("data"),task=taskId(source,responseUrl,data);
            boolean hasData=data!=null&&!data.isBlank();
            List<Element> taskLinks=li.find(e->"a".equals(e.name)&&!e.hidden()&&taskId(source,responseUrl,e.a.get("href"))!=null);
            Set<String> linkIds=new HashSet<>();for(Element link:taskLinks)linkIds.add(taskId(source,responseUrl,link.a.get("href")));
            if(linkIds.size()>1)return reject("task-link-conflict");
            if(task==null&&hasData)return reject("task-data-identity");
            if(task==null&&linkIds.size()==1)task=linkIds.iterator().next();
            if(task!=null&&!linkIds.isEmpty()&&!linkIds.contains(task))return reject("task-link-conflict");
            if(task==null&&!li.find(e->e.has("work-icon")&&!e.hidden()).isEmpty()&&!hasData&&linkIds.isEmpty()){
                // Same visible title identity used by the live WebView when an
                // official icon row has no numeric data link.
            }else if(task==null)return reject("task-id-missing");
            if(task!=null&&!taskIds.add(task))return reject("task-id-duplicate");
            if((title==null||title.isBlank())&&taskLinks.size()==1)title=taskLinks.get(0).text();
            if(title==null||title.isBlank()||title.length()>500)return reject("title-missing");
            if(status==null||status.isBlank()||status.length()>80)return reject("status-missing");
            String id=task!=null&&hasData&&exactWorkId(responseUrl,data)?task:title;
            if(!ids.add(id))return reject("row-id-duplicate");
            CxDirectWorkDeadline.Value due=deadline(li,responseDate);
            rows.add(new Row(id,title,status,due.date(),due.estimated()));
        }
        return accept(new ListResult(List.copyOf(rows),false));
    }    private static CxDirectWorkDeadline.Value deadline(Element row,java.time.Instant responseDate){
        List<String> typed=new ArrayList<>(),times=new ArrayList<>(),texts=new ArrayList<>();
        List<Element> elements=new ArrayList<>();elements.add(row);elements.addAll(row.find(e->true));
        for(Element e:elements){
            if(e.visuallyHidden()&&!"input".equals(e.name))continue;
            for(var a:e.a.entrySet())if(CxDirectWorkDeadline.deadlineAttribute(a.getKey()))typed.add(a.getValue());
            if("input".equals(e.name)&&(CxDirectWorkDeadline.deadlineAttribute(e.a.getOrDefault("name",""))||CxDirectWorkDeadline.deadlineAttribute(e.a.getOrDefault("id",""))))
                typed.add(e.a.getOrDefault("value",""));
            if(!e.visuallyHidden()){
                String aria=e.a.get("aria-label");if(aria!=null)texts.add(aria);
                boolean exact=false,generic=false;
                for(String c:e.a.getOrDefault("class","").split("\\s+")){
                    exact|=CxDirectWorkDeadline.explicitTimeClass(c);generic|=CxDirectWorkDeadline.genericTimeClass(c);}
                if(generic){String text=e.deadlineText(),hint=e.a.get("title");times.add(text);if(hint!=null)times.add(hint);
                    if(exact){typed.add(text);if(hint!=null)typed.add(hint);}
                    else if(hint!=null&&(text.contains("剩余")||text.contains("截止")||text.toLowerCase(Locale.ROOT).contains("deadline")))typed.add(hint);}
            }
        }
        texts.add(row.deadlineText());
        return CxDirectWorkDeadline.extract(typed,times,texts,responseDate);
    }
    static final String GLOBAL_WORK="https://mooc1-api.chaoxing.com/work/stu-work";
    private record GlobalIdentity(String work, boolean strong){}
    private static GlobalIdentity globalIdentity(String source,String raw){
        Identity i=courseIdentity(source);if(i==null||raw==null||raw.length()>4096)return null;
        try{
            URI u=URI.create(GLOBAL_WORK).resolve(raw);
            if(!"https".equals(u.getScheme())||u.getRawUserInfo()!=null||u.getRawFragment()!=null||u.getHost()==null||(u.getPort()!=-1&&u.getPort()!=443))return null;
            String host=u.getHost().toLowerCase(Locale.ROOT),path=u.getRawPath();
            boolean mobile=host.equals("mooc1-api.chaoxing.com")&&"/mooc-ans/android/mtaskmsgspecial".equals(path);
            if(!mobile&&!(HOSTS.contains(host)&&(TASK_PATHS.contains(path)||"/work/task".equals(path))))return null;
            Map<String,String> q=query(u);if(q==null||!i.course.equals(q.get("courseid")))return null;
            if((q.containsKey("classid")||q.containsKey("clazzid"))&&!i.clazz.equals(clazz(q)))return null;
            if(q.containsKey("cpi")&&!i.cpi.equals(q.get("cpi")))return null;
            String work=mobile?q.get("taskrefid"):q.get("workid");
            if(!numeric(work)||mobile&&!"work".equals(q.get("type")))return null;
            return new GlobalIdentity(work,i.clazz.equals(clazz(q))||i.cpi.equals(q.get("cpi")));
        }catch(RuntimeException bad){return null;}
    }
    /** Enrich only verified assignments in a currently matched course. This never
     * creates a new assignment/status or declares a global list complete. */
    static ListResult enrichGlobal(String source,ListResult known,String html,java.time.Instant serverDate){
        if(known==null||known.rows().isEmpty()||html==null||html.length()>MAX_HTML)return known;
        Element root=tree(html);if(root==null)return known;
        Map<String,Row> ids=new HashMap<>(),titles=new HashMap<>();Set<String> duplicateTitles=new HashSet<>();
        for(Row row:known.rows()){
            if(numeric(row.id()))ids.put(row.id(),row);
            if(titles.put(row.title(),row)!=null)duplicateTitles.add(row.title());
        }
        Map<String,CxDirectWorkDeadline.Value> dates=new HashMap<>();Set<String> ambiguous=new HashSet<>();
        for(Element li:root.find(e->"li".equals(e.name)&&!e.visuallyHidden()&&e.closed)){
            GlobalIdentity identity=globalIdentity(source,li.a.get("data"));
            if(identity==null){List<Element> links=li.find(e->"a".equals(e.name)&&globalIdentity(source,e.a.get("href"))!=null);
                if(links.size()==1)identity=globalIdentity(source,links.get(0).a.get("href"));}
            if(identity==null||li.ambiguous)continue;
            Row match=ids.get(identity.work);
            // A title identity has no provider work ID, so require stronger
            // course/class binding and exact unique title, not a substring.
            if(match==null&&identity.strong){
                String title=firstText(li,"overHidden2","title","item-title");
                if(title==null){List<Element> options=li.find(e->"option".equals(e.a.get("role")));
                    if(options.size()==1){List<Element> p=options.get(0).find(e->"p".equals(e.name)&&!e.visuallyHidden());if(p.size()==1)title=p.get(0).deadlineText();}}
                if(title!=null&&!duplicateTitles.contains(title)){Row byTitle=titles.get(title);if(byTitle!=null&&!numeric(byTitle.id()))match=byTitle;}
            }
            if(match==null||!match.date().isBlank()&&!match.deadlineEstimated())continue;
            CxDirectWorkDeadline.Value due=deadline(li,serverDate);if(due.date().isBlank())continue;
            CxDirectWorkDeadline.Value previous=dates.putIfAbsent(match.id(),due);
            if(previous!=null&&!previous.equals(due))ambiguous.add(match.id());
        }
        List<Row> rows=new ArrayList<>();for(Row row:known.rows()){
            CxDirectWorkDeadline.Value due=ambiguous.contains(row.id())?null:dates.get(row.id());
            if(due!=null&&(row.date().isBlank()||row.deadlineEstimated()&&!due.estimated()))rows.add(new Row(row.id(),row.title(),row.status(),due.date(),due.estimated()));else rows.add(row);
        }
        return new ListResult(List.copyOf(rows),known.explicitEmpty(),known.partial());
    }
    /** Best-effort global fallback only when the official per-course list was not
     * complete. Requires exact current enrolled course plus class/cpi and numeric
     * assignment ID; never assumes this is the complete list or reports empty. */
    static ListResult globalPartial(String source,String html,java.time.Instant serverDate){
        if(courseIdentity(source)==null||html==null||html.length()>MAX_HTML)return null;
        Element root=tree(html);if(root==null)return null;
        Map<String,Row> accepted=new LinkedHashMap<>();Set<String> duplicates=new HashSet<>();
        for(Element li:root.find(e->"li".equals(e.name)&&!e.visuallyHidden()&&e.closed&&!e.ambiguous)){
            GlobalIdentity identity=globalIdentity(source,li.a.get("data"));
            if(identity==null){List<Element> links=li.find(e->"a".equals(e.name)&&globalIdentity(source,e.a.get("href"))!=null);
                if(links.size()==1)identity=globalIdentity(source,links.get(0).a.get("href"));}
            if(identity==null||!identity.strong)continue;
            String title=firstText(li,"overHidden2","title","item-title"),status=firstText(li,"status","state");
            List<Element> options=li.find(e->"option".equals(e.a.get("role")));
            if(options.size()==1){
                Element option=options.get(0);List<Element> titles=option.find(e->"p".equals(e.name)&&e.parent==option&&!e.visuallyHidden());
                List<Element> spans=option.find(e->"span".equals(e.name)&&e.parent==option&&!e.visuallyHidden());
                if((title==null||title.isBlank())&&titles.size()==1)title=titles.get(0).deadlineText();
                if((status==null||status.isBlank())&&!spans.isEmpty()&&statusLabel(spans.get(0).deadlineText()))status=spans.get(0).deadlineText();
            }
            List<Element> aria=new ArrayList<>();aria.add(li);aria.addAll(li.find(e->e.a.containsKey("aria-label")&&!e.visuallyHidden()));
            boolean conflict=false;
            for(Element e:aria){
                String label=e.a.getOrDefault("aria-label","");
                Matcher match=Pattern.compile("作业名称\\s*[:：]?\\s*(.+?)\\s*作业状态\\s*[:：]?\\s*(.+?)\\s*课程").matcher(label);
                if(!match.find())continue;
                String t=match.group(1).trim(),st=match.group(2).trim();
                if(!statusLabel(st))continue;
                if(title!=null&&!title.isBlank()&&!normalize(title).equals(normalize(t))||status!=null&&!status.isBlank()&&!normalize(status).equals(normalize(st))){conflict=true;break;}
                if(title==null||title.isBlank())title=t;if(status==null||status.isBlank())status=st;
            }
            if(conflict||title==null||title.isBlank()||title.length()>500||title.endsWith("...")||title.endsWith("…")||status==null||!statusLabel(status))continue;
            CxDirectWorkDeadline.Value due=deadline(li,serverDate);
            Row row=new Row(identity.work,title,status,due.date(),due.estimated());
            if(accepted.putIfAbsent(identity.work,row)!=null)duplicates.add(identity.work);
        }
        duplicates.forEach(accepted::remove);
        return accepted.isEmpty()?null:new ListResult(List.copyOf(accepted.values()),false,true);
    }
    private static String normalize(String value){return value.replaceAll("\\s+","").toLowerCase(Locale.ROOT);}
    private static boolean statusLabel(String text){return text.matches("(?i)^(已交|已提交|已交付|待批阅|已批阅|已完成|未交|未提交|待提交|未完成|已截止|已过期|已逾期|已结束|submitted|to be reviewed|reviewed|completed|to be marked|not submitted|unsubmitted|to be submitted)$");}
    private static boolean exactWorkId(String response,String raw){
        try{String q=URI.create(response).resolve(raw).getRawQuery();if(q==null)return false;for(String item:q.split("&")){int at=item.indexOf('=');if(at>0&&"workId".equals(urlDecode(item.substring(0,at)))&&numeric(urlDecode(item.substring(at+1))))return true;}}
        catch(RuntimeException ignored){}return false;
    }
    private static String taskId(String source,String response,String raw){
        Identity i=courseIdentity(source);if(i==null||raw==null||raw.length()>4096)return null;
        try{
            URI u=safe(URI.create(response).resolve(raw).toString());if(u==null||!TASK_PATHS.contains(u.getRawPath()))return null;
            Map<String,String> q=taskQuery(u);if(q==null||!numeric(q.get("workid")))return null;
            // The list request has an exact identity; a row may omit the
            // redundant course/class, but any supplied identity must match.
            if(q.containsKey("courseid")&&!i.course.equals(q.get("courseid")))return null;
            if((q.containsKey("classid")||q.containsKey("clazzid"))&&!i.clazz.equals(clazz(q)))return null;
            if(q.containsKey("cpi")&&!i.cpi.equals(q.get("cpi")))return null;
            return q.get("workid");
        }catch(RuntimeException bad){return null;}
    }
    private static Map<String,String> taskQuery(URI u){
        Map<String,String> q=new HashMap<>();
        try{if(u.getRawQuery()==null)return q;
            for(String pair:u.getRawQuery().split("&")){
                int at=pair.indexOf('=');if(at<=0)continue;
                String key=urlDecode(pair.substring(0,at)).toLowerCase(Locale.ROOT);
                if(!Set.of("courseid","classid","clazzid","cpi","workid").contains(key))continue;
                if(q.put(key,urlDecode(pair.substring(at+1)))!=null)return null;
            }
            if(q.containsKey("classid")&&q.containsKey("clazzid"))return null;
            return q;
        }catch(RuntimeException bad){return null;}
    }    private static String firstText(Element parent,String... classes){
        for(String klass:classes){
            List<Element> list=parent.find(e->e.has(klass));
            if(list.size()>1)return null;
            if(list.size()==1){Element e=list.get(0);if(e.hidden())return null;String text=e.text();if(!text.isBlank())return text;}
        }
        return null;
    }    private static boolean empty(String s){return s.matches("(?i)^(?:(?:暂无|没有)(?:任何|相关|新的)?作业|还未发布作业|No assignments?|No homework)[。.!]?$");}
    private static String date(String time){
        if(time==null)return "";
        Matcher m=DATE.matcher(time);String last="";int count=0;
        while(m.find()){last=m.group().replace('.','-').replace('/','-');count++;}
        return count==2||(count==1&&Pattern.compile("截止|结束|deadline|due|end time",Pattern.CASE_INSENSITIVE).matcher(time).find())?last:"";
    }
    private static String decode(String raw){
        if(raw==null)return "";
        Matcher m=Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos|nbsp);").matcher(raw);
        StringBuffer b=new StringBuffer();
        while(m.find()){
            String token=m.group(1),v=m.group();
            try{v=switch(token){
                case "amp"->"&";case "lt"->"<";case "gt"->">";case "quot"->"\"";case "apos"->"'";case "nbsp"->" ";
                default->new String(Character.toChars(token.startsWith("#x")?Integer.parseInt(token.substring(2),16):Integer.parseInt(token.substring(1))));
            };}catch(RuntimeException ignored){}
            m.appendReplacement(b,Matcher.quoteReplacement(v));
        }
        return m.appendTail(b).toString();
    }
    private static Map<String,String> firstAttrs(String raw){
        Map<String,String> out=new HashMap<>();Matcher a=ATTR.matcher(raw);
        while(a.find()){String k=a.group(1).toLowerCase(Locale.ROOT);String v=a.group(2)!=null?a.group(2):a.group(3)!=null?a.group(3):a.group(4)!=null?a.group(4):"";out.putIfAbsent(k,decode(v));}
        return out;
    }    private static Map<String,String> attrs(String raw){
        Map<String,String> attrs=new HashMap<>();Matcher a=ATTR.matcher(raw);
        while(a.find()){
            String k=a.group(1).toLowerCase(Locale.ROOT);String v=a.group(2)!=null?a.group(2):a.group(3)!=null?a.group(3):a.group(4)!=null?a.group(4):"";
            String decoded=decode(v),previous=attrs.putIfAbsent(k,decoded);
            if(previous!=null&&!previous.equals(decoded)&&Set.of("class","id","name","data","href","src","aria-label","value","style","hidden","aria-hidden","disabled","aria-disabled").contains(k))return null;
        }
        return attrs;
    }    private static final class Element{
        final String name;final Map<String,String> a;final Element parent;final List<Object> content=new ArrayList<>();boolean closed,ambiguous;
        Element(String name,Map<String,String> a,Element parent){this.name=name;this.a=a;this.parent=parent;}
        Element ancestor(java.util.function.Predicate<Element> test){for(Element e=parent;e!=null;e=e.parent)if(test.test(e))return e;return null;}
        boolean has(String cls){return Arrays.asList(a.getOrDefault("class","").split("\\s+")).contains(cls);}
        boolean visuallyHidden(){return a.containsKey("hidden")||has("hidden")||has("hide")||has("ng-hide")||has("display-none")||has("dn")||has("disnone")||Set.of("template","script","style","noscript").contains(name)
                ||a.getOrDefault("style","").matches("(?is).*(display\\s*:\\s*none|visibility\\s*:\\s*hidden).*")||(parent!=null&&parent.visuallyHidden());}
        boolean hidden(){return visuallyHidden()||"true".equalsIgnoreCase(a.get("aria-hidden"))||(parent!=null&&parent.hidden());}
        String deadlineText(){StringBuilder b=new StringBuilder();appendDeadline(b);return b.toString().replaceAll("[\\s\\u00a0]+"," ").trim();}
        private void appendDeadline(StringBuilder b){if(visuallyHidden())return;for(Object x:content)if(x instanceof String t)b.append(t);else{
            Element el=(Element)x;if(Set.of("br","div","p","li").contains(el.name))b.append(' ');el.appendDeadline(b);}}        boolean disabled(){return a.containsKey("disabled")||"true".equalsIgnoreCase(a.get("aria-disabled"))||has("disabled")||hidden()||(parent!=null&&parent.disabled());}
        List<Element> find(java.util.function.Predicate<Element> predicate){
            List<Element> out=new ArrayList<>();collect(predicate,out);return out;}
        private void collect(java.util.function.Predicate<Element> predicate,List<Element> out){
            for(Object x:content)if(x instanceof Element el){if(predicate.test(el))out.add(el);el.collect(predicate,out);}}
        String text(){StringBuilder b=new StringBuilder();append(b);return b.toString().replaceAll("[\\s\\u00a0]+"," ").trim();}
        private void append(StringBuilder b){if(hidden())return;for(Object x:content)if(x instanceof String t)b.append(t);else {Element el=(Element)x;if(el.name.equals("br"))b.append(' ');el.append(b);}}
    }
    /** Small bounded token tree; malformed/implicit layouts may be rejected. */
    private static Element tree(String html){
        Element root=new Element("#root",Map.of(),null),current=root;
        Matcher m=TOKEN.matcher(html);int at=0,depth=0,elements=0;
        while(m.find()){
            if(m.start()>at)current.content.add(decode(html.substring(at,m.start())));
            at=m.end();String name=m.group(3);if(name==null)continue;
            if(++elements>50000)return null;
            name=name.toLowerCase(Locale.ROOT);
            if("/".equals(m.group(2))){
                Element node=current;int back=0;while(node!=root&&!node.name.equals(name)){node=node.parent;back++;}
                if(node!=root){
                    if(Set.of("ul","ol").contains(node.name))for(Element e=current;e!=node;e=e.parent)if("li".equals(e.name)&&e.parent==node)e.closed=true;
                    node.closed=true;current=node.parent;depth-=back+1;
                }
                continue;
            }
            Map<String,String> attrs=attrs(m.group(4));if(attrs==null)return null;

            Element el=new Element(name,attrs,current);current.content.add(el);
            if(!VOID.contains(name)&&!m.group(4).trim().endsWith("/")){current=el;if(++depth>96)return null;}
        }
        if(at<html.length())current.content.add(decode(html.substring(at)));
        return root;
    }
}
