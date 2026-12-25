package org.unione.app;
import java.util.*;
final class CoursePortalReaderTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static void fail(String tab,String id,String data)throws Exception{try{CoursePortalReader.parseSchool(tab,id,data);throw new AssertionError();}catch(java.io.IOException|org.json.JSONException expected){}}
    public static void main(String[] args)throws Exception{
        String course="https://1906.usst.edu.cn/course/42/homework";
        check(CoursePortalReader.schoolUrl(course,"modules").endsWith("/api/courses/42/modules"));
        check(CoursePortalReader.schoolUrl(course,"members").endsWith("/api/course/42/enrollments"));
        check(CoursePortalReader.schoolUrl("https://evil.example/course/42/homework","modules")==null);
        check(CoursePortalReader.schoolUrl(course,"../users")==null);
        check(CoursePortalReader.schoolUrl(course+"?id=43","activities")==null);
        check(CoursePortalReader.parseSchool("bulletins","42","{\"bulletins\":[{\"title\":\"News\",\"content\":\"<p>Read &amp; learn</p><script>not shown</script>\"}]}").get(0).detail().equals("Read & learn"));
        check(CoursePortalReader.parseSchool("modules","42","{\"modules\":[{\"name\":\"hidden\",\"is_hidden\":1},{\"name\":\"shown\",\"is_hidden\":0}]}").size()==1);
        check(CoursePortalReader.parseSchool("activities","42","{\"activities\":[{\"course_id\":42,\"published\":false,\"title\":\"hide\"},{\"course_id\":42,\"published\":true,\"title\":\"show\",\"type\":\"exam\"}]}").size()==1);
        fail("activities","42","{\"activities\":[{\"course_id\":43,\"published\":true,\"title\":\"wrong course\"}]}");
        fail("activities","42","{\"activities\":[{\"course_id\":42,\"title\":\"missing publication\"}]}");
        check(CoursePortalReader.parseSchool("members","42","{\"enrollments\":[{\"user\":{\"name\":\"member\",\"user_no\":\"REDACTED\"},\"roles\":[\"student\"]}]}").stream().noneMatch(r->r.heading().contains("REDACTED")||r.detail().contains("REDACTED")));
        String cx="https://mooc2-ans.chaoxing.com/mycourse/studentcourse?courseid=42&clazzid=43&cpi=44&ut=s";
        check(CoursePortalReader.cxUrl(cx,"exams").equals("https://mooc1.chaoxing.com/mooc-ans/mooc2/exam/exam-list?courseid=42&clazzid=43&personid=44"));
        check(CoursePortalReader.cxUrl(cx.replace("mooc2-ans.chaoxing.com","untrusted.example"),"exams")==null);
        check(CoursePortalReader.parseCx("chapters","<div class=\"chapter_item\" id=\"cur1\" title=\"First &amp; second\"></div>").get(0).heading().equals("First & second"));
        check(CoursePortalReader.parseCx("exams","<li><p class=\"overHidden2\">Exam One</p><p class=\"status\">Closed</p></li>").get(0).detail().equals("Closed"));
        try{CoursePortalReader.parseCx("exams","<html>Login</html>");throw new AssertionError();}catch(java.io.IOException expected){}
        System.out.println("CoursePortalReader: 15 checks passed");
    }
}
