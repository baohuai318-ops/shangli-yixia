package org.unione.app;
import android.app.*;
import android.net.Uri;
import android.widget.Toast;
import android.content.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
final class Operations {
    private static final ExecutorService NET=Executors.newSingleThreadExecutor();
    private static volatile JSONObject config=new JSONObject();
    private static byte[] get(String url,int max)throws Exception{
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
        try{
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);conn.setRequestProperty("Cache-Control","no-cache");conn.setRequestProperty("User-Agent","Shangli-update");
            conn.setConnectTimeout(5000);conn.setReadTimeout(6000);
            if(conn.getResponseCode()!=200)throw new IOException();
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] block=new byte[4096];int n;
                while((n=in.read(block))!=-1){if(out.size()+n>max)throw new IOException();out.write(block,0,n);}
                return out.toByteArray();
            }
        }finally{conn.disconnect();}
    }
    static boolean enabled(String name){
        JSONObject flags=config.optJSONObject("featureFlags");
        return flags==null||flags.optBoolean(name,true);
    }
    static String rules(){
        JSONObject r=config.optJSONObject("selectors");
        return r==null?"{}":r.toString();
    }
    static String apply(String script,String rules){
        try{
            JSONObject r=new JSONObject(rules);
            for(String old:new String[]{".homework-section .list-item",".shorten-title",".detail",".status",".time",".overHidden2",".work-icon",".timetable_con",".festival",".title","span.week"})
                if(r.has(old))script=Policy.selector(script,old,r.optString(old));
        }catch(JSONException ignored){}
        return script;
    }
    private static long lastAutoCheck;
    static void foreground(MainActivity a){long now=android.os.SystemClock.elapsedRealtime();if(lastAutoCheck!=0&&now-lastAutoCheck<15*60_000)return;lastAutoCheck=now;check(a,false);}
    static void check(MainActivity a,boolean manual){
        String url=a.getString(R.string.config_url);
        if(url.isEmpty()){if(manual)message(a,"尚未配置更新服务");return;}
        NET.execute(()->{
            SharedPreferences prefs=a.getSharedPreferences("operations",0);
            try{String cached=prefs.getString("verified-config",""),signature=prefs.getString("verified-signature","");
                if(!cached.isEmpty()){Policy.verify(cached.getBytes(StandardCharsets.UTF_8),a.getString(R.string.config_key),signature);JSONObject previous=new JSONObject(cached);
                    if(previous.optLong("expires")>System.currentTimeMillis()/1000&&previous.optLong("revision")>=prefs.getLong("revision",0))config=previous;}
            }catch(Exception ignored){}
            for(String endpoint:new String[]{url,a.getString(R.string.config_fallback_url)}){
                if(endpoint==null||!endpoint.startsWith("https://"))continue;
                try{
                    byte[] bytes=get(endpoint,65536);
                    String signature=new String(get(endpoint+".sig",2048),StandardCharsets.US_ASCII);
                    Policy.verify(bytes,a.getString(R.string.config_key),signature);
                    JSONObject json=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
                    long revision=json.getLong("revision");
                    if(revision<prefs.getLong("revision",0)||json.getLong("expires")<=System.currentTimeMillis()/1000)throw new IOException();
                    prefs.edit().putLong("revision",revision).putString("verified-config",new String(bytes,StandardCharsets.UTF_8)).putString("verified-signature",signature).apply();config=json;
                    a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed()&&a.hasWindowFocus())present(a,prefs,json,manual);});
                    return;
                }catch(Exception ignored){}
            }
            if(manual)a.runOnUiThread(()->message(a,"暂未取得有效的签名更新配置，请稍后重试"));
        });
    }
    static java.util.List<String> announcements(){
        java.util.List<String> list=new java.util.ArrayList<>();JSONArray values=config.optJSONArray("announcements");
        if(values!=null)for(int i=values.length()-1;i>=0;i--){JSONObject item=values.optJSONObject(i);if(item!=null&&!item.optString("title").isBlank())list.add(item.optString("title")+"\n"+item.optString("content"));}
        JSONObject one=config.optJSONObject("announcement");if(one!=null&&!one.optString("title").isBlank())list.add(one.optString("title")+"\n"+one.optString("content"));
        return list;
    }
    static void message(Activity a,String text){Toast.makeText(a,text,Toast.LENGTH_SHORT).show();}
    static void present(MainActivity a,SharedPreferences p,JSONObject json,boolean manual){
        JSONObject ann=json.optJSONObject("announcement"),update=json.optJSONObject("latestVersion");
        if(update!=null&&UpdatePolicy.valid(update.optString("url"),update.optString("sha256"),UpdateInstaller.version(a),update.optLong("code"))&&(manual||p.getInt("prompt",0)<update.optInt("code"))){
            UiDialog.show(a,"发现新版本 "+update.optString("name"),"下载并校验新版安装包，安装由你确认。","稍后",null,"下载更新",()->UpdateInstaller.request(a,update),null,null);
            p.edit().putInt("prompt",update.optInt("code")).apply();return;
        }        if(manual)message(a,"当前已是最新版本");
        if(ann==null||ann.optString("id").isBlank()||p.getBoolean("read-"+ann.optString("id"),false))return;
        if(ann.optBoolean("popup"))UiDialog.show(a,ann.optString("title"),ann.optString("content"),null,null,"知道了",()->p.edit().putBoolean("read-"+ann.optString("id"),true).apply(),null,null);
        else {message(a,ann.optString("title")+" · "+ann.optString("content"));p.edit().putBoolean("read-"+ann.optString("id"),true).apply();}
    }
}