package org.unione.app;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Offline first-party transport fixtures; no real account or network requests. */
public final class RegistrarTimetableTransportTest {
    private static final AcademicTerm TERM=new AcademicTerm(2026,1);
    private static final String BASELINE="fixture=session";
    private static final List<Stub> requests=new ArrayList<>();
    private static final AtomicBoolean changed=new AtomicBoolean();
    private static String fastBody,standardBody;
    private static int fastStatus,standardStatus,checks;
    private static boolean changeOnStandard;
    private static void check(boolean ok){checks++;if(!ok)throw new AssertionError("case "+checks);}
    private static final class Stub extends HttpsURLConnection {
        final ByteArrayOutputStream posted=new ByteArrayOutputStream();
        final Map<String,String> headers=new HashMap<>();
        Stub(URL url){super(url);requests.add(this);}
        boolean standard(){return url.toString().equals(RegistrarDirect.STANDARD_TIMETABLE);}
        @Override public void setRequestProperty(String key,String value){headers.put(key,value);}
        @Override public OutputStream getOutputStream(){return posted;}
        @Override public int getResponseCode(){return standard()?standardStatus:fastStatus;}
        @Override public InputStream getInputStream(){
            if(standard()&&changeOnStandard)changed.set(true);
            return new ByteArrayInputStream((standard()?standardBody:fastBody).getBytes(StandardCharsets.UTF_8));
        }
        @Override public void connect(){}
        @Override public void disconnect(){}
        @Override public boolean usingProxy(){return false;}
        @Override public String getCipherSuite(){return "fixture";}
        @Override public Certificate[] getLocalCertificates(){return null;}
        @Override public Certificate[] getServerCertificates(){return null;}
    }
    static void reset(){
        requests.clear();changed.set(false);changeOnStandard=false;fastStatus=standardStatus=200;
        fastBody="{\"items\":[{\"kcmc\":\"课表测试\",\"kch\":\"F1\",\"xf\":\"2\",\"sksj\":\"星期一第1-2节{3-18周}\",\"jxdd\":\"A201\"}],\"totalCount\":1}";
        standardBody="{\"xsxx\":{\"XNMC\":\"2026-2027\",\"XQMMC\":\"1\"},\"kbList\":[{\"kcmc\":\"课表备用测试\",\"kch\":\"F2\",\"xf\":\"2\",\"xqj\":\"3\",\"jcs\":\"3-4\",\"zcd\":\"2-16周\",\"cdmc\":\"B302\"}],\"sjkList\":[]}";
    }
    static JSONObject read()throws Exception{return RegistrarDirect.read("schedule",TERM,u->changed.get()?"fixture=changed":BASELINE,BASELINE,"Fixture-UA");}
    public static void main(String[] args)throws Exception{
        URL.setURLStreamHandlerFactory(protocol->!protocol.equals("https")?null:new URLStreamHandler(){
            @Override protected URLConnection openConnection(URL url)throws IOException{
                if(!RegistrarDirect.allowed(url.toString())||!url.getHost().equals("jwgl.usst.edu.cn"))throw new IOException("unexpected route");
                return new Stub(url);
            }
        });
        reset();JSONObject first=read();check(first.getBoolean("complete")&&requests.size()==1&&!requests.get(0).standard());
        check(requests.get(0).headers.get("Cookie").equals(BASELINE));
        reset();fastBody="{\"items\":[{\"sksj\":\"异常\"}],\"totalCount\":1}";
        JSONObject fallback=read();check(fallback.getBoolean("complete")&&requests.size()==2&&requests.get(1).standard());
        check(fallback.getJSONArray("rows").getJSONObject(0).getString("code").equals("F2"));
        Stub standard=requests.get(1);String form=standard.posted.toString(StandardCharsets.UTF_8);
        check(form.contains("xnm=2026")&&form.contains("xqm=3")&&form.contains("kzlx=ck"));
        check(standard.headers.get("Cookie").equals(BASELINE)&&standard.headers.get("Referer").contains("gnmkdm=N2151"));
        reset();fastStatus=503;check(read().getBoolean("complete")&&requests.size()==2);
        reset();fastStatus=503;changeOnStandard=true;try{read();throw new AssertionError("changed session accepted");}catch(IOException expected){check("session".equals(RegistrarDirect.failureCode(expected)));}
        reset();fastStatus=503;standardBody=standardBody.replace("\"XQMMC\":\"1\"","\"XQMMC\":\"2\"");
        try{read();throw new AssertionError("wrong term accepted");}catch(IOException expected){check("term_shape".equals(RegistrarDirect.failureCode(expected)));}
        reset();fastBody="{\"items\":[],\"totalCount\":0}";standardStatus=503;check(read().getBoolean("empty"));
        System.out.println("RegistrarTimetableTransportTest: "+checks+" checks passed");
    }
}
