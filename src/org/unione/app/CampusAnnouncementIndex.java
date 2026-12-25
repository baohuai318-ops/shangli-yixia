package org.unione.app;

import java.net.URI;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.*;

final class CampusAnnouncementIndex {
  static final class Source {
    final String label,url,category;
    Source(String label,String url,String category){this.label=label;this.url=url;this.category=category;}
  }
  static final Source[] SOURCES={
    new Source("学校通知","https://www.usst.edu.cn/tzgg/list.htm",""),
    new Source("教务处 · 公告","https://jwc.usst.edu.cn/zygg/list.htm",""),
    new Source("教务处 · 教学运行","https://jwc.usst.edu.cn/10239/list.htm",""),
    new Source("教务处 · 教学研究","https://jwc.usst.edu.cn/10241/list.htm",""),
    new Source("学生工作部","https://xsc.usst.edu.cn/12862/list.htm",""),
    new Source("总务处","https://zwc.usst.edu.cn/tzgg/list.htm",""),
    new Source("体育教学部","https://tyb.usst.edu.cn/2967/list.htm","2967"),
    new Source("图书馆","https://library.usst.edu.cn/17697/list.htm",""),
    new Source("管理学院","https://bs.usst.edu.cn/tzgg_6310/list.htm",""),
    new Source("材料与化学学院","https://chxy.usst.edu.cn/3679/list.htm",""),
    new Source("基础学部","https://jcxb.usst.edu.cn/18120/list.htm",""),
    new Source("机械工程学院","https://me.usst.edu.cn/tzgg_12289/list.htm",""),
    new Source("光电信息与计算机工程学院","https://oece.usst.edu.cn/11992/list.htm",""),
    new Source("健康科学与工程学院 · 公告","https://jiankang.usst.edu.cn/17918/list.htm",""),
    new Source("健康科学与工程学院 · 通知","https://jiankang.usst.edu.cn/18043/list.htm",""),
    new Source("环境与建筑学院 · 科研","https://sea.usst.edu.cn/1669/list.htm",""),
    new Source("外语学院 · 公告","https://waiyu.usst.edu.cn/5567/list.htm",""),
    new Source("外语学院 · 本科教学","https://waiyu.usst.edu.cn/5554/list.htm",""),
    new Source("外语学院 · 研究生","https://waiyu.usst.edu.cn/5555/list.htm",""),
    new Source("外语学院 · 项目","https://waiyu.usst.edu.cn/5559/list.htm",""),
    new Source("中英国际学院 · 学生管理","https://www.sbc.usst.edu.cn/15838/list.htm",""),
    new Source("人事处 · 新闻公告","https://rsc.usst.edu.cn/11758/list.htm",""),
    new Source("研究生院 · 教学","https://yjs.usst.edu.cn/zxtz/list.htm","7111,10239"),
    new Source("研究生院 · 学位","https://yjs.usst.edu.cn/zxtz_7121/list.htm","7121"),
    new Source("研究生院 · 实践","https://yjs.usst.edu.cn/zxtz_15492/list.htm","15492"),
    new Source("网络信息中心 · 公告","https://net.usst.edu.cn/bmgg/list.htm","6850"),
    new Source("网络信息中心 · 安全公告","https://net.usst.edu.cn/aqgg/list.htm","6853"),
    new Source("创新创业学院 · 公告","https://cxcy.usst.edu.cn/tzgg/list.htm","16856"),
    new Source("创新创业学院 · 竞赛","https://cxcy.usst.edu.cn/jstz/list.htm","16859"),
    new Source("继续教育学院 · 公告","https://jxjy.usst.edu.cn/1250/list.htm","1250"),
    new Source("校友总会 · 公告","https://alumni.usst.edu.cn/tzgg/list.htm","17880"),
    new Source("马克思主义学院 · 党务公告","https://mksxy.usst.edu.cn/2741/list.htm","2741"),
    new Source("东方泛血管器械创新学院 · 公告","https://opic.usst.edu.cn/14662/list.htm","14662"),
    new Source("智能科技学院 · 公告","https://saist.usst.edu.cn/tzgg/list.htm","16114"),
    new Source("留学生办公室 · 公告","https://iso.usst.edu.cn/9513/list.htm","9513"),
    new Source("研究生招生 · 硕士","https://yz.usst.edu.cn/3394/list.htm","3394"),
    new Source("本科招生 · 最新动态","https://zhaoban.usst.edu.cn/zsdt/list.htm","6166"),
    new Source("工会 · 公告","https://gonghui.usst.edu.cn/p1959c1959/list.psp","1959"),
    new Source("环境与建筑学院 · 教务","https://sea.usst.edu.cn/1662/list.htm","1662"),
    new Source("环境与建筑学院 · 学工","https://sea.usst.edu.cn/1684/list.htm","1684")
  };
  static final class Row {
    final String title,url,date,source; final boolean inferred;
    Row(String t,String u,String d,String s,boolean i){title=t;url=u;date=d;source=s;inferred=i;}
  }
  static Pattern p(String s){return Pattern.compile(s,Pattern.CASE_INSENSITIVE|Pattern.DOTALL);}
  private static final Pattern LINKS=p("<a\\b((?:[^<>\\\"']|\\\"[^\\\"]*\\\"|'[^']*')*)>(.*?)</a\\s*>");
  private static final Pattern ITEMS=p("<li\\b([^>]*)>(.*?)</li\\s*>");
  private static final Pattern PATH=p("^(?:/[^/?#]+)*/(20[0-9]{2})/([0-9]{4})/c([0-9]+)a[0-9]+/page\\.(?:htm|psp)$");
  static String attr(String tag,String name){
    Matcher m=p("(?:^|\\s)"+Pattern.quote(name)+"\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))").matcher(tag);
    return m.find()?entities(m.group(1)!=null?m.group(1):m.group(2)!=null?m.group(2):m.group(3)):"";
  }
  static String entities(String s){
    s=s.replace("&nbsp;"," ").replace("&amp;","&").replace("&quot;","\"").replace("&apos;","'").replace("&lt;","<").replace("&gt;",">");
    Matcher m=p("&#(x[0-9a-f]+|[0-9]+);").matcher(s); StringBuffer b=new StringBuffer();
    while(m.find()){String out=m.group();try{String a=m.group(1);int n=a.startsWith("x")?Integer.parseInt(a.substring(1),16):Integer.parseInt(a);if(Character.isValidCodePoint(n))out=new String(Character.toChars(n));}catch(Exception ignored){}m.appendReplacement(b,Matcher.quoteReplacement(out));}
    m.appendTail(b);return b.toString();
  }
  static String clean(String s){return s.replaceAll("(?is)<!--.*?-->|<(script|style|noscript|iframe|form)\\b[^>]*>.*?</\\1\\s*>"," ");}
  static String plain(String h){return entities(clean(h).replaceAll("(?is)<[^>]+>"," ")).replaceAll("\\s+"," ").trim();}
  static String blockText(String h){
    return entities(clean(h).replaceAll("(?is)<br\\b[^>]*>|</(?:p|div|tr|li|h[1-6])\\s*>","\n").replaceAll("(?is)</t[dh]\\s*>","  ").replaceAll("(?is)<[^>]+>",""))
      .replaceAll("[ \\t\\x{00a0}]+"," ").replaceAll("(?m)^ +| +$","").replaceAll("\\n{3,}","\n\n").trim();
  }
  static String classText(String html,String cls){
    Matcher m=p("<([a-z0-9]+)\\b([^>]*)>").matcher(html);
    while(m.find()){String c=attr(m.group(2),"class");if(Arrays.asList(c.split("\\s+")).contains(cls)){String h=element(html,m.start(),m.end(),m.group(1));return plain(h);}}return "";
  }
  static String element(String html,int start,int content,String tag){
    Matcher m=p("</?"+Pattern.quote(tag)+"\\b[^>]*>").matcher(html);m.region(content,html.length());int depth=1;
    while(m.find()){if(m.group().startsWith("</"))depth--;else if(!m.group().endsWith("/>"))depth++;if(depth==0)return html.substring(content,m.start());}
    return "";
  }
  static URI official(String base,String href){
    try {URI u=URI.create(base).resolve(href.trim()); String host=u.getHost(); if(host==null||!host.toLowerCase(Locale.ROOT).endsWith(".usst.edu.cn")||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443)||u.getQuery()!=null||u.getFragment()!=null)return null;
      if("http".equalsIgnoreCase(u.getScheme()))u=URI.create("https://"+u.getRawAuthority()+u.getRawPath()); if(!"https".equalsIgnoreCase(u.getScheme()))return null;return u;
    }catch(Exception ignored){return null;}
  }
  static String article(String base,String href){URI u=official(base,href);return u!=null&&PATH.matcher(u.getPath()).matches()?u.toString():"";}
  static String next(String initial,String current,String html){
    URI root=URI.create(initial);String prefix=root.getPath().substring(0,root.getPath().lastIndexOf('/')+1);
    Matcher a=LINKS.matcher(clean(html));while(a.find()){String word=plain(a.group(2));String cls=attr(a.group(1),"class");if(!(word.equals("下一页")||cls.contains("next")))continue;
      URI u=official(current,attr(a.group(1),"href"));if(u==null||!root.getHost().equalsIgnoreCase(u.getHost())||!u.getPath().matches(Pattern.quote(prefix)+"list[0-9]*\\.(?:htm|psp)")||u.toString().equals(current))continue;return u.toString();
    }return "";
  }
  static String date(String s){
    Matcher m=p("(20[0-9]{2})[-./年]([0-9]{1,2})[-./月]([0-9]{1,2})").matcher(s);
    if(!m.find())return "";try{return LocalDate.of(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3))).toString();}catch(Exception ignored){return "";}
  }
  static String linkDate(String url){Matcher m=PATH.matcher(URI.create(url).getPath());if(!m.matches())return "";return date(m.group(1)+"-"+m.group(2).substring(0,2)+"-"+m.group(2).substring(2));}
  static List<Row> parse(Source source,String page,String html){
    LinkedHashMap<String,Row> rows=new LinkedHashMap<>();
    html=clean(html);Matcher li=ITEMS.matcher(html);
    while(li.find()){String cls=attr(li.group(1),"class");List<String> classes=Arrays.asList(cls.split("\\s+"));if(!classes.contains("news")&&!classes.contains("list_item")&&!classes.contains("kniu_col"))continue;
      String block=li.group(2);String dt=date(classText(block,"news_meta"));
      if(dt.isEmpty())dt=date(classText(block,"news_date")); if(dt.isEmpty())dt=date(classText(block,"Article_PublishDate")); if(dt.isEmpty())dt=date(classText(block,"listcolumn_text23_2"));
      if(dt.isEmpty()){String years=classText(block,"news_years"),days=classText(block,"news_days"); if(years.isEmpty()){years=classText(block,"dYear");days=classText(block,"dDate");} dt=date(years+"-"+days);}
      add(source,page,block,dt,rows);
    }
    if(rows.isEmpty()&&!source.category.isEmpty())add(source,page,html,"",rows);
    return new ArrayList<>(rows.values());
  }
  private static void add(Source source,String page,String html,String dt,Map<String,Row> rows){
    Matcher a=LINKS.matcher(html);while(a.find()){String url=article(page,attr(a.group(1),"href"));if(url.isEmpty())continue;
      Matcher path=PATH.matcher(URI.create(url).getPath());if(!path.matches()||(!source.category.isEmpty()&&!Arrays.asList(source.category.split(",")).contains(path.group(3))))continue;
      String rawTitle=attr(a.group(1),"title"); String title=plain(rawTitle); if(rawTitle.contains("<a ")){String inner=attr(a.group(2).split(">",2)[0],"title");if(!inner.isEmpty())title=plain(inner);} if(title.isEmpty())title=classText(a.group(2),"news_title");if(title.isEmpty())title=classText(a.group(2),"listcolumn_text23_1");if(title.isEmpty())title=plain(a.group(2)); 
      if(title.length()<3||title.length()>250||title.equals("查看详情"))continue;String d=dt.isEmpty()?linkDate(url):dt;if(d.isEmpty())continue;
      rows.putIfAbsent(url,new Row(title,url,d,source.label,dt.isEmpty()));
    }
  }
  static String body(String html){
    html=clean(html);Matcher m=p("<([a-z0-9]+)\\b([^>]*)>").matcher(html);
    while(m.find()){String cls=attr(m.group(2),"class"); if(Arrays.asList(cls.split("\\s+")).contains("wp_articlecontent")||Arrays.asList(cls.split("\\s+")).contains("articlecontent")){
      String s=blockText(element(html,m.start(),m.end(),m.group(1)));if(s.length()>6000)s=s.substring(0,6000)+"\n…（仅展示前6000字）";return s;
    }}return "";
  }
}
