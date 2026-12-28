package org.unione.app;
import org.json.*;
import java.io.*;
import java.net.*;
import java.math.BigDecimal;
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
    record Node(String id,String parent,String name,BigDecimal earned,BigDecimal required,String pass){}
    record Tree(List<Node> leaves,JSONArray modules,JSONObject root,boolean partial,boolean damaged){}
    private record RequirementMirror(String id,String parent,BigDecimal earned,BigDecimal required,String pass){}
    private record EmptyTemplate(String id,String parent,String name){}
    private static final Pattern TAG=Pattern.compile("(?i)<p\\b([^<>]{0,4096})>");
    private static final Pattern ATTR=Pattern.compile("(?i)(?:^|\\s)([a-z][a-z0-9_-]*)\\s*=\\s*(?:'([^']*)'|\"([^\"]*)\")");
    private static final Pattern PARENT=Pattern.compile("(?i)(?<![a-z0-9_-])fxfyqjd_id\\s*=\\s*(['\"])([0-9A-Za-z_-]{0,100})\\1");
    private static final Pattern END=Pattern.compile("(?i)&nbsp;|&#(?:160|x0*a0);|\\x{a0}|</p\\s*>");
    private static final Pattern JOIN=Pattern.compile("([\"'])\\s*\\+\\s*([\"'])");
    private static final Pattern DYNAMIC_ID=Pattern.compile("p?[\"']\\s*\\+\\s*[A-Za-z_$][\\w.$]*\\s*\\+\\s*[\"']");
    private static final Pattern LEGACY_NODE=Pattern.compile("<p class='title1' id='p([0-9A-Za-z_-]{1,100})' yxxf='([0-9.]*)' yqzdxf='([0-9.]*)' sftg='([01]*)'>\"\\s*\\+\\s*\"([^\"&<>]+)&nbsp;");
    private static boolean templateId(String id,String attributes){
        if(DYNAMIC_ID.matcher(id).matches())return true;
        // Generated JS template IDs include quote/concatenation delimiters,
        // sometimes bracket notation. They do not identify actual modules.
        if(id.startsWith("p")&&id.contains("+")&&(id.contains("\"")||id.contains("'")))return true;
        return id.equals("p")&&Pattern.compile("(?i)\\bid\\s*=\\s*(['\"])p\\1\\s*\\+").matcher(attributes).find();
    }
    private static boolean planAttributes(Map<String,String> a){
        return a.containsKey("yxxf")||a.containsKey("yqzdxf")||a.containsKey("sftg");
    }
    private static boolean explicitValues(Map<String,String> a){
        return !a.getOrDefault("yxxf","").isBlank()||!a.getOrDefault("yqzdxf","").isBlank()||!a.getOrDefault("sftg","").isBlank();
    }
    private static String title(String html,int start)throws IOException{
        Matcher end=END.matcher(html).region(start,Math.min(html.length(),start+1100));
        if(!end.find())throw new IOException("plan_title");
        String literal=html.substring(start,end.start()).trim();
        if(literal.startsWith("\\\"")||literal.startsWith("\\'"))literal=unquote(literal);
        // Join literal strings only. Never evaluate variables, expressions or HTML.
        if(literal.startsWith("\"")||literal.startsWith("'")){
            Matcher join=JOIN.matcher(literal);
            if(!join.lookingAt())throw new IOException("plan_title");
            char quote=join.group(2).charAt(0);
            StringBuilder name=new StringBuilder();
            for(int i=join.end();i<literal.length();){
                char ch=literal.charAt(i);
                if(ch=='\\'&&i+1<literal.length()&&"'\"\\".indexOf(literal.charAt(i+1))>=0){
                    name.append(literal.charAt(i+1));i+=2;
                }else if(ch==quote){
                    join.region(i,literal.length());
                    if(!join.lookingAt())throw new IOException("plan_title");
                    quote=join.group(2).charAt(0);i=join.end();
                }else{name.append(ch);i++;}
            }
            literal=name.toString();
        }
        if(literal.contains("<")||literal.contains(">")||literal.contains("$"+"{")||literal.contains("'+")||literal.contains("\"+"))throw new IOException("plan_title");
        String label=literal.replace("&quot;","\"").replace("&#39;","'").replace("&apos;","'")
                .replace("&lt;","<").replace("&gt;",">").replace("&amp;","&").trim();
        if(label.isBlank()||label.length()>200)throw new IOException("plan_title");
        return label;
    }
    private static String unquote(String input){
        return input.replace("\\\"","\"").replace("\\'","'");
    }

    private RegistrarPlanDirect(){}
    private static String parent(String html,int previous,int start)throws IOException{
        String context=unquote(html.substring(Math.max(previous,start-3000),start));
        // Only the current list item may supply a parent. Never borrow a sibling's marker.
        int li=context.toLowerCase(Locale.ROOT).lastIndexOf("<li");
        Matcher m=PARENT.matcher(li<0?context:context.substring(li));
        if(!m.find())throw new IOException("plan_parent");
        String value=m.group(2);
        if(m.find())throw new IOException("plan_parent");
        return value;
    }
    private static BigDecimal number(String raw)throws IOException{
        if(raw==null||raw.isEmpty()||raw.equalsIgnoreCase("null")||raw.equals("--"))return null;
        // The official renderer can emit equivalent decimals with trailing zeroes,
        // a leading decimal point, or more than four fractional digits. Parse the
        // actual value without rounding or filling unknowns, retaining the same
        // nonnegative credit range and a bounded literal grammar.
        if(raw.length()>64||!raw.matches("(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)"))throw new IOException("plan_number");
        java.math.BigDecimal exact=new java.math.BigDecimal(raw);
        if(exact.signum()<0||exact.compareTo(java.math.BigDecimal.valueOf(1000))>0)throw new IOException("plan_number");
        return exact.stripTrailingZeros();
    }
    // The official tree can repeat a module with requirements only in one
    // occurrence and earned/pass values in another. Combine only records whose
    // identity and all actually present values agree; never invent a value.
    private static Node mergeNode(Node left,Node right)throws IOException{
        if(!left.id().equals(right.id())||!left.parent().equals(right.parent())||!left.name().equals(right.name()))throw new IOException("plan_conflict");
        if(left.earned()!=null&&right.earned()!=null&&!left.earned().equals(right.earned())
                ||left.required()!=null&&right.required()!=null&&!left.required().equals(right.required())
                ||!left.pass().isEmpty()&&!right.pass().isEmpty()&&!left.pass().equals(right.pass()))throw new IOException("plan_conflict");
        return new Node(left.id(),left.parent(),left.name(),
                left.earned()!=null?left.earned():right.earned(),
                left.required()!=null?left.required():right.required(),
                !left.pass().isEmpty()?left.pass():right.pass());
    }
    private static JSONObject progress(Node n)throws JSONException{
        JSONObject row=new JSONObject().put("moduleId",n.id());
        if(!n.pass().isEmpty())row.put("passed","1".equals(n.pass()));
        if(n.required()!=null)row.put("required",n.required().doubleValue());
        if(n.earned()!=null)row.put("earned",n.earned().doubleValue());
        if(n.required()!=null&&n.earned()!=null)row.put("left",n.required().subtract(n.earned()).max(BigDecimal.ZERO).doubleValue());
        return row;
    }
    static Tree tree(String html)throws Exception{return tree(html,false);}
    static Tree syncTree(String html)throws Exception{
        // Start with the exact pre-0.7.7 canonical first-party renderer.
        // Alternate HTML/JS templates serve different purposes, and must not
        // be treated as contradictory authoritative rows for this path.
        try{return legacyTree(html);}catch(Exception legacy){
            try{return tree(html,true);}catch(Exception modern){
                throw RegistrarDirect.planRouteFailure(legacy,modern);
            }
        }
    }
    /** The original 0.7.6 reader: only literal, complete canonical records
     * supply identity, labels and credit values. Empty templates and alternate
     * rendering templates are never data. Every canonical duplicate must agree,
     * and every canonical node must belong to the same verified connected tree.
     * Keeps the original result shape with the newer stable module IDs. */
    private static Map<String,Node> legacyNodes(String html)throws Exception{
        if(html==null||html.length()>MAX)throw new IOException("tree_shape");
        Matcher m=LEGACY_NODE.matcher(html);
        Map<String,Node> nodes=new LinkedHashMap<>();
        int previous=0,rows=0;Node prior=null;
        while(m.find()){
            if(++rows>1536)throw new IOException("plan_nodes");
            int last=previous;previous=m.end();
            String earned=m.group(2),required=m.group(3),pass=m.group(4);
            if(earned.isEmpty()&&required.isEmpty()&&pass.isEmpty()){prior=null;continue;}
            if(earned.isEmpty()||required.isEmpty()||!pass.matches("[01]"))throw new IOException("plan_parent");
            String parent;
            try{parent=parent(html,last,m.start());}
            catch(IOException missing){
                // Only a duplicate of this same node in the same list item can
                // share a marker. An adjacent item must carry its own parent.
                if(prior==null||!prior.id().equals(m.group(1))||m.start()-last>3000)throw missing;
                String gap=html.substring(last,m.start()).toLowerCase(Locale.ROOT);
                if(gap.contains("<li")||gap.contains("</li")||gap.contains("fxfyqjd_id"))throw missing;
                parent=prior.parent();
            }
            String label=m.group(5).trim();
            if(label.isBlank()||label.length()>200)throw new IOException("plan_title");
            Node n=new Node(m.group(1),parent,label,number(earned),number(required),pass);
            Node old=nodes.putIfAbsent(n.id(),n);
            if(old!=null&&!old.equals(n))throw new IOException("plan_conflict");
            prior=n;
        }
        return nodes;
    }
    private static Tree legacyTree(String html)throws Exception{
        Map<String,Node> nodes=legacyNodes(html);
        // A successful regex match on some nodes is not proof of complete
        // coverage. Let the structured reader parse additional literal IDs,
        // including entities in labels and explicit unknown credit markers.
        Matcher tag=TAG.matcher(html);
        int previous=0;
        while(tag.find()){
            String attrs=unquote(tag.group(1));
            Matcher attr=ATTR.matcher(attrs);
            Map<String,String> values=new HashMap<>();
            while(attr.find())values.put(attr.group(1).toLowerCase(Locale.ROOT),
                    (attr.group(2)==null?attr.group(3):attr.group(2)).trim());
            String id=values.getOrDefault("id","");
            int last=previous;
            if(!planAttributes(values))continue;
            previous=tag.end();
            if(!id.matches("p[0-9A-Za-z_-]{1,100}")||nodes.containsKey(id.substring(1))||templateId(id,attrs))continue;
            // A detached unknown-value template is not a curriculum node.
            // A connected blank module is real hierarchy and must be read.
            boolean known=number(values.get("yxxf"))!=null||number(values.get("yqzdxf"))!=null||
                    !Set.of("","null","--").contains(values.getOrDefault("sftg","").toLowerCase(Locale.ROOT));
            String parentId="";
            try{parentId=parent(html,last,tag.start());}catch(IOException ignored){}
            if(known||nodes.containsKey(parentId))throw new IOException("plan_nodes");
        }
        if(nodes.size()<2||nodes.size()>384)throw new IOException("plan_nodes");
        Node root=null;Map<String,List<Node>> children=new LinkedHashMap<>();
        for(Node n:nodes.values()){
            if(n.parent().isEmpty()){if(root!=null)throw new IOException("plan_roots");root=n;}
            else{if(!nodes.containsKey(n.parent())||n.id().equals(n.parent()))throw new IOException("plan_graph");children.computeIfAbsent(n.parent(),k->new ArrayList<>()).add(n);}
        }
        if(root==null||!children.containsKey(root.id()))throw new IOException("plan_roots");
        JSONArray modules=new JSONArray();List<Node> leaves=new ArrayList<>();Set<String> seen=new HashSet<>();seen.add(root.id());
        for(Node n:children.get(root.id()))visit(n,1,children,seen,modules,leaves);
        if(seen.size()!=nodes.size()||leaves.isEmpty())throw new IOException("plan_graph");
        return new Tree(leaves,modules,progress(root),false,false);
    }
    // The reader can expose an explicitly partial snapshot. Strict callers never accept a damaged tree.
    private static Tree tree(String html,boolean recover)throws Exception{
        if(html==null||html.length()>MAX)throw new IOException("tree_shape");
        Matcher tag=TAG.matcher(html);
        Map<String,Node> nodes=new LinkedHashMap<>();
        Map<String,Node> canonical=Map.of();
        if(recover)try{canonical=legacyNodes(html);nodes.putAll(canonical);}catch(Exception ignored){}
        Set<String> rejected=new HashSet<>(),templates=new HashSet<>();
        List<RequirementMirror> mirrors=new ArrayList<>();
        List<EmptyTemplate> emptyTemplates=new ArrayList<>();
        int previous=0,rawNodes=0;
        boolean partial=false;String firstProblem=null;
        while(tag.find()){
            String attributes=unquote(tag.group(1));
            Matcher attr=ATTR.matcher(attributes);
            Map<String,String> a=new HashMap<>();boolean duplicate=false;
            while(attr.find()){
                String value=attr.group(2)==null?attr.group(3):attr.group(2);
                if(a.putIfAbsent(attr.group(1).toLowerCase(Locale.ROOT),value.trim())!=null)duplicate=true;
            }
            boolean title=Arrays.asList(a.getOrDefault("class","").split("\\s+")).contains("title1");
            // A title1 styling class is not by itself curriculum data.
            if(!planAttributes(a))continue;
            if(++rawNodes>1536)throw new IOException("tree_shape");
            String id=a.getOrDefault("id","");int last=previous;previous=tag.end();
            if(templateId(id,attributes))continue;
            if(!id.matches("p[0-9A-Za-z_-]{1,100}")){
                if(!explicitValues(a))continue;
                partial=true;if(firstProblem==null)firstProblem="plan_id";continue;
            }
            id=id.substring(1);
            // Same-ID decorative renderers cannot erase a separately parsed
            // canonical node. Conflicting canonical records fail legacyNodes.
            if(canonical.containsKey(id))continue;
            try{
                if(!title||duplicate)throw new IOException("plan_attrs");
                String parent=parent(html,last,tag.start());
                BigDecimal earned=number(a.get("yxxf")),required=number(a.get("yqzdxf"));
                String pass=a.getOrDefault("sftg","");
                if(pass.equalsIgnoreCase("null"))pass="";
                if(!pass.matches("[01]?"))throw new IOException("plan_pass");
                boolean emptyTemplate=earned==null&&required==null&&pass.isEmpty();
                String label;
                try{label=title(html,tag.end());}catch(IOException unrendered){
                    // An alternate rendering may have a literal official ID
                    // but a JS title variable. Do not evaluate it or construct a title. Accept
                    // only when a separately complete node proves the exact identity and values.
                    // The alternate title need not be interpreted at all when the
                    // very same official node has independently verified complete
                    // data and a literal title. Never evaluate the expression or
                    // use its contents as a label.
                    if(emptyTemplate){emptyTemplates.add(new EmptyTemplate(id,parent,null));continue;}
                    if(required!=null||earned!=null||!pass.isEmpty()){
                        mirrors.add(new RequirementMirror(id,parent,earned,required,pass));continue;
                    }
                    throw unrendered;
                }
                if(emptyTemplate){emptyTemplates.add(new EmptyTemplate(id,parent,label));continue;}
                Node n=new Node(id,parent,label,earned,required,pass);
                Node old=nodes.get(id);
                nodes.put(id,old==null?n:mergeNode(old,n));
            }catch(IOException malformed){
                rejected.add(id);partial=true;if(firstProblem==null)firstProblem=RegistrarDirect.failureCode(malformed);
            }
        }
        // 0.7.6 explicitly skipped all-empty placeholders. An alternate rendering
        // can repeat a real node as an empty UI template. Do not let that
        // non-authoritative label invalidate independently complete same-ID data.
        for(EmptyTemplate template:emptyTemplates){
            Node proven=nodes.get(template.id());
            if(proven!=null&&proven.earned()!=null&&proven.required()!=null&&!proven.pass().isEmpty()){
                if(!proven.parent().equals(template.parent())){
                    rejected.add(template.id());partial=true;if(firstProblem==null)firstProblem="plan_conflict";
                }
                continue;
            }
            if(template.name()==null){
                rejected.add(template.id());partial=true;if(firstProblem==null)firstProblem="plan_title";continue;
            }
            Node empty=new Node(template.id(),template.parent(),template.name(),null,null,"");
            try{
                nodes.put(template.id(),proven==null?empty:mergeNode(proven,empty));
                templates.add(template.id());
            }catch(IOException conflict){
                rejected.add(template.id());partial=true;if(firstProblem==null)firstProblem="plan_conflict";
            }
        }
        for(RequirementMirror mirror:mirrors){
            Node n=nodes.get(mirror.id());
            if(n==null||!n.parent().equals(mirror.parent())||n.earned()==null||n.required()==null||n.pass().isEmpty()
                    ||(mirror.required()!=null&&!n.required().equals(mirror.required()))||(mirror.earned()!=null&&!n.earned().equals(mirror.earned()))||(!mirror.pass().isEmpty()&&!n.pass().equals(mirror.pass()))){
                rejected.add(mirror.id());partial=true;if(firstProblem==null)firstProblem=n==null?"plan_title":"plan_conflict";
            }
        }
        for(String id:rejected)nodes.remove(id);
        // Ignore only detached, all-empty template placeholders. A connected blank group
        // can itself have children and must never become an invented zero-credit module.
        Set<String> parents=new HashSet<>();
        for(Node n:nodes.values())parents.add(n.parent());
        for(String id:templates){
            Node n=nodes.get(id);
            if(n!=null&&n.earned()==null&&n.required()==null&&n.pass().isEmpty()
                    &&!n.parent().isEmpty()&&!nodes.containsKey(n.parent())&&!parents.contains(id))nodes.remove(id);
        }
        if(nodes.size()<2||nodes.size()>384)throw new IOException(firstProblem==null?"plan_nodes":firstProblem);
        boolean damaged=partial;
        Node root=null;Map<String,List<Node>> children=new LinkedHashMap<>();
        for(Node n:nodes.values()){
            if(n.parent().isEmpty()){
                if(root!=null)throw new IOException("plan_roots");
                root=n;
            }else children.computeIfAbsent(n.parent(),k->new ArrayList<>()).add(n);
            if(!container(n,parents.contains(n.id()))&&(n.earned()==null||n.required()==null||n.pass().isEmpty()))partial=true;
        }
        if(root==null||!children.containsKey(root.id()))throw new IOException(firstProblem==null?"plan_roots":firstProblem);
        JSONArray modules=new JSONArray();List<Node> leaves=new ArrayList<>();Set<String> seen=new HashSet<>();
        seen.add(root.id());
        for(Node child:children.get(root.id()))visit(child,1,children,seen,modules,leaves);
        damaged|=seen.size()!=nodes.size();partial|=damaged;
        if(leaves.isEmpty()||partial&&!recover)throw new IOException(firstProblem==null?"plan_graph":firstProblem);
        return new Tree(leaves,modules,progress(root),partial,damaged);
    }
    private static boolean container(Node n,boolean hasChildren){
        return hasChildren&&n.earned()==null&&n.required()==null&&n.pass().isEmpty();
    }
    private static void visit(Node n,int depth,Map<String,List<Node>> children,Set<String> seen,JSONArray out,List<Node> leaves)throws Exception{
        if(depth>16||!seen.add(n.id()))throw new IOException("plan_graph");
        List<Node> list=children.get(n.id());
        out.put(progress(n).put("container",container(n,list!=null)).put("title",n.name()).put("parentId",n.parent()).put("leaf",list==null).put("depth",depth));
        if(list==null)leaves.add(n);
        else for(Node child:list)visit(child,depth+1,children,seen,out,leaves);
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
    record CoursePage(JSONArray rows,boolean complete){}
    static CoursePage courses(String raw,Node n)throws Exception{
        if(raw==null||raw.length()>MAX)throw new IOException("course_shape");
        raw=RegistrarDirect.clean(raw);
        boolean complete=true;
        JSONArray in,out=new JSONArray();
        if(raw.startsWith("["))in=new JSONArray(raw);
        else if(raw.startsWith("{")){
            RegistrarDirect.ResultPage page=RegistrarDirect.page(raw,500,true);
            in=page.rows();complete=page.complete();
        }else throw new IOException("course_shape");
        if(in.length()>500)throw new IOException("course_shape");
        Map<String,JSONObject> verified=new LinkedHashMap<>();
        Set<String> rejected=new HashSet<>();
        for(int i=0;i<in.length();i++){
            JSONObject item=in.optJSONObject(i);
            String code=item==null?"":val(item,"KCH","KCH_ID");
            if(code.isBlank()){complete=false;continue;}
            if(rejected.contains(code))continue;
            try{
                JSONObject v=item;String name=val(v,"KCMC"),credit=val(v,"XF","JHXF");if(name.isBlank()||number(credit)==null)throw new IOException("course_shape");
                String state=switch(val(v,"XDZT")){case "1"->"在修";case "2"->"未过";case "3"->"未修";case "4","21"->"已修";case "5","替代","替换"->"替换";default->"";};if(state.isBlank())throw new IOException("course_shape");
                String module=val(v,"XFYQJD_ID");
                if(!module.isBlank()&&!module.equals(n.id()))throw new IOException("course_shape");
                String y=val(v,"XNMC","XNMMC","XNM"),s=val(v,"XQMMC","XQMC","XQM");
                if(y.isEmpty()&&s.isEmpty()){y=val(v,"CJXNMC");s=val(v,"CJXQMC");}
                String term="";
                if(RegistrarDirect.thirdTermCode(v))complete=false;
                else if(!y.isEmpty()||!s.isEmpty())try{term=RegistrarDirect.termKey(y,s);}
                catch(IOException unknown){complete=false;}
                JSONObject row=new JSONObject().put("name",name).put("code",code).put("credit",credit).put("grade",val(v,"CJ","MAXCJ","BFZCJ")).put("studyStatus",state).put("term",term).put("module",n.name()).put("moduleId",n.id()).put("requirement",val(v,"KCXZMC","KCXZ","KCLBMC"));
                if(!val(v,"KCH_ID").isEmpty())row.put("courseId",val(v,"KCH_ID"));
                JSONObject prior=verified.putIfAbsent(code,row);
                if(prior!=null&&!prior.toString().equals(row.toString())){
                    // Identical official course rows may format the same credit differently.
                    if(new java.math.BigDecimal(prior.optString("credit")).compareTo(new java.math.BigDecimal(credit))!=0
                            ||!prior.toString().equals(new JSONObject(row.toString()).put("credit",prior.optString("credit")).toString()))throw new IOException("course_shape");
                }
            }catch(IOException invalid){
                complete=false;rejected.add(code);verified.remove(code);
            }
        }
        if(!complete&&verified.isEmpty())throw new IOException("course_shape");
        for(JSONObject row:verified.values())out.put(row);
        return new CoursePage(out,complete);
    }
    private static Map<String,String> structure(JSONArray modules)throws JSONException{
        Map<String,String> result=new HashMap<>();
        if(modules!=null)for(int i=0;i<modules.length();i++){
            JSONObject node=modules.getJSONObject(i);String id=node.optString("moduleId");
            if(id.isBlank()||result.putIfAbsent(id,new JSONArray(List.of(node.optString("parentId"),node.optString("title"),node.optInt("depth"),node.optBoolean("leaf"))).toString())!=null)return Map.of();
        }
        return result;
    }
    private static Map<String,String> leafTitles(JSONArray modules)throws JSONException{
        Map<String,String> result=new HashMap<>();
        for(int i=0;i<modules.length();i++){JSONObject m=modules.getJSONObject(i);if(m.optBoolean("leaf"))result.put(m.optString("moduleId"),m.optString("title"));}
        return result;
    }
    private static boolean belongs(JSONObject row,Map<String,String> leaves){
        String id=row.optString("moduleId"),code=row.optString("code");
        return !code.isBlank()&&leaves.containsKey(id)&&leaves.get(id).equals(row.optString("module"));
    }
    // Only preserve visible cached rows across the same official node structure.
    // Older name-only/changed-structure snapshots are retained locally but never counted or misassigned.
    static void cachePlan(JSONObject data,JSONObject capture)throws JSONException{
        JSONArray modules=capture.getJSONArray("modules"),rows=capture.getJSONArray("rows"),old=data.optJSONArray("modules"),oldRows=data.optJSONArray("plan");
        Map<String,String> currentStructure=structure(modules),leafs=leafTitles(modules);
        if(currentStructure.isEmpty()||leafs.isEmpty())throw new JSONException("plan structure");
        for(int i=0;i<rows.length();i++)if(!belongs(rows.getJSONObject(i),leafs))throw new JSONException("plan module identity");
        // A damaged hierarchy cannot prove which leaves still own older courses.
        // Keep a previous good snapshot intact, or show reachable branches on a first sync.
        if(capture.optBoolean("treePartial")){
            data.put("planTreePartial",true);
            if(old!=null&&old.length()>0&&(!data.optBoolean("partialOnly")||!currentStructure.equals(structure(old)))){
                data.put("plan-preview",new JSONObject().put("modules",modules).put("root",capture.optJSONObject("root")).put("rows",rows));
                return;
            }
            data.put("planVerified",false).put("partialOnly",true);
        }else{
            data.remove("partialOnly");data.remove("planTreePartial");data.remove("plan-preview");
        }
        JSONObject root=capture.optJSONObject("root"),oldRoot=data.optJSONObject("planRoot");
        boolean rootChanged=root!=null&&oldRoot!=null&&!root.toString().equals(oldRoot.toString());
        data.put("planRoot",root);
        boolean exact=!rootChanged&&old!=null&&old.toString().equals(modules.toString()),same=currentStructure.equals(structure(old));
        boolean complete=!capture.optBoolean("treePartial")&&capture.optBoolean("complete"),attempted=capture.optBoolean("detailsAttempted");
        data.put("modules",modules);
        if(complete){data.put("plan",rows).put("planVerified",true);data.remove("plan-retained");return;}
        if(!same&&oldRows!=null&&oldRows.length()>0)data.put("plan-retained",new JSONObject().put("modules",old==null?new JSONArray():old).put("rows",oldRows));
        if(same&&!attempted&&rows.length()==0){
            if(!exact){data.put("planVerified",false);data.remove("updated-plan");}
            return;
        }
        Map<String,JSONObject> retained=new LinkedHashMap<>();
        if(same&&oldRows!=null)for(int i=0;i<oldRows.length();i++){JSONObject r=oldRows.getJSONObject(i);if(belongs(r,leafs))retained.put(r.optString("moduleId")+"/"+r.optString("code"),r);}
        for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);retained.putIfAbsent(r.optString("moduleId")+"/"+r.optString("code"),r);}
        data.put("plan",new JSONArray(retained.values())).put("planVerified",false);data.remove("updated-plan");
    }
    static boolean sectionComplete(String kind,JSONObject value,boolean details){
        if(!"plan".equals(kind))return value.optBoolean("complete");
        return !value.optBoolean("treePartial")&&(value.optBoolean("complete")||!details&&value.optBoolean("nativePlanSummary"));
    }
    static String status(JSONObject row,boolean satisfied){
        if(row.optBoolean("container"))return "分组，具体要求见下属模块";
        if(!row.has("left"))return "学分要求或已获学分待核实";
        if(row.optDouble("left")>0)return "已获缺口 "+formatNumber(row.optDouble("left"))+" 学分";
        if(!row.has("passed"))return "达标状态待核实";
        if(satisfied)return "已修满";
        return row.optBoolean("passed")?"教务标记已达标，子项请按选修规则核对":"学分数量已够，教务尚未标记达标";
    }
    private static String formatNumber(double value){
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
    static String moduleKey(JSONObject item){
        String id=item.optString("moduleId");
        return id.isBlank()?"legacy:"+item.optString("title",item.optString("module")).trim():"id:"+id;
    }
    // Both the timetable and the grade projection look up plan courses by name.
    static Map<String,JSONObject> uniqueCourses(List<JSONObject> rows){
        Map<String,JSONObject> unique=new LinkedHashMap<>();
        Set<String> seen=new HashSet<>();
        for(JSONObject row:rows){
            String name=row.optString("name").trim();
            if(!seen.add(name)||row.optString("moduleId").isBlank())unique.remove(name);
            else unique.put(name,row);
        }
        return unique;
    }
    static String courseKey(JSONObject row){
        String code=row.optString("code").trim();
        return code.isEmpty()?"name:"+row.optString("name").trim():"code:"+code;
    }
    static Map<String,JSONObject> coursesByCode(List<JSONObject> rows){
        Map<String,JSONObject> result=new HashMap<>();
        Set<String> seen=new HashSet<>();
        for(JSONObject row:rows){
            String key=courseKey(row);
            if(!key.startsWith("code:")||row.optString("moduleId").isBlank()||!seen.add(key))result.remove(key);
            else result.put(key,row);
        }
        return result;
    }
    // Official USST general-curriculum catalogue, course 17810001, 2 credits:
    // https://jwc.usst.edu.cn/_upload/article/files/03/ea/6f808c6c4396904f5d062d60c203/2f14f9dc-5fef-4d0b-a4ef-eb00b3c24c36.pdf#page=18
    // The plan's innovation module can be an empty non-course requirement.
    // Use only a verified current schedule record of the exact catalogue course,
    // and a uniquely present official module; this is prospective credit, not
    // an earned credit or an official plan-detail response.
    static JSONObject catalogueStudy(JSONObject course,List<JSONObject> modules,AcademicTerm requested)throws JSONException{
        if(course==null||requested==null||!requested.key().equals(course.optString("term"))
                ||!"大学生创新实验技能培养".equals(course.optString("name").trim())
                ||course.optDouble("credit",-1)!=2d)return null;
        String code=course.optString("code").trim(),id=course.optString("courseId").trim();
        if(!"17810001".equals(code)&&!"17810001".equals(id))return null;
        JSONObject target=null;
        for(JSONObject module:modules)if("创新思维与创业实践".equals(module.optString("title").trim())){
            if(target!=null)return null;
            target=module;
        }
        if(target==null||target.optString("moduleId").isBlank()||target.optDouble("required",-1)!=2d||!target.optBoolean("leaf"))return null;
        return new JSONObject().put("name",course.optString("name")).put("code",code).put("courseId",id)
            .put("credit",2).put("module",target.optString("title")).put("moduleId",target.optString("moduleId"))
            .put("term",requested.key()).put("studyStatus","在修").put("requirement","通识目录匹配 · 待教务认定").put("catalogueProjection",true);
    }
    static boolean matches(JSONObject course,JSONObject plan){
        if(plan==null||!courseKey(course).equals(courseKey(plan))||!course.optString("name").trim().equals(plan.optString("name").trim()))return false;
        String id=course.optString("courseId"),other=plan.optString("courseId");
        return id.isBlank()||other.isBlank()||id.equals(other);
    }
    private static boolean passed(JSONObject row){
        return row.optBoolean("passed")&&row.optDouble("left",Double.POSITIVE_INFINITY)<=0;
    }
    static boolean moduleSatisfied(JSONObject row,List<JSONObject> modules){
        if(!row.optBoolean("container")&&!passed(row))return false;
        int start=modules.indexOf(row),level=row.optInt("depth");
        if(start<0)return false;
        for(int i=start+1;i<modules.size()&&modules.get(i).optInt("depth")>level;i++)if(!modules.get(i).optBoolean("container")&&!passed(modules.get(i)))return false;
        return true;
    }
    static Map<String,String> moduleLabels(List<JSONObject> modules){
        Map<String,Integer> counts=new HashMap<>();
        Map<String,String> labels=new HashMap<>(),paths=new HashMap<>();Set<String> used=new HashSet<>();
        for(JSONObject m:modules)counts.merge(m.optString("title"),1,Integer::sum);
        int position=0;
        for(JSONObject m:modules){
            position++;String name=m.optString("title"),parent=paths.get(m.optString("parentId"));
            String path=parent==null?name:parent+" / "+name;
            String label=counts.get(name)>1?path:name;
            if(!used.add(label)){label=label+"（模块 "+position+"）";used.add(label);}
            String id=m.optString("moduleId");if(!id.isBlank())paths.put(id,path);
            labels.put(moduleKey(m),label);
        }
        return labels;
    }
    /** Litang (GPL-3.0, 9077b61) AcademicApi.fetch: load the authoritative plan tree
     * immediately; fetch costly leaf details only when the student opens the plan. */
    static JSONObject readSummary(Function<String,String> cookies,String baseline,String ua)throws Exception{
        String html=fetch(RegistrarDirect.PLAN,null,cookies,baseline,ua);
        if(html.contains("authserver/login"))throw new IOException("session");
        Tree tree=syncTree(html);
        return summary(tree);
    }
    private static JSONObject summary(Tree tree)throws JSONException{
        return new JSONObject().put("kind","plan").put("rows",new JSONArray()).put("modules",tree.modules())
                .put("root",tree.root()).put("treePartial",tree.partial()).put("complete",false).put("nativePlanSummary",true);
    }
    static JSONObject read(Function<String,String> cookies,String baseline,String ua)throws Exception{
        // The tree is authoritative even if category course queries fail; mark partial.
        String html=fetch(RegistrarDirect.PLAN,null,cookies,baseline,ua);if(html.contains("authserver")||html.contains("authserver/login"))throw new IOException("session");Tree tree=syncTree(html);
        // Never issue detail requests with uncertain leaf IDs. Keep the original bound on network fan-out.
        if(tree.damaged()||tree.leaves().size()>96)return summary(tree).put("detailsAttempted",true);
        JSONArray rows=new JSONArray();boolean complete=!tree.partial();String student=null;
        try{student=ownId(fetch(PROFILE,null,cookies,baseline,ua));}catch(Exception ignored){complete=false;}
        if(student!=null){
            final String owner=student;ExecutorService pool=Executors.newFixedThreadPool(3);List<Future<CoursePage>> tasks=new ArrayList<>();
            try{
                for(Node n:tree.leaves())tasks.add(pool.submit(()->{Map<String,String> f=new LinkedHashMap<>();f.put("fromXh_id","");f.put("xfyqjd_id",n.id());f.put("xh_id",owner);CoursePage data=courses(fetch(COURSE,f,cookies,baseline,ua),n);if(data.rows().length()==0)data=courses(fetch(OTHER,f,cookies,baseline,ua),n);return data;}));
                long deadline=System.nanoTime()+18_000_000_000L;
                for(Future<CoursePage> task:tasks)try{CoursePage page=task.get(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);complete&=page.complete();JSONArray data=page.rows();for(int i=0;i<data.length();i++)rows.put(data.getJSONObject(i));}catch(Exception ignored){complete=false;}
            }finally{for(Future<?> task:tasks)task.cancel(true);pool.shutdownNow();}
        }
        if(!RegistrarDirect.sessionSame(cookies,baseline))throw new IOException("session");if(rows.length()==0)complete=false;
        return summary(tree).put("rows",rows).put("detailsAttempted",true).put("complete",complete);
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