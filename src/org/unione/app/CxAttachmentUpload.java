package org.unione.app;

import android.content.Context;
import android.net.Uri;
import android.webkit.CookieManager;
import org.json.JSONObject;

import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Explicit, account-bound, single-attempt upload to the provider's own Pan.
 * Protocol and insertCloud attachment metadata informed by GPL-3.0
 * BigSilverFish/usst-jwgl-client, ChaoXingCourseDetailClient.kt and
 * ChaoXingHtmlParser.kt. No third-party host, redirect or automatic retry.
 * Upload is not a homework receipt.
 */
final class CxAttachmentUpload {
    record Input(Uri uri,String name,long size){}
    record Uploaded(String id,String name,long size){
        JSONObject json()throws Exception{
            String ext=CxAttachmentPolicy.extension(name),sizeText=CxAttachmentPolicy.sizeText(size);
            if(!CxAttachmentPolicy.validObjectId(id)||ext.isEmpty())throw new IOException("bad attachment");
            JSONObject metadata=new JSONObject().put("objectid",id).put("name",name).put("type",ext).put("size",sizeText);
            return new JSONObject().put("id",id).put("name",name).put("size",sizeText).put("ext",ext).put("encoded",CxAttachmentPolicy.encodeName(metadata.toString()));
        }
    }
    private CxAttachmentUpload(){}
    /** Never share the course cookie with Pan; read Pan's own scoped cookies. */
    private static String cookie(String url){return CookieManager.getInstance().getCookie(url);}
    static boolean sessionMatches(String formUrl){
        try{return CxAttachmentPolicy.sameAccount(cookie(formUrl),cookie(CxAttachmentPolicy.TOKEN_URL))&&
            CxAttachmentPolicy.sameAccount(cookie(formUrl),cookie(CxAttachmentPolicy.UPLOAD_URL));}catch(Exception ignored){return false;}
    }
    private static String account(String formUrl,String destination,BooleanSupplier allowed)throws IOException{
        if(!allowed.getAsBoolean())throw new IOException("inactive form");
        String onForm=cookie(formUrl),onPan=cookie(destination);
        if(!CxAttachmentPolicy.sameAccount(onForm,onPan))throw new IOException("official account scope unavailable");
        return onPan;
    }
    private static HttpsURLConnection connection(String exact,String cookie,String method)throws Exception{
        if(!Set.of(CxAttachmentPolicy.TOKEN_URL,CxAttachmentPolicy.UPLOAD_URL).contains(exact)||CxAttachmentPolicy.uid(cookie).isEmpty())throw new IOException("route");
        HttpsURLConnection c=(HttpsURLConnection)new URL(exact).openConnection();
        c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestMethod(method);
        c.setRequestProperty("Cookie",cookie);c.setRequestProperty("Accept","application/json");c.setRequestProperty("Cache-Control","no-store");
        c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36");
        return c;
    }
    private static JSONObject result(HttpsURLConnection c)throws Exception{
        if(c.getResponseCode()!=200)throw new IOException("provider response");
        String contentType=c.getContentType();
        if(contentType==null||!(contentType.toLowerCase(Locale.ROOT).contains("json")||contentType.toLowerCase(Locale.ROOT).startsWith("text/plain")))throw new IOException("provider response type");
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] block=new byte[4096];int n;while((n=in.read(block))!=-1){if(out.size()+n>128*1024)throw new IOException("response too large");out.write(block,0,n);}
            return new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
        }
    }
    private static byte[] read(Context context,Input input)throws Exception{
        if(input.uri()==null||!"content".equals(input.uri().getScheme())||CxAttachmentPolicy.extension(input.name()).isEmpty()||!CxAttachmentPolicy.validSize(input.size()))throw new IOException("invalid selection");
        try(InputStream in=context.getContentResolver().openInputStream(input.uri());ByteArrayOutputStream out=new ByteArrayOutputStream((int)input.size())){
            if(in==null)throw new IOException("no file");
            byte[] block=new byte[16384];int n;while((n=in.read(block))!=-1){if(out.size()+n>input.size())throw new IOException("file changed");out.write(block,0,n);}
            if(out.size()!=input.size())throw new IOException("file changed");
            return out.toByteArray();
        }
    }
    static Uploaded upload(Context context,Input input,String formUrl,BooleanSupplier allowed)throws Exception{
        Uri form=Uri.parse(formUrl);String host=form.getHost();
        if(!"https".equals(form.getScheme())||host==null||!host.matches("(?i)(?:[a-z0-9-]+\\.)*chaoxing\\.com")||form.getUserInfo()!=null||form.getPort()!=-1&&form.getPort()!=443||!"/mooc-ans/mooc2/work/dowork".equals(form.getEncodedPath()))throw new IOException("untrusted form");
        byte[] body=read(context,input);
        try{
            String tokenCookie=account(formUrl,CxAttachmentPolicy.TOKEN_URL,allowed),token;
            HttpsURLConnection t=connection(CxAttachmentPolicy.TOKEN_URL,tokenCookie,"GET");
            try{JSONObject obj=result(t);token=obj.optString("_token");if(!CxAttachmentPolicy.validToken(token)||Boolean.FALSE.equals(obj.opt("result")))throw new IOException("token unavailable");}
            finally{t.disconnect();}
            String uploadCookie=account(formUrl,CxAttachmentPolicy.UPLOAD_URL,allowed);
            if(!CxAttachmentPolicy.sameAccount(tokenCookie,uploadCookie))throw new IOException("account changed");
            String boundary="CxAttach"+UUID.randomUUID().toString().replace("-","");
            String pre="--"+boundary+"\r\nContent-Disposition: form-data; name=\"puid\"\r\n\r\n"+CxAttachmentPolicy.uid(uploadCookie)+
                "\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"_token\"\r\n\r\n"+token+
                "\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+input.name()+"\"\r\nContent-Type: "+CxAttachmentPolicy.mime(CxAttachmentPolicy.extension(input.name()))+"\r\n\r\n";
            byte[] head=pre.getBytes(StandardCharsets.UTF_8),tail=("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.US_ASCII);
            HttpsURLConnection up=connection(CxAttachmentPolicy.UPLOAD_URL,uploadCookie,"POST");
            up.setDoOutput(true);up.setRequestProperty("Content-Type","multipart/form-data; boundary="+boundary);
            up.setFixedLengthStreamingMode(head.length+body.length+tail.length);
            try{
                if(!allowed.getAsBoolean()||!CxAttachmentPolicy.sameAccount(uploadCookie,account(formUrl,CxAttachmentPolicy.UPLOAD_URL,allowed)))throw new IOException("account changed");
                try(OutputStream out=up.getOutputStream()){out.write(head);out.write(body);out.write(tail);out.flush();}
                JSONObject answer=result(up),nested=answer.optJSONObject("data");String top=answer.optString("objectId");
                String objectId=top.isEmpty()&&nested!=null?nested.optString("objectId"):top;
                if(!Boolean.TRUE.equals(answer.opt("result"))||!CxAttachmentPolicy.validObjectId(objectId)||
                   nested!=null&&nested.has("objectId")&&!objectId.equals(nested.optString("objectId"))||
                   nested!=null&&nested.has("name")&&!input.name().equals(nested.optString("name"))||
                   nested!=null&&nested.has("size")&&nested.optLong("size",-1)!=input.size()||
                   !allowed.getAsBoolean()||!CxAttachmentPolicy.sameAccount(uploadCookie,account(formUrl,CxAttachmentPolicy.UPLOAD_URL,allowed)))throw new IOException("unconfirmed upload");
                return new Uploaded(objectId,input.name(),input.size());
            }finally{up.disconnect();}
        }finally{Arrays.fill(body,(byte)0);}
    }
}