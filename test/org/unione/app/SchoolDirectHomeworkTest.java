package org.unione.app;
import org.json.JSONArray;
import org.json.JSONObject;
public final class SchoolDirectHomeworkTest {
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static JSONObject item(int id,String title,boolean submitted)throws Exception{return new JSONObject().put("id",id).put("title",title).put("published",true).put("type","homework").put("submitted",submitted).put("deadline","2026-12-31T12:00:00+08:00");}
    private static String page(int n,int pages,int total,JSONArray items)throws Exception{return new JSONObject().put("page",n).put("pages",pages).put("total",total).put("homework_activities",items).toString();}
    public static void main(String[] args)throws Exception{
        var good=SchoolDirectHomework.parsePage(page(1,1,1,new JSONArray().put(item(7,"作业",true))),1);check(!good.getBoolean("partial"),"valid page");check(good.getJSONArray("rows").getJSONObject(0).getString("status").equals("已交"),"receipt");check(good.getJSONArray("rows").getJSONObject(0).getString("deadline").equals("2026-12-31T04:00:00Z"),"zone");
        var empty=SchoolDirectHomework.aggregate(n->page(1,0,0,new JSONArray()));check(empty.explicitEmpty()&&!empty.partial(),"confirmed empty");
        var unpublished=SchoolDirectHomework.aggregate(n->page(1,1,1,new JSONArray().put(item(10,"Private",false).put("published",false))));check(unpublished.explicitEmpty()&&!unpublished.partial(),"complete unpublished list is empty for student");
        var unknown=SchoolDirectHomework.parsePage(page(1,1,1,new JSONArray().put(item(7,"A",false).put("submitted","true"))),1);check(unknown.getBoolean("partial")&&unknown.getJSONArray("rows").length()==0,"no forged submitted");
        var dup=SchoolDirectHomework.aggregate(n->page(1,1,2,new JSONArray().put(item(1,"A",true)).put(item(2,"A",false))));check(dup.partial()&&dup.rows().length()==0,"duplicate identity rejected");
        var date=SchoolDirectHomework.parsePage(page(1,1,1,new JSONArray().put(item(9,"B",true).put("deadline","2026-02-29T12:00:00Z"))),1);check(date.getBoolean("partial"),"invalid calendar date");
        JSONArray first=new JSONArray();for(int i=0;i<20;i++)first.put(item(i+1,"C"+i,false));
        var multi=SchoolDirectHomework.aggregate(n->n==1?page(1,2,21,first):page(2,2,21,new JSONArray().put(item(21,"D",true))));check(!multi.partial()&&multi.rows().length()==21,"pagination");
        var overlap=SchoolDirectHomework.aggregate(n->n==1?page(1,2,21,first):page(2,2,21,new JSONArray().put(item(21,"C1",true))));check(overlap.partial()&&overlap.rows().length()==19,"cross page duplicate");
        var changed=SchoolDirectHomework.aggregate(n->n==1?page(1,2,21,first):page(2,2,22,new JSONArray().put(item(21,"D",true)).put(item(22,"E",true))));check(changed.partial(),"changed total");
        check(SchoolHomeworkApi.requestUrl("https://1906.usst.edu.cn.evil.example/course/1/homework",1)==null,"off-origin blocked");
        try{SchoolDirectHomework.parsePage("<html>login</html>",1);throw new AssertionError("login not JSON");}catch(org.json.JSONException expected){}
        System.out.println("School direct homework: 12 fixture checks passed");
    }
}