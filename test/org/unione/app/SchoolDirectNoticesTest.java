package org.unione.app;
import org.json.*;
final class SchoolDirectNoticesTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        String url="https://1906.usst.edu.cn/course/42/homework";check(SchoolDirectNotices.requestUrl(url).equals("https://1906.usst.edu.cn/api/courses/42/bulletins"));check(SchoolDirectNotices.requestUrl(url.replace("1906.usst.edu.cn","evil.example"))==null);
        var course=SchoolDirectNotices.validateRoster(new JSONArray("[{\"id\":\"42\",\"course\":\"Math\",\"url\":\""+url+"\"}]")).get(0);
        var result=SchoolDirectNotices.parse(course,"{\"bulletins\":[{\"id\":3,\"title\":\"Important\",\"course_id\":42}]}");check(!result.partial()&&!result.explicitEmpty());check(result.rows().getJSONObject(0).getString("id").equals("42/3"));check(result.rows().getJSONObject(0).getString("course").equals("Math"));
        check(SchoolDirectNotices.parse(course,"{\"bulletins\":[]}").explicitEmpty());
        check(SchoolDirectNotices.parse(course,"{\"bulletins\":[],\"total\":1}").partial());
        check(SchoolDirectNotices.parse(course,"{\"bulletins\":[{\"id\":3,\"title\":\"Wrong course\",\"course_id\":43}]}").partial());
        check(!SchoolDirectNotices.parse(course,"{\"bulletins\":[{\"id\":3,\"title\":\"Duplicate\"},{\"id\":3,\"title\":\"Duplicate\"}]}").explicitEmpty());
        check(SchoolDirectNotices.parse(course,"{\"bulletins\":[{\"id\":3,\"title\":\"Draft\",\"published\":false}]}").explicitEmpty());
        try{SchoolDirectNotices.parse(course,"{\"login\":true}");throw new AssertionError();}catch(JSONException expected){}
        try{SchoolDirectNotices.validateRoster(new JSONArray("[{\"id\":\"99\",\"course\":\"Math\",\"url\":\""+url+"\"}]"));throw new AssertionError();}catch(java.io.IOException expected){}
        System.out.println("SchoolDirectNotices: 12 checks passed");
    }
}
