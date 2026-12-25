package org.unione.app;
import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.util.Base64;
/** No network, cookies or real files. Guard fixtures only. */
public final class CxAttachmentPolicyTest {
    static void yes(boolean value){if(!value)throw new AssertionError("guard mismatch");}
    static void no(boolean value){yes(!value);}
    public static void main(String[] args){
        yes(CxAttachmentPolicy.extension("课堂作业 1.PDF").equals("pdf"));
        yes(CxAttachmentPolicy.extension("作答.jpg").equals("jpg"));
        for(String s:new String[]{"../x.pdf","a\\b.pdf","x.pdf\n","x\r.pdf","a\".pdf","a:foo.pdf","x\u202E.pdf",".pdf","a.exe","a.pdf ","a/../x.pdf",""})yes(CxAttachmentPolicy.extension(s).isEmpty());
        yes(CxAttachmentPolicy.validSize(1));yes(CxAttachmentPolicy.validSize(CxAttachmentPolicy.FILE_LIMIT));
        no(CxAttachmentPolicy.validSize(0));no(CxAttachmentPolicy.validSize(CxAttachmentPolicy.FILE_LIMIT+1L));
        yes(CxAttachmentPolicy.sameAccount("UID=1234; dummy=abc","_uid=1234; other=foo"));
        no(CxAttachmentPolicy.sameAccount("_uid=1234","_uid=5678"));
        no(CxAttachmentPolicy.sameAccount("UID=1234; _uid=5678","UID=1234"));
        no(CxAttachmentPolicy.sameAccount("UID=1234\r\nFoo: x","UID=1234"));
        no(CxAttachmentPolicy.sameAccount("",""));
        yes(CxAttachmentPolicy.validObjectId("object-id_1234"));
        no(CxAttachmentPolicy.validObjectId("x../1234"));no(CxAttachmentPolicy.validObjectId("short"));
        yes(CxAttachmentPolicy.validToken("aaa=/.-def"));no(CxAttachmentPolicy.validToken("abc\r\nxyz"));
        yes(CxAttachmentPolicy.sizeText(20).equals("20B"));yes(CxAttachmentPolicy.sizeText(1024).equals("1.00K"));yes(CxAttachmentPolicy.sizeText(1048576).equals("1.00M"));
        String sample="{\"name\":\"课堂作业 1.pdf\"}";
        yes(URLDecoder.decode(new String(Base64.getDecoder().decode(CxAttachmentPolicy.encodeName(sample)),StandardCharsets.UTF_8),StandardCharsets.UTF_8).equals(sample));
        yes(CxAttachmentPolicy.TOKEN_URL.equals("https://pan-yz.chaoxing.com/api/token/uservalid"));
        yes(CxAttachmentPolicy.UPLOAD_URL.equals("https://pan-yz.chaoxing.com/upload"));
        System.out.println("29 local attachment filename, size, account scope, token, object/metadata guards passed");
    }
}