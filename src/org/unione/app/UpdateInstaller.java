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
    private static final int PERMISSION_REQUEST=198, INSTALL_REQUEST=199;
    private static final String STATE="verified-update";
    private static final String READY="ready", WAIT_PERMISSION="permission", VALIDATING="validating", INSTALLING="installing";
    private static SharedPreferences state(Context c){return c.getSharedPreferences(STATE,Context.MODE_PRIVATE);}
    private static void phase(Context c,String phase){state(c).edit().putString("phase",phase).putLong("changed",System.currentTimeMillis()).commit();}
    private static void clear(Context c){state(c).edit().clear().commit();}
    private static boolean matches(Context c,long code,String hash){SharedPreferences p=state(c);return p.getLong("code",0)==code&&p.getString("hash","").equalsIgnoreCase(hash);}
    private static boolean actualInstalled(Context c){return UpdatePolicy.installed(version(c),state(c).getLong("code",0));}
    private static File verified(Context c,long code,String hash){String filename=UpdatePolicy.updateFile(code,hash);return filename==null?null:new File(c.getCacheDir(),filename);}
    private static File verified(Context c){SharedPreferences p=state(c);return verified(c,p.getLong("code",0),p.getString("hash",""));}
    /**
     * Restricted to our cache directory and exact updater filenames. Never follows
     * links or descends into directories; leaves account and learning caches alone.
     */
    private static void pruneCache(Context c,String keep,boolean keepPart){
        UpdatePolicy.pruneCacheDirectory(c.getCacheDir(),keep,keepPart);
    }
    private static void pruneAfterResume(Context source){
        Context c=source.getApplicationContext();
        IO.execute(()->{
            synchronized(UpdateInstaller.class){
                if(busy)return;
                SharedPreferences p=state(c);
                String current=p.getString("phase","");
                File keep=current.isEmpty()||UpdatePolicy.installed(version(c),p.getLong("code",0))?null:verified(c);
                pruneCache(c,keep==null?null:keep.getName(),false);
            }
        });
    }
    private static Uri installUri(Context c){
        SharedPreferences p=state(c);String path=UpdatePolicy.installPath(p.getLong("code",0),p.getString("hash",""),p.getString("name",""),p.getString("nonce",""));
        return path==null?null:Uri.parse("content://"+c.getPackageName()+".updates"+path);
    }
    /** Only the exact, freshly issued install URI is served, never the older fixed package.apk URI. */
    static File payload(Context c,Uri uri,boolean verifyBytes)throws FileNotFoundException{
        Uri expected=installUri(c);File f=verified(c);
        if(!INSTALLING.equals(state(c).getString("phase",""))||expected==null||!expected.equals(uri)||f==null||!f.isFile())throw new FileNotFoundException("update unavailable");
        if(verifyBytes){try{if(!UpdatePolicy.hex(fileDigest(f)).equalsIgnoreCase(state(c).getString("hash","")))throw new IOException("hash");}catch(Exception bad){throw new FileNotFoundException("update integrity failure");}}
        return f;
    }
    static String payloadName(Context c){return UpdatePolicy.displayName(state(c).getString("name",""));}
    private static byte[] fileDigest(File file)throws Exception{
        if(file==null||!file.isFile()||file.length()<=0||file.length()>MAX)throw new IOException("file");
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){byte[] b=new byte[32768];int n;long total=0;while((n=in.read(b))!=-1){total+=n;if(total>MAX)throw new IOException("size");digest.update(b,0,n);}}
        return digest.digest();
    }
    static long version(Context c){
        try{return c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();}
        catch(PackageManager.NameNotFoundException e){return -1;}
    }
    static void request(Activity a,JSONObject update){
        String url=update.optString("url"),hash=update.optString("sha256"),name=update.optString("name");long next=update.optLong("code",0);
        if(!UpdatePolicy.valid(url,hash,version(a),next)||UpdatePolicy.displayName(name)==null){Operations.message(a,"更新信息不完整，无法安全安装");return;}
        String stateNow=state(a).getString("phase","");
        if(INSTALLING.equals(stateNow)||VALIDATING.equals(stateNow)||WAIT_PERMISSION.equals(stateNow)){Operations.message(a,"新版尚在安装流程中，请先完成或返回");return;}
        synchronized(UpdateInstaller.class){if(busy){Operations.message(a,"正在下载更新");return;}busy=true;}
        Operations.message(a,"正在校验新版…");
        IO.execute(()->{
            File candidate=new File(a.getCacheDir(),"unione-update-part.apk"),verified=verified(a,next,hash);
            try{
                pruneCache(a,verified==null?null:verified.getName(),false);
                boolean reused=false;
                if(matches(a,next,hash))try{validateApk(a,verified,next,name,hash);reused=true;}catch(Exception unavailable){reused=false;}
                if(!reused){
                    HttpURLConnection c=openDownload(url);
                    try{
                        if(c.getResponseCode()!=200||c.getContentLengthLong()>MAX)throw new IOException("download");
                        try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(candidate)){
                            byte[] buf=new byte[32*1024];int n;long total=0;
                            while((n=in.read(buf))!=-1){total+=n;if(total>MAX)throw new IOException("size");out.write(buf,0,n);}if(total==0)throw new IOException("empty");
                        }
                    }finally{c.disconnect();}
                    validateApk(a,candidate,next,name,hash);
                    Files.move(candidate.toPath(),verified.toPath(),StandardCopyOption.REPLACE_EXISTING);
                }
                if(!state(a).edit().putLong("code",next).putString("name",name).putString("hash",hash).putString("phase",READY).putLong("changed",System.currentTimeMillis()).commit())throw new IOException("state");
                a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed())confirm(a,name);});
            }catch(Exception e){candidate.delete();clear(a);pruneCache(a,null,false);a.runOnUiThread(()->Operations.message(a,"下载或签名校验失败，未安装新版"));}
            finally{synchronized(UpdateInstaller.class){busy=false;}}
        });
    }
    private static void validateApk(Context c,File file,long next,String name,String hash)throws Exception{
        if(!UpdatePolicy.hex(fileDigest(file)).equalsIgnoreCase(hash))throw new SecurityException("hash");
        PackageManager pm=c.getPackageManager();PackageInfo current=pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES),apk=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        if(apk==null||!c.getPackageName().equals(apk.packageName)||apk.getLongVersionCode()!=next||next<=current.getLongVersionCode()||!name.equals(apk.versionName)||!sameSigners(current,apk))throw new SecurityException("package");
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
            .setMessage("上理一下 "+name+" 已通过包名、版本、哈希和签名校验。请在系统安装页面确认。")
            .setNegativeButton("稍后",null).setPositiveButton("安装",(d,n)->prepareInstall(a)).show();
    }
    private static void prepareInstall(Activity a){
        if(actualInstalled(a)){finishInstalled(a);return;}
        if(!READY.equals(state(a).getString("phase","")))return;
        if(!a.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(a).setTitle("需要安装授权").setMessage("授权后将继续安装已校验的新版本，无需重复下载。")
                .setNegativeButton("取消",null).setPositiveButton("打开系统设置",(dd,nn)->{
                    phase(a,WAIT_PERMISSION);
                    try{a.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())),PERMISSION_REQUEST);}
                    catch(ActivityNotFoundException ex){phase(a,READY);Operations.message(a,"此设备不支持该安装入口");}
                }).show();return;
        }
        validateAndLaunch(a);
    }
    private static void validateAndLaunch(Activity a){
        SharedPreferences p=state(a);String mode=p.getString("phase","");
        if(!READY.equals(mode)&&!WAIT_PERMISSION.equals(mode))return;
        if(!a.getPackageManager().canRequestPackageInstalls())return;
        phase(a,VALIDATING);
        long code=p.getLong("code",0);String name=p.getString("name",""),hash=p.getString("hash","");
        IO.execute(()->{
            boolean ok=false;try{validateApk(a,verified(a),code,name,hash);ok=true;}catch(Exception ignored){}
            final boolean valid=ok;
            a.runOnUiThread(()->{
                if(!matches(a,code,hash)||!VALIDATING.equals(state(a).getString("phase","")))return;
                if(!valid){clear(a);pruneAfterResume(a);Operations.message(a,"已验证文件已失效，请重新检查更新");return;}
                if(a.isFinishing()||a.isDestroyed()){phase(a,READY);return;}
                if(!a.getPackageManager().canRequestPackageInstalls()){phase(a,READY);Operations.message(a,"尚未获得安装授权");return;}
                // Each install attempt gets a distinct URI even for the same target version,
                // so package installers cannot reuse content cached under the old fixed URI.
                String nonce=UUID.randomUUID().toString().replace("-","").toLowerCase(Locale.ROOT);
                if(!state(a).edit().putString("phase",INSTALLING).putString("nonce",nonce).putLong("changed",System.currentTimeMillis()).commit()){phase(a,READY);Operations.message(a,"无法保存安装状态，请重试");return;}
                Uri uri=installUri(a);if(uri==null){phase(a,READY);Operations.message(a,"安装文件地址无效，请重试");return;}
                Intent install=new Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(uri,"application/vnd.android.package-archive")
                    .putExtra(Intent.EXTRA_RETURN_RESULT,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                install.setClipData(ClipData.newRawUri("上理一下 更新",uri));
                try{a.startActivityForResult(install,INSTALL_REQUEST);}catch(ActivityNotFoundException first){
                    Intent fallback=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    fallback.setClipData(install.getClipData());
                    try{a.startActivityForResult(fallback,INSTALL_REQUEST);}catch(ActivityNotFoundException|SecurityException ex){phase(a,READY);Operations.message(a,"无法打开系统安装程序，请检查安装授权");}
                }catch(SecurityException denied){phase(a,READY);Operations.message(a,"系统拒绝打开安装程序，请检查安装授权");}
            });
        });
    }
    static boolean onActivityResult(Activity a,int request){
        if(request!=PERMISSION_REQUEST&&request!=INSTALL_REQUEST)return false;
        if(actualInstalled(a)){finishInstalled(a);return true;}
        if(request==PERMISSION_REQUEST&&WAIT_PERMISSION.equals(state(a).getString("phase",""))){
            if(a.getPackageManager().canRequestPackageInstalls())validateAndLaunch(a);
            else{phase(a,READY);Operations.message(a,"尚未授权，安装包已保留，可重新检查更新");}
        }else if(request==INSTALL_REQUEST&&INSTALLING.equals(state(a).getString("phase",""))){
            verifyOnReturn(a);
        }
        return true;
    }
    static void onResume(Activity a){
        pruneAfterResume(a);
        SharedPreferences p=state(a);String current=p.getString("phase","");if(current.isEmpty())return;
        if(actualInstalled(a)){finishInstalled(a);return;}
        if(WAIT_PERMISSION.equals(current)&&a.getPackageManager().canRequestPackageInstalls()){validateAndLaunch(a);return;}
        if(INSTALLING.equals(current)){verifyOnReturn(a);return;}
        if(VALIDATING.equals(current)&&System.currentTimeMillis()-p.getLong("changed",0)>120000L){phase(a,READY);Operations.message(a,"新版尚未安装，可重新检查更新继续安装");}
    }
    private static void verifyOnReturn(Activity a){
        long target=state(a).getLong("code",0);
        a.getWindow().getDecorView().postDelayed(()->{
            if(a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus()||!INSTALLING.equals(state(a).getString("phase",""))||state(a).getLong("code",0)!=target)return;
            if(actualInstalled(a)){finishInstalled(a);return;}
            phase(a,READY);Operations.message(a,"尚未安装新版，当前版本未改变。可重新检查更新继续安装");
        },1500L);
    }
    private static void finishInstalled(Activity a){
        String name=state(a).getString("name","");File done=verified(a);clear(a);if(done!=null)done.delete();new File(a.getCacheDir(),FILE).delete();
        pruneAfterResume(a);
        if(!name.isBlank())Operations.message(a,"已更新至 "+name);
    }
}