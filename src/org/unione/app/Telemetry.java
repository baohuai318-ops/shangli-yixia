package org.unione.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.io.OutputStream;
import java.net.URL;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** First-foreground-use daily aggregates. No campus data, persistent device ID, or background wakeup. */
final class Telemetry {
    static final String LABEL="参与使用统计";
    static final String DISCLOSURE="为了解每日活跃安装数和版本分布，上理一下每天首次使用时在前台发送北京时间日期、当天随机去重码与应用版本；版本变化可再次同步，但当日仍只计一次。不发送姓名、学号、密码、课表、成绩、作业、设备标识或校园会话。服务处理连接所需 IP，但统计数据库不保存 IP 或精确访问时间。默认参与，可立即关闭，也可随时在设置关闭；不影响功能、公告和更新。";
    private static final String PREFS="anonymous-usage";
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final ExecutorService NET=Executors.newSingleThreadExecutor();
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    private static volatile int generation;
    private static volatile boolean foreground;
    private static volatile HttpURLConnection connection;
    private static Context app;
    private static boolean prompting;
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    static boolean available(Context c){
        if(!validEndpoint(c.getString(R.string.stats_url))||!"org.unione.app".equals(c.getPackageName()))return false;
        try{
            android.content.pm.PackageInfo info=c.getPackageManager().getPackageInfo(c.getPackageName(),android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
            if(info.signingInfo==null)return false;
            android.content.pm.Signature[] signers=info.signingInfo.getApkContentsSigners();if(signers==null||signers.length!=1)return false;
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray());StringBuilder hex=new StringBuilder(64);
            for(byte v:digest)hex.append(Character.forDigit((v>>>4)&15,16)).append(Character.forDigit(v&15,16));
            return "cdb621deecdbb0961819d76ecd7c4b1dd7becd4fe0ee7d1860a4dc4467b06665".contentEquals(hex);
        }catch(Exception e){return false;}
    }
    static boolean enabled(Context c){return prefs(c).getBoolean("consent",true);}
    private static boolean ready(Context c){return enabled(c)&&prefs(c).getBoolean("daily-disclosure-seen",false);}
    static void choose(Context c,boolean on){
        SharedPreferences.Editor edit=prefs(c).edit().putBoolean("consent",on).putBoolean("daily-disclosure-seen",true).remove("daily-secret");
        if(!on)edit.remove("token");
        edit.apply();
        if(on){start(c);}else stop();
    }
    static void maybePrompt(Activity a){
        if(!available(a)||prefs(a).getBoolean("daily-disclosure-seen",false)||prompting||a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus())return;
        prompting=true;
        if(UiDialog.show(a,"使用统计",DISCLOSURE,"关闭统计",()->choose(a,false),"知道了",()->choose(a,true),()->choose(a,false),()->prompting=false)==null)prompting=false;
    }
    static void start(Context c){
        if(!ready(c)||!available(c)||foreground)return;
        app=c.getApplicationContext();foreground=true;MAIN.removeCallbacks(tick);MAIN.post(tick);
    }
    static void stop(){
        generation++;foreground=false;MAIN.removeCallbacks(tick);app=null;
        HttpURLConnection conn=connection;if(conn!=null)conn.disconnect();
    }
    static boolean validEndpoint(String link){
        if(link==null||link.isEmpty())return false;
        try{URL url=new URL(link);return "https".equals(url.getProtocol())&&!url.getHost().isEmpty()
                &&url.getUserInfo()==null&&url.getQuery()==null&&url.getRef()==null&&"/api/daily".equals(url.getPath())
                &&(url.getPort()==-1||url.getPort()==443);}catch(Exception e){return false;}
    }
    private static String today(){return LocalDate.now(ZoneId.of("Asia/Shanghai")).toString();}
    private static final Runnable tick=new Runnable(){@Override public void run(){
        Context c=app;int g=generation;if(!foreground||c==null||!ready(c))return;
        String day=today();SharedPreferences p=prefs(c);
        String ver;try{ver=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;}catch(Exception e){return;} if(ver==null||!ver.matches("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}(?:-[a-z0-9]{1,16})?"))return;String key=day+":"+ver;if(key.equals(p.getString("sent-key","")))return;
        if(!day.equals(p.getString("day",""))){
            p.edit().putString("day",day).remove("token").remove("attempts").remove("last-attempt").apply();
        }
        if(!key.equals(p.getString("attempt-key","")))p.edit().putString("attempt-key",key).remove("attempts").remove("last-attempt").apply();int attempts=p.getInt("attempts",0);
        if(attempts>=3)return;
        long now=System.currentTimeMillis(),last=p.getLong("last-attempt",0);
        long delay=attempts==0?0:(attempts==1?30_000:120_000);
        if(last>0&&now>=last&&now-last<delay){MAIN.postDelayed(this,delay-(now-last));return;}
        if(!BUSY.compareAndSet(false,true)){MAIN.postDelayed(this,1000);return;}
        String token=p.getString("token","");
        if(!token.matches("[a-f0-9]{64}")){
            byte[] random=new byte[32];new SecureRandom().nextBytes(random);
            StringBuilder b=new StringBuilder(64);for(byte v:random)b.append(Character.forDigit((v>>>4)&15,16)).append(Character.forDigit(v&15,16));
            token=b.toString();
        }
        // Same daily token is used even after a lost receipt. No fixed seed is retained.
        p.edit().putString("token",token).putInt("attempts",attempts+1).putLong("last-attempt",now).apply();
        final String id=token;final String url=c.getString(R.string.stats_url);
        NET.execute(()->{boolean ok=false;try{ok=send(c,url,g,day,id);}finally{
            BUSY.set(false);
            final boolean result=ok;MAIN.post(()->{
                if(result&&ready(c))prefs(c).edit().putString("sent-key",key).apply();
                if(foreground&&app!=null&&generation==g&&ready(c)&&!result)MAIN.postDelayed(tick,30_000);
            });
        }});
    }};
    private static boolean send(Context c,String url,int g,String day,String id){
        HttpURLConnection conn=null;
        try{
            if(!foreground||g!=generation||!ready(c)||!validEndpoint(url))return false;
            String ver=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;
            if(ver==null||!ver.matches("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}(?:-[a-z0-9]{1,16})?"))return false;
            byte[] body=new JSONObject().put("day",day).put("token",id).put("version",ver).toString().getBytes(StandardCharsets.UTF_8);
            conn=(HttpURLConnection)new URL(url).openConnection();connection=conn;
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);conn.setConnectTimeout(5000);conn.setReadTimeout(5000);
            conn.setRequestMethod("POST");conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/json");
            conn.setRequestProperty("User-Agent","Shangli-daily");conn.setRequestProperty("Cookie","");
            conn.setFixedLengthStreamingMode(body.length);
            if(!foreground||g!=generation||!ready(c))return false;
            try(OutputStream out=conn.getOutputStream()){out.write(body);}
            return conn.getResponseCode()==204;
        }catch(Exception ignored){return false;}finally{if(conn!=null)conn.disconnect();if(connection==conn)connection=null;}
    }
}
