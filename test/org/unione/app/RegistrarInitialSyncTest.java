package org.unione.app;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

/** First-login native query fixture after authenticated ownership establishment.
 * Exercises the same four readers used by RegistrarActivity, without sending credentials or network traffic. */
public final class RegistrarInitialSyncTest {
    private static final AcademicTerm TERM=new AcademicTerm(2026,1);
    private static final String SESSION="fixture=session";
    private static final Map<String,String> bodies=Map.of(
        RegistrarDirect.GRADES,"{\"items\":[{\"kcmc\":\"测试成绩\",\"kch\":\"G1\",\"xf\":\"3.5\",\"bfzcj\":\"82\",\"jd\":\"3.0\",\"xnmmc\":\"2026-2027\",\"xqmmc\":\"1\"}],\"totalResult\":1}",
        RegistrarDirect.EXAMS,"{\"items\":[{\"kcmc\":\"测试考试\",\"kch\":\"E1\",\"kssj\":\"2027-01-15 09:00-11:00\",\"xnmmc\":\"2026-2027\",\"xqmmc\":\"1\"}],\"totalResult\":1}",
        RegistrarDirect.STANDARD_TIMETABLE,"{\"xsxx\":{\"XNMC\":\"2026-2027\",\"XQMMC\":\"1\"},\"kbList\":[{\"kcmc\":\"测试课表\",\"kch\":\"S1\",\"xf\":\"2\",\"xqj\":\"1\",\"jcs\":\"1-2\",\"zcd\":\"3-18周\",\"cdmc\":\"A201\"}],\"sjkList\":[]}",
        RegistrarDirect.PLAN,"fxfyqjd_id=''<p class='title1' id='pROOT' yxxf='5' yqzdxf='10' sftg='0'>\" + \"测试专业&nbsp;fxfyqjd_id='ROOT'<p class='title1' id='pN1' yxxf='5' yqzdxf='10' sftg='0'>\" + \"基础&amp;选修&nbsp;"
    );
    private static final Queue<String> calls=new ConcurrentLinkedQueue<>();
    private static int checks;
    private static void check(boolean ok){checks++;if(!ok)throw new AssertionError("case "+checks);}
    private static class Stub extends HttpsURLConnection{
        final Map<String,String> headers=new HashMap<>();
        final ByteArrayOutputStream posted=new ByteArrayOutputStream();
        Stub(URL u){super(u);calls.add(u.toString());}
        @Override public void setRequestProperty(String key,String value){headers.put(key,value);}
        @Override public OutputStream getOutputStream(){return posted;}
        @Override public int getResponseCode(){return url.toString().equals(RegistrarDirect.TIMETABLE)?503:200;}
        @Override public InputStream getInputStream()throws IOException{
            if(!SESSION.equals(headers.get("Cookie")))throw new IOException("fixture cookie absent");
            if(!bodies.containsKey(url.toString()))throw new IOException("unidentified fixture route");
            return new ByteArrayInputStream(bodies.get(url.toString()).getBytes(StandardCharsets.UTF_8));
        }
        @Override public void connect(){}
        @Override public void disconnect(){}
        @Override public boolean usingProxy(){return false;}
        @Override public String getCipherSuite(){return "fixture";}
        @Override public Certificate[] getLocalCertificates(){return null;}
        @Override public Certificate[] getServerCertificates(){return null;}
    }
    public static void main(String[] args)throws Exception{
        URL.setURLStreamHandlerFactory(p->!p.equals("https")?null:new URLStreamHandler(){
            @Override protected URLConnection openConnection(URL u)throws IOException{
                if(!RegistrarDirect.allowed(u.toString())&&!u.toString().equals(RegistrarDirect.PLAN))throw new IOException("unexpected route");
                return new Stub(u);
            }
        });
        ExecutorService executor=Executors.newFixedThreadPool(4);
        try{
            Map<String,Future<JSONObject>> tasks=new LinkedHashMap<>();
            for(String kind:List.of("schedule","exams","grades","plan"))
                tasks.put(kind,executor.submit(()->RegistrarDirect.retryRead(()->kind.equals("plan")?
                    RegistrarPlanDirect.readSummary(u->SESSION,SESSION,"Fixture-UA"):
                    RegistrarDirect.read(kind,TERM,u->SESSION,SESSION,"Fixture-UA"))));
            for(String kind:List.of("schedule","exams","grades")){
                JSONObject capture=tasks.get(kind).get(5,TimeUnit.SECONDS);
                check(capture.getString("kind").equals(kind)&&capture.getBoolean("complete")&&capture.getJSONArray("rows").length()==1);
            }
            JSONObject plan=tasks.get("plan").get(5,TimeUnit.SECONDS);
            check(plan.getBoolean("nativePlanSummary")&&plan.getJSONArray("modules").length()==1);
            check(plan.getJSONArray("modules").getJSONObject(0).getString("title").equals("基础&选修"));
            check(calls.size()==5&&calls.contains(RegistrarDirect.TIMETABLE)&&calls.contains(RegistrarDirect.STANDARD_TIMETABLE));
        }finally{executor.shutdownNow();}
        System.out.println("RegistrarInitialSyncTest: "+checks+" first-login reader checks passed");
    }
}
