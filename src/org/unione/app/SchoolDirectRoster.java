package org.unione.app;

import android.webkit.CookieManager;
import org.json.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

/** Exact authenticated read-only /api/my-courses route from BigSilverFish/usst-jwgl-client's GPL-3.0 TronClassCourseApi.
 * Enrollment is scoped by the school's authenticated my-courses endpoint, never another student's account.
 * Only explicit, consistent term evidence may enter the current-term roster. No redirect, cookie persistence, or writes. */
final class SchoolDirectRoster {
    static final String URL="https://1906.usst.edu.cn/api/my-courses";
    private static final Pattern CODE=Pattern.compile("(?<![0-9])([0-9]{4})-([0-9]{4})-([12])(?![0-9])");
    private static final Pattern TERM_SUFFIX=Pattern.compile("\\s*[（(][0-9]{4}-[0-9]{4}-[12][）)](?:.*)?$");
    private SchoolDirectRoster(){}
    static String cookie(){return CookieManager.getInstance().getCookie(URL);}
    static boolean sameSession(String value){return value!=null&&!value.isBlank()&&value.equals(cookie());}
    static JSONObject read(AcademicTerm term)throws Exception{return read(term,cookie());}
    static JSONObject read(AcademicTerm term,String cookie)throws Exception{
        if(!sameSession(cookie)||cookie.indexOf('\r')>=0||cookie.indexOf('\n')>=0)throw new IOException("no school session");
        HttpsURLConnection c=(HttpsURLConnection)new URL(URL).openConnection();String raw;
        try{c.setRequestMethod("GET");c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(3500);c.setReadTimeout(4000);c.setRequestProperty("Accept","application/json");c.setRequestProperty("Cookie",cookie);
            if(c.getResponseCode()!=200)throw new IOException("school roster unavailable");String ct=c.getContentType();if(ct==null||!ct.toLowerCase(Locale.ROOT).contains("json"))throw new IOException("invalid response type");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];long end=System.nanoTime()+4_000_000_000L;for(int n;(n=in.read(b))!=-1;){if(Thread.currentThread().isInterrupted()||System.nanoTime()>end||out.size()+n>2_000_000)throw new IOException("roster read limit");out.write(b,0,n);}raw=out.toString(StandardCharsets.UTF_8.name());}
        }finally{c.disconnect();}
        if(!sameSession(cookie))throw new IOException("school session changed");return parse(raw,term);
    }
    private static Set<String> terms(String s){Set<String> out=new HashSet<>();if(s==null)return out;Matcher m=CODE.matcher(s);while(m.find()){
        int y=Integer.parseInt(m.group(1)),next=Integer.parseInt(m.group(2));if(next==y+1)out.add(m.group());}
        return out;
    }
    private static void add(Set<String> found,Object x){if(x instanceof String s)found.addAll(terms(s));}
    static JSONObject parse(String raw,AcademicTerm term)throws Exception{
        if(raw==null||raw.length()>2_000_000||term==null)throw new IOException("invalid roster");JSONObject source=new JSONObject(raw);JSONArray input=source.getJSONArray("courses");if(input.length()>500)throw new IOException("too many courses");
        boolean partial=false;Map<String,JSONObject> rows=new LinkedHashMap<>();Set<String> rejected=new HashSet<>(), seen=new HashSet<>();
        for(int i=0;i<input.length();i++){
            JSONObject item=input.optJSONObject(i);if(item==null){partial=true;continue;}
            if(Boolean.FALSE.equals(item.opt("enrolled"))||Boolean.FALSE.equals(item.opt("is_enrolled")))continue;
            Object o=item.opt("id"), n=item.opt("name");if(!(o instanceof Number number)||!(n instanceof String title)||title.isBlank()||title.length()>500){partial=true;continue;}
            double d=number.doubleValue();if(!Double.isFinite(d)||d<=0||d>9007199254740991L||d!=Math.rint(d)){partial=true;continue;}
            String id=Long.toString(number.longValue());if(!seen.add(id)){partial=true;rows.remove(id);rejected.add(id);continue;}Set<String> found=new HashSet<>();add(found,item.opt("name"));add(found,item.opt("course_code"));
            JSONObject year=item.optJSONObject("academic_year");if(year!=null)add(found,year.opt("name"));
            if(found.size()!=1){partial=true;rejected.add(id);rows.remove(id);continue;}
            String evidence=found.iterator().next();if(!evidence.equals(term.key()))continue;
            // Reference cleans a parenthesized term suffix, not arbitrary title fragments.
            title=TERM_SUFFIX.matcher(title.trim()).replaceFirst("").trim();if(title.isBlank()){partial=true;continue;}
            if(rejected.contains(id)||rows.containsKey(id)){partial=true;rows.remove(id);rejected.add(id);continue;}
            rows.put(id,new JSONObject().put("id",id).put("title",title).put("url","https://1906.usst.edu.cn/course/"+id+"/content").put("termEvidence",evidence));
        }
        // Missing/no term rows require legacy discovery, including valid but entirely historical responses.
        if(rows.isEmpty())partial=true;
        return new JSONObject().put("rows",new JSONArray(rows.values())).put("partial",partial).put("state","ready");
    }
}
