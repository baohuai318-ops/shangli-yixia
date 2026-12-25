package org.unione.app;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;

/** Pure validation and serialization for explicitly selected official attachments. */
final class CxAttachmentPolicy {
    static final int FILE_LIMIT=5*1024*1024,MAX_FILES=3;
    static final String TOKEN_URL="https://pan-yz.chaoxing.com/api/token/uservalid";
    static final String UPLOAD_URL="https://pan-yz.chaoxing.com/upload";
    private static final Set<String> EXT=Set.of("jpg","jpeg","png","webp","pdf","doc","docx","ppt","pptx","xls","xlsx","txt");
    private CxAttachmentPolicy(){}
    static String extension(String name){
        if(name==null||name.isBlank()||name.length()>150||name.getBytes(StandardCharsets.UTF_8).length>450||
                !name.equals(name.trim())||name.matches(".*[\\\\/:*?\"<>|].*")||name.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT||Character.getType(c)==Character.LINE_SEPARATOR||Character.getType(c)==Character.PARAGRAPH_SEPARATOR))return "";
        int dot=name.lastIndexOf('.');
        if(dot<=0||dot==name.length()-1)return "";
        String ext=name.substring(dot+1).toLowerCase(Locale.ROOT);
        return EXT.contains(ext)?ext:"";
    }
    static boolean validSize(long size){return size>0&&size<=FILE_LIMIT;}
    static boolean validObjectId(String id){return id!=null&&id.matches("[a-zA-Z0-9_-]{8,128}");}
    static boolean validToken(String token){return token!=null&&token.matches("[a-zA-Z0-9._~+/=-]{6,1024}");}
    static String uid(String cookie){
        if(cookie==null||cookie.length()>32000||cookie.contains("\r")||cookie.contains("\n"))return "";
        String uid="";
        for(String pair:cookie.split(";")){
            String[] kv=pair.trim().split("=",2);if(kv.length!=2||!Set.of("UID","_uid").contains(kv[0]))continue;
            String value=kv[1];if(!value.matches("[0-9]{1,24}")||!uid.isEmpty()&&!uid.equals(value))return "";
            uid=value;
        }
        return uid;
    }
    static boolean sameAccount(String first,String second){String x=uid(first),y=uid(second);return !x.isEmpty()&&x.equals(y);}
    static String mime(String ext){return switch(ext){
        case "jpg","jpeg" -> "image/jpeg";case "png"->"image/png";case "webp"->"image/webp";
        case "pdf"->"application/pdf";case "doc"->"application/msword";case "docx"->"application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        case "ppt"->"application/vnd.ms-powerpoint";case "pptx"->"application/vnd.openxmlformats-officedocument.presentationml.presentation";
        case "xls"->"application/vnd.ms-excel";case "xlsx"->"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        case "txt"->"text/plain";default->"application/octet-stream";
    };}
    static String sizeText(long bytes){
        if(!validSize(bytes))throw new IllegalArgumentException("attachment size");
        if(bytes>=1024*1024)return String.format(Locale.US,"%.2fM",bytes/1048576.0);
        if(bytes>=1024)return String.format(Locale.US,"%.2fK",bytes/1024.0);
        return bytes+"B";
    }
    static String encodeName(String json){
        try{return Base64.getEncoder().encodeToString(URLEncoder.encode(json,"UTF-8").getBytes(StandardCharsets.UTF_8));}catch(java.io.UnsupportedEncodingException impossible){throw new IllegalStateException(impossible);}
    }
}