package org.unione.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.provider.Settings;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** Explicit, signed-config-driven APK update. Never runs a silent package install. */
final class UpdateInstaller {
    static final String FILE="verified-unione-update.apk";
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static final long MAX=120L*1024*1024;
    private static boolean busy;
    static long version(Context c){
        try{return c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();}
        catch(PackageManager.NameNotFoundException e){return -1;}
    }
    static void request(Activity a,JSONObject update){
        String url=update.optString("url"),hash=update.optString("sha256");long next=update.optLong("code",0);
        if(!UpdatePolicy.valid(url,hash,version(a),next)){Operations.message(a,"更新信息不完整，无法安全安装");return;}
        synchronized(UpdateInstaller.class){if(busy){Operations.message(a,"正在下载更新");return;}busy=true;}
        Operations.message(a,"正在校验并下载新版…");
        IO.execute(()->{
            File candidate=new File(a.getCacheDir(),"unione-update-part.apk"),verified=new File(a.getCacheDir(),FILE);
            try{
                MessageDigest digest=MessageDigest.getInstance("SHA-256");
                HttpURLConnection c=openDownload(url);
                try{
                    if(c.getResponseCode()!=200||c.getContentLengthLong()>MAX)throw new IOException();
                    try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(candidate)){
                        byte[] buf=new byte[32*1024];int n;long total=0;
                        while((n=in.read(buf))!=-1){total+=n;if(total>MAX)throw new IOException();digest.update(buf,0,n);out.write(buf,0,n);}
                        if(total==0)throw new IOException();
                    }
                }finally{c.disconnect();}
                if(!UpdatePolicy.hex(digest.digest()).equalsIgnoreCase(hash))throw new SecurityException("hash");
                PackageManager pm=a.getPackageManager();PackageInfo current=pm.getPackageInfo(a.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
                PackageInfo nextPkg=pm.getPackageArchiveInfo(candidate.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
                if(nextPkg==null||!a.getPackageName().equals(nextPkg.packageName)||nextPkg.getLongVersionCode()!=next||nextPkg.getLongVersionCode()<=current.getLongVersionCode()||!sameSigners(current,nextPkg))throw new SecurityException("package");
                Files.move(candidate.toPath(),verified.toPath(),StandardCopyOption.REPLACE_EXISTING);
                a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed())confirm(a,update.optString("name"));});
            }catch(Exception e){candidate.delete();a.runOnUiThread(()->Operations.message(a,"下载或签名校验失败，已拒绝安装"));}
            finally{synchronized(UpdateInstaller.class){busy=false;}}
        });
    }
    private static HttpURLConnection openDownload(String initial)throws Exception{
        URL current=new URL(initial);
        for(int i=0;i<4;i++){
            HttpURLConnection c=(HttpURLConnection)current.openConnection();c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(10000);c.setReadTimeout(20000);
            int code;try{code=c.getResponseCode();}catch(Exception e){c.disconnect();throw e;}
            if(code==200)return c;
            String location=c.getHeaderField("Location");c.disconnect();
            if((code!=301&&code!=302&&code!=303&&code!=307&&code!=308)||location==null)throw new IOException("Download unavailable");
            URL next=new URL(current,location);
            if(!UpdatePolicy.redirectAllowed(current.toString(),next.toString()))throw new SecurityException("Unsafe update redirect");
            current=next;
        }
        throw new IOException("Too many redirects");
    }
    static boolean sameSigners(PackageInfo a,PackageInfo b){
        if(a.signingInfo==null||b.signingInfo==null)return false;
        Set<String> x=new HashSet<>(),y=new HashSet<>();
        for(android.content.pm.Signature s:a.signingInfo.getApkContentsSigners())x.add(s.toCharsString());
        for(android.content.pm.Signature s:b.signingInfo.getApkContentsSigners())y.add(s.toCharsString());
        return !x.isEmpty()&&x.equals(y);
    }
    private static void confirm(Activity a,String name){
        new AlertDialog.Builder(a).setTitle("新版已验证")
            .setMessage("上理一下 "+name+" 已通过包名、版本、文件哈希和签名校验。Android 将显示安装确认。")
            .setNegativeButton("稍后",null).setPositiveButton("安装",(d,n)->{
                if(!a.getPackageManager().canRequestPackageInstalls()){
                    new AlertDialog.Builder(a).setTitle("需要安装授权").setMessage("仅在你同意的情况下，允许 上理一下 发起应用更新。授权后可重新检查更新。")
                        .setNegativeButton("取消",null).setPositiveButton("打开系统设置",(dd,nn)->{
                            try{a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));}catch(ActivityNotFoundException ex){Operations.message(a,"此设备不支持该安装入口");}
                        }).show();return;
                }
                Uri uri=Uri.parse("content://"+a.getPackageName()+".updates/package.apk");
                Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri("上理一下 更新",uri));
                try{a.startActivity(i);}catch(ActivityNotFoundException ex){Operations.message(a,"此设备没有 APK 安装程序");}
            }).show();
    }
}