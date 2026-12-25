package org.unione.app;
import java.util.*;
public class CampusAnnouncementIndexTest {
 static void ok(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 public static void main(String[] args){
   var s=CampusAnnouncementIndex.SOURCES[0];
   String html="<li class='news n1'><div class='news_date'><span class='news_days'>24</span><span class='news_years'>2026-12</span></div><div class='news_title'><a href='/2026/1225/c36a1/page.htm' title='Notice &amp; more'>short</a></div></li>"+
     "<li class='news'><a href='https://evil.usst.edu.cn.example.net/2026/1224/c36a1/page.htm'>BAD</a></li>";
   var rows=CampusAnnouncementIndex.parse(s,s.url,html);
   ok(rows.size()==1,"public article allow-list");
   ok(rows.get(0).title.equals("Notice & more"),"full title and entity");
   ok(rows.get(0).date.equals("2026-12-24")&&!rows.get(0).inferred,"visible date, not link date");
   var s2=new CampusAnnouncementIndex.Source("dept","https://jwc.usst.edu.cn/zygg/list.htm","");
   var nested="<li class='news'><a href='/2026/1218/c1a1/page.htm'><div><div class='news_title'>Important notice</div><div class='summary'>not title</div></div></a></li>";
   rows=CampusAnnouncementIndex.parse(s2,s2.url,nested);
   ok(rows.size()==1&&rows.get(0).title.equals("Important notice")&&rows.get(0).inferred,"nested title/fallback date");
   ok(CampusAnnouncementIndex.next(s.url,s.url,"<a class='next' href='list2.htm'>next</a>").endsWith("/tzgg/list2.htm"),"official pagination");
   ok(CampusAnnouncementIndex.next(s.url,s.url,"<a class='next' href='https://jwc.usst.edu.cn/zygg/list2.htm'>next</a>").isEmpty(),"cross-host pagination rejected");
   ok(CampusAnnouncementIndex.article(s.url,"https://www.usst.edu.cn@evil.net/2026/1224/c36a1/page.htm").isEmpty(),"userinfo spoof rejected");
   ok(CampusAnnouncementIndex.article(s.url,"/2026/1224/c36a1/page.htm?token=a").isEmpty(),"query not persisted");
   ok(CampusAnnouncementIndex.body("<div class='wp_articlecontent'><p>line one</p><script>alert('hidden')</script><div><p>line two</p></div></div><div>unrelated</div>").equals("line one\nline two"),"balanced body and script filtering");
   ok(CampusAnnouncementIndex.body("<div>not an identified official article body</div>").isEmpty(),"no invented fallback");
   var legacy=new CampusAnnouncementIndex.Source("legacy","https://yjs.usst.edu.cn/zxtz/list.htm","7111,10239");
   String malformed="<table><tr><td><a href=\"/2026/1218/c7111a1/page.htm\" title=\"<a href='/2026/1218/c7111a1/page.htm' title='An intact full title'>truncated...</a>\"><a href='/2026/1218/c7111a1/page.htm' title='An intact full title'>truncated...</a></a></td></tr><tr><td><a href='/2026/1224/c999a1/page.htm'>Navigation Article</a></td></tr></table>";
   rows=CampusAnnouncementIndex.parse(legacy,legacy.url,malformed);
   ok(rows.size()==1&&rows.get(0).title.equals("An intact full title"),"legacy WebPlus nested anchor title and category filter");
   var net=new CampusAnnouncementIndex.Source("net","https://net.usst.edu.cn/bmgg/list.htm","6850");
   String list="<li class='list_item i1'><span class='Article_Title'><a href='/2026/1215/c6850a1/page.htm'>A notice</a></span><span class='Article_PublishDate'>2026-12-14</span></li>";
   rows=CampusAnnouncementIndex.parse(net,net.url,list);
   ok(rows.size()==1&&rows.get(0).date.equals("2026-12-14")&&!rows.get(0).inferred,"WebPlus list_item date");
   System.out.println("Announcement parser tests PASS");
 }
}
