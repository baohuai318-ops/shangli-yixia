package org.unione.app;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

/** Read the current student's identity from their first-party, authenticated campus page.
 * Reference: GPL-3.0 extrisha/litang (9077b61), lms_user_identity_test.dart.
 * This is read-only; it does not create or validate a mobile session. */
final class AttendanceWebIdentity {
    static final String PROFILE=AttendanceApi.ORIGIN+"/user/index";
    private static final Pattern INPUT=Pattern.compile("(?is)<input\\b(?:[^>\\\"']|\\\"[^\\\"]*\\\"|'[^']*')*>");
    private static final Pattern ATTR=Pattern.compile("(?is)\\s+([a-z][a-z0-9_:-]*)\\s*=\\s*(?:\\\"([^\\\"]*)\\\"|'([^']*)'|([^\\s>]+))");
    private AttendanceWebIdentity(){}
    static long parse(String html)throws IOException {
        if(html==null||html.length()>2*1024*1024)throw new IOException("Invalid profile");
        String body=html.replaceAll("(?is)<!--.*?-->|<(script|style|textarea)\\b[^>]*>.*?</\\1\\s*>","");
        Matcher inputs=INPUT.matcher(body);long found=0;
        while(inputs.find()){
            Matcher attrs=ATTR.matcher(inputs.group());String id=null,value=null;
            while(attrs.find()){
                String key=attrs.group(1),v=attrs.group(2)!=null?attrs.group(2):attrs.group(3)!=null?attrs.group(3):attrs.group(4);
                if(key.equalsIgnoreCase("id")){if(id!=null)throw new IOException("Duplicate profile attribute");id=v;}
                if(key.equalsIgnoreCase("value")){if(value!=null)throw new IOException("Duplicate profile attribute");value=v;}
            }
            if(!"userId".equals(id))continue;
            if(found!=0||value==null||!value.matches("[1-9][0-9]{0,15}"))throw new IOException("Invalid profile identity");
            found=Long.parseLong(value);
        }
        if(found==0)throw new IOException("Profile identity missing");return found;
    }
    static long read(String cookie,String ua)throws IOException {
        if(cookie==null||cookie.isBlank()||cookie.contains("\r")||cookie.contains("\n"))throw new IOException("Session missing");
        HttpsURLConnection c=(HttpsURLConnection)new URL(PROFILE).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setRequestMethod("GET");c.setUseCaches(false);
            c.setConnectTimeout(3500);c.setReadTimeout(3500);
            c.setRequestProperty("Cookie",cookie);c.setRequestProperty("Accept","text/html");
            if(ua!=null&&!ua.contains("\r")&&!ua.contains("\n"))c.setRequestProperty("User-Agent",ua);
            if(c.getResponseCode()!=200||c.getContentType()==null||!c.getContentType().toLowerCase(java.util.Locale.ROOT).startsWith("text/html"))throw new IOException("Profile unavailable");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];for(int n;(n=in.read(buf))!=-1;){if(out.size()+n>2*1024*1024)throw new IOException("Profile too large");out.write(buf,0,n);}
                return parse(out.toString(StandardCharsets.UTF_8));
            }
        }finally{c.disconnect();}
    }
}
