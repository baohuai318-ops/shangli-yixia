package org.unione.app;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;
import java.nio.charset.StandardCharsets;
final class CalendarSource {
    static final String SITE="https://jwc.usst.edu.cn", INDEX=SITE+"/jxrl/list.htm";
    static final int LIMIT=8*1024*1024;
    static byte[] read(InputStream input,int limit)throws IOException{
        try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[16384];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new IOException();out.write(buf,0,n);}
            return out.toByteArray();
        }
    }
    static byte[] fetch(String url,int limit)throws IOException{
        if(!url.startsWith(SITE+"/"))throw new IOException();
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(6500);c.setReadTimeout(8000);c.setInstanceFollowRedirects(false);
        try{if(c.getResponseCode()!=200)throw new IOException();return read(c.getInputStream(),limit);}finally{c.disconnect();}
    }
    static String article(String html,int year)throws IOException{
        Matcher m=Pattern.compile("(?i)<a\\b[^>]*href=['\"](?:https://jwc\\.usst\\.edu\\.cn)?(/[0-9a-z/]+/page\\.htm)['\"][^>]*>[^<]*?([0-9]{4})[-—/年]+([0-9]{4})学年[^<]*校历").matcher(html);
        while(m.find())if(Integer.parseInt(m.group(2))==year&&Integer.parseInt(m.group(3))==year+1)return SITE+m.group(1);
        throw new IOException();
    }
    static List<String> photos(String html)throws IOException{
        int i=html.indexOf("wp_articlecontent");if(i<0)throw new IOException();
        int j=html.indexOf("</div>",i);
        Matcher m=Pattern.compile("(?i)<img\\b[^>]*?\\ssrc=['\"](?:https://jwc\\.usst\\.edu\\.cn)?(/_upload/article/images/[a-z0-9/_.-]+\\.(?:png|jpg|jpeg))['\"]").matcher(html.substring(i,j<0?html.length():j));
        List<String> out=new ArrayList<>();
        while(m.find())if(!m.group(1).contains(".."))out.add(SITE+m.group(1));
        if(out.size()!=2)throw new IOException();return out;
    }
    static List<String> urls(int year)throws IOException{
        String page=article(new String(fetch(INDEX,1024*1024),StandardCharsets.UTF_8),year);
        return photos(new String(fetch(page,1024*1024),StandardCharsets.UTF_8));
    }
}