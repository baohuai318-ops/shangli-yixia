package org.unione.app;
import com.google.zxing.*;
import com.google.zxing.qrcode.QRCodeWriter;
import java.util.List;
public class ClassroomQrTest{
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        String link="https://1906.usst.edu.cn/scanner-jumper?p=4~29%213~fixture%210~c";
        var bits=new QRCodeWriter().encode(link,BarcodeFormat.QR_CODE,384,384);
        byte[] pixels=new byte[384*384*3/2];
        for(int y=0;y<384;y++)for(int x=0;x<384;x++)pixels[y*384+x]=bits.get(x,y)?0:(byte)255;
        String decoded=ClassroomQr.decode(pixels,384,384);
        check(link.equals(decoded));
        var item=new AttendanceApi.Event(81,12,"",AttendanceApi.Type.QR,false,AttendanceApi.State.UNKNOWN);
        var snap=new AttendanceApi.Snapshot(7,List.of(item));
        check(ClassroomQr.current(snap,7,81,12,decoded));
        check(!ClassroomQr.current(snap,8,81,12,decoded));
        check(!ClassroomQr.current(snap,7,82,12,decoded));
        check(!ClassroomQr.current(snap,7,81,13,decoded));
        check(!ClassroomQr.current(snap,7,81,12,decoded.replace("1906.","1906.bad.")));
        check(!ClassroomQr.current(snap,7,81,12,decoded.replace("4~29","4~30")));
        check(!ClassroomQr.current(snap,7,81,12,decoded.replace("0~c","0~d")));
        check(!ClassroomQr.current(new AttendanceApi.Snapshot(7,List.of()),7,81,12,decoded));
        check(ClassroomQr.decode(new byte[128],384,384)==null);
        System.out.println("School QR frame decode and matching passed");
    }
}
