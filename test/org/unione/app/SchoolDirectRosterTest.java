package org.unione.app;
import org.json.*;
final class SchoolDirectRosterTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static JSONObject parse(String body)throws Exception{return SchoolDirectRoster.parse(body,new AcademicTerm(2026,1));}
    static final String current="{\"id\":12,\"name\":\"Calculus(2026-2027-1)\",\"course_code\":\"2026-2027-1-C1\"}";
    public static void main(String[] args)throws Exception{
        JSONObject result=parse("{\"courses\":["+current+",{\"id\":13,\"name\":\"Old\",\"course_code\":\"2025-2026-2-C2\"}]}");check(!result.getBoolean("partial"));check(result.getJSONArray("rows").length()==1);JSONObject r=result.getJSONArray("rows").getJSONObject(0);check(r.getString("title").equals("Calculus"));check(r.getString("id").equals("12"));check(r.getString("url").equals("https://1906.usst.edu.cn/course/12/content"));check(r.getString("termEvidence").equals("2026-2027-1"));
        check(parse("{\"courses\":["+current+",{\"id\":14,\"name\":\"Unknown\",\"academic_year\":{\"name\":\"2026-2027\"}}]}").getBoolean("partial"));
        check(parse("{\"courses\":[{\"id\":14,\"name\":\"Conflict (2025-2026-1)\",\"course_code\":\"2026-2027-1-X\"}]}").getJSONArray("rows").length()==0);
        check(parse("{\"courses\":["+current+","+current+"]}").getJSONArray("rows").length()==0);
        check(parse("{\"courses\":[{\"id\":12,\"name\":\"Wrong\",\"course_code\":\"2026-2027-1\",\"is_enrolled\":false}]}").getJSONArray("rows").length()==0);
        check(parse("{\"courses\":[]}").getBoolean("partial"));
        try{parse("{\"login\":true}");throw new AssertionError();}catch(JSONException expected){}
        check(parse("{\"courses\":[{\"id\":0,\"name\":\"Invalid\",\"course_code\":\"2026-2027-1\"}]}").getBoolean("partial"));
        System.out.println("SchoolDirectRoster: 13 checks passed");
    }
}
