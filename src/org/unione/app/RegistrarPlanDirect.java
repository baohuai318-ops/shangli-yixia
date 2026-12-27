package org.unione.app;
import org.json.*;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import java.util.regex.*;

/** Based on public GPL-3.0 JwglAcademicParser/JwglClient route and field evidence.
 * Reads an authenticated user's own plan. Category IDs come only from the official
 * tree; own student ID comes only from the authenticated profile label. No write. */
final class RegistrarPlanDirect {
    static final String PROFILE=RegistrarDirect.ORIGIN+"/jwglxt/xsxxxggl/xsgrxxwh_cxXsgrxx.html?gnmkdm=N100801";
    static final String COURSE=RegistrarDirect.ORIGIN+"/jwglxt/xsxy/xsxyqk_cxJxzxjhxfyqKcxx.html?gnmkdm=N105515";
    static final String OTHER=RegistrarDirect.ORIGIN+"/jwglxt/xsxy/xsxyqk_cxJxzxjhxfyqFKcxx.html?gnmkdm=N105515";
    private static final String REF=RegistrarDirect.ORIGIN+"/jwglxt/xsxy/xsxyqk_cxXsxyqkIndex.html?echarts=1&gnmkdm=N105515&layout=default";
    private static final int MAX=4*1024*1024;
    record Node(String id,String parent,String name,double earned,double required,String pass){}
    record Tree(List<Node> leaves,JSONArray modules){}
    private static final Pattern NODE_START=Pattern.compile("<p class='title1' id='p[0-9A-Za-z_-]{1,100}' yxxf='");
    private static final Pattern NODE=Pattern.compile("<p class='title1' id='p([0-9A-Za-z_-]{1,100})' yxxf='([0-9.]*)' yqzdxf='([0-9.]*)' sftg='([01]*)'>\"\\s*\\+\\s*\"([^\"<>]{1,1000}?)&nbsp;");
    private static final Pattern PARENT=Pattern.compile("fxfyqjd_id='([0-9A-Za-z_-]*)'");
    private RegistrarPlanDirect(){}
    static Tree tree(String html)throws Exception{
        if(html==null||html.length()>MAX)throw new IOException("tree_shape");
        Matcher m=NODE.matcher(html),p=PARENT.matcher(html);LinkedHashMap<String,Node> nodes=new LinkedHashMap<>();
        boolean parentFound=p.find();int parentOffset=-1,rawNodes=0;
        // Never publish a partial tree by skipping a malformed node or reusing a parent.
        Matcher start=NODE_START.matcher(html);
        while(start.find()){
            if(!m.region(start.start(),html.length()).lookingAt())throw new IOException("tree_shape");
            String parent=null;
            while(parentFound&&p.start()<m.start()){parent=p.group(1);parentOffset=p.start();parentFound=p.find();}
            if(++rawNodes>768)throw new IOException("tree_shape");
            String earnedText=m.group(2),requiredText=m.group(3),pass=m.group(4);
            if(earnedText.isEmpty()&&requiredText.isEmpty()&&pass.isEmpty())continue;
            if(parent==null||m.start()-parentOffset>3000||earnedText.isEmpty()||requiredText.isEmpty()||!pass.matches("[01]"))throw new IOException("tree_shape");
            double earned=number(earnedText),required=number(requiredText);Node n=new Node(m.group(1),parent,m.group(5).replace("&amp;","&").trim(),earned,required,pass);
            if(n.name().isBlank()||n.name().length()>200)throw new IOException("tree_shape");Node old=nodes.putIfAbsent(n.id(),n);if(old!=null&&!old.equals(n)||nodes.size()>192)throw new IOException("tree_shape");
        }
        if(nodes.size()<2)throw new IOException("tree_shape");Node root=null;Map<String,List<Node>> children=new LinkedHashMap<>();
        for(Node n:nodes.values()){if(n.parent().isEmpty()){if(root!=null)throw new IOException("tree_shape");root=n;}else{if(!nodes.containsKey(n.parent())||n.id().equals(n.parent()))throw new IOException("tree_shape");children.computeIfAbsent(n.parent(),key->new ArrayList<>()).add(n);}}
        if(root==null||!children.containsKey(root.id()))throw new IOException("tree_shape");JSONArray modules=new JSONArray();List<Node> leaves=new ArrayList<>();Set<String> seen=new HashSet<>(),names=new HashSet<>();seen.add(root.id());
        for(Node n:children.get(root.id()))visit(n,1,children,seen,names,modules,leaves);
        if(seen.size()!=nodes.size()||leaves.isEmpty()||leaves.size()>96)throw new IOException("tree_shape");return new Tree(leaves,modules);
    }
    private static double number(String raw)throws IOException{if(!raw.matches("[0-9]{1,4}(?:\\.[0-9]{1,4})?"))throw new IOException("tree_shape");double d=Double.parseDouble(raw);if(d<0||d>1000)throw new IOException("tree_shape");return d;}
    private static void visit(Node n,int depth,Map<String,List<Node>> children,Set<String> seen,Set<String> names,JSONArray out,List<Node> leaves)throws Exception{
        if(depth>8||!seen.add(n.id())||!names.add(n.name()))throw new IOException("tree_shape");out.put(new JSONObject().put("title",n.name()).put("required",n.required()).put("earned",n.earned()).put("left",Math.max(0,n.required()-n.earned())).put("depth",depth));
        List<Node> list=children.get(n.id());if(list==null){leaves.add(n);return;}for(Node child:list)visit(child,depth+1,children,seen,names,out,leaves);
    }
    static String ownId(String html)throws IOException{
        if(html==null||html.length()>MAX)throw new IOException("owner_shape");Matcher labels=Pattern.compile("(?is)<label\\b[^>]*>\\s*学号\\s*[：:]?\\s*</label>").matcher(html);Set<String> ids=new HashSet<>();
        while(labels.find()){
            String section=html.substring(labels.end(),Math.min(html.length(),labels.end()+900));int next=section.toLowerCase(Locale.ROOT).indexOf("<label");if(next>=0)section=section.substring(0,next);
            Matcher tag=Pattern.compile("(?is)<(?:p|span)\\b[^>]*class=['\"][^'\"]*\\bform-control-static\\b[^'\"]*['\"][^>]*>\\s*([0-9]{5,20})\\s*</(?:p|span)>").matcher(section);while(tag.find())ids.add(tag.group(1));
            Matcher input=Pattern.compile("(?is)<input\\b[^>]*\\bvalue=['\"]([0-9]{5,20})['\"][^>]*>").matcher(section);while(input.find())ids.add(input.group(1));
        }
        if(ids.size()!=1)throw new IOException("owner_shape");return ids.iterator().next();
    }
    private static String val(JSONObject o,String... keys){for(String k:keys)for(String key:List.of(k,k.toUpperCase(Locale.ROOT),k.toLowerCase(Locale.ROOT))){Object v=o.opt(key);if(v instanceof Number||v instanceof String){String s=v.toString().trim();if(!s.isEmpty()&&!s.equalsIgnoreCase("null")&&s.length()<=500)return s;}}return "";}
    static JSONArray courses(String raw,Node n)throws Exception{
        if(raw==null||raw.length()>MAX||!raw.trim().startsWith("["))throw new IOException("course_shape");JSONArray in=new JSONArray(raw),out=new JSONArray();if(in.length()>500)throw new IOException("course_shape");
        for(int i=0;i<in.length();i++){
            JSONObject v=in.optJSONObject(i);if(v==null)throw new IOException("course_shape");String name=val(v,"KCMC"),code=val(v,"KCH","KCH_ID"),credit=val(v,"XF","JHXF");if(name.isBlank()||code.isBlank()||!credit.matches("[0-9]{1,2}(?:\\.[0-9]{1,4})?"))throw new IOException("course_shape");
            String state=switch(val(v,"XDZT")){case "1"->"在修";case "2"->"未过";case "3"->"未修";case "4","21"->"已修";case "5","替代","替换"->"替换";default->"";};if(state.isBlank())throw new IOException("course_shape");
            String y=val(v,"XNMC","CJXNMC"),s=val(v,"XQMMC","CJXQMC");String term=y.matches("20[0-9]{2}-20[0-9]{2}")&&s.matches("[12]")?y+"-"+s:"";
            out.put(new JSONObject().put("name",name).put("code",code).put("credit",credit).put("grade",val(v,"CJ","MAXCJ","BFZCJ")).put("studyStatus",state).put("term",term).put("module",n.name()).put("requirement",val(v,"KCXZMC","KCXZ","KCLBMC")));
        }return out;
    }
    /** Litang (GPL-3.0, 9077b61) AcademicApi.fetch: load the authoritative plan tree
     * immediately; fetch costly leaf details only when the student opens the plan. */
    static JSONObject readSummary(Function<String,String> cookies,String baseline,String ua)throws Exception{
        String html=fetch(RegistrarDirect.PLAN,null,cookies,baseline,ua);
        if(html.contains("authserver/login"))throw new IOException("session");
        Tree tree=tree(html);
        return new JSONObject().put("kind","plan").put("rows",new JSONArray()).put("modules",tree.modules()).put("complete",false).put("nativePlanSummary",true);
    }
    static JSONObject read(Function<String,String> cookies,String baseline,String ua)throws Exception{
        // The tree is authoritative even if category course queries fail; mark partial.
        String html=fetch(RegistrarDirect.PLAN,null,cookies,baseline,ua);if(html.contains("authserver")||html.contains("authserver/login"))throw new IOException("session");Tree tree=tree(html);
        JSONArray rows=new JSONArray();boolean complete=true;String student=null;
        try{student=ownId(fetch(PROFILE,null,cookies,baseline,ua));}catch(Exception ignored){complete=false;}
        if(student!=null){
            final String owner=student;ExecutorService pool=Executors.newFixedThreadPool(3);List<Future<JSONArray>> tasks=new ArrayList<>();
            try{
                for(Node n:tree.leaves())tasks.add(pool.submit(()->{Map<String,String> f=new LinkedHashMap<>();f.put("fromXh_id","");f.put("xfyqjd_id",n.id());f.put("xh_id",owner);JSONArray data=courses(fetch(COURSE,f,cookies,baseline,ua),n);if(data.length()==0)data=courses(fetch(OTHER,f,cookies,baseline,ua),n);return data;}));
                long deadline=System.nanoTime()+18_000_000_000L;
                for(Future<JSONArray> task:tasks)try{JSONArray data=task.get(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);for(int i=0;i<data.length();i++)rows.put(data.getJSONObject(i));}catch(Exception ignored){complete=false;}
            }finally{for(Future<?> task:tasks)task.cancel(true);pool.shutdownNow();}
        }
        if(!RegistrarDirect.sessionSame(cookies,baseline))throw new IOException("session");if(rows.length()==0)complete=false;
        return new JSONObject().put("kind","plan").put("rows",rows).put("modules",tree.modules()).put("complete",complete).put("nativePlanSummary",true);
    }
    private static String fetch(String url,Map<String,String> fields,Function<String,String> cookies,String baseline,String ua)throws Exception{
        boolean get=fields==null;if(get?!Set.of(RegistrarDirect.PLAN,PROFILE).contains(url):!Set.of(COURSE,OTHER).contains(url))throw new IOException("route");
        if(!RegistrarDirect.sessionSame(cookies,baseline)||ua==null||ua.contains("\r")||ua.contains("\n"))throw new IOException("session");String scoped=cookies.apply(url);if(scoped==null||scoped.isBlank()||scoped.contains("\r")||scoped.contains("\n")||scoped.length()>32768)throw new IOException("session");
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();try{c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(3000);c.setReadTimeout(get?6500:4000);c.setRequestMethod(get?"GET":"POST");c.setRequestProperty("Cookie",scoped);c.setRequestProperty("User-Agent",ua);c.setRequestProperty("Referer",get?RegistrarDirect.MENU:REF);c.setRequestProperty("Accept",get?"text/html":"application/json, text/javascript, */*; q=0.01");
            if(!get){StringJoiner j=new StringJoiner("&");for(var e:fields.entrySet())j.add(URLEncoder.encode(e.getKey(),"UTF-8")+"="+URLEncoder.encode(e.getValue(),"UTF-8"));byte[] bytes=j.toString().getBytes(StandardCharsets.UTF_8);c.setRequestProperty("X-Requested-With","XMLHttpRequest");c.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8");c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);if(!RegistrarDirect.sessionSame(cookies,baseline))throw new IOException("session");try(OutputStream out=c.getOutputStream()){out.write(bytes);}}
            int status=c.getResponseCode();if(status==500||status==502||status==503||status==504)throw new IOException("temporary_http");if(status!=200||c.getContentLengthLong()>MAX)throw new IOException("http_status");try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;long end=System.nanoTime()+5_000_000_000L;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted()||System.nanoTime()>end||out.size()+n>MAX)throw new IOException("timeout");out.write(b,0,n);}if(!RegistrarDirect.sessionSame(cookies,baseline)||!RegistrarDirect.sameCookies(scoped,cookies.apply(url)))throw new IOException("session");String raw=out.toString(StandardCharsets.UTF_8.name());if(raw.indexOf('\ufffd')>=0)throw new IOException("response_shape");return raw;}
        }finally{c.disconnect();}
    }
}