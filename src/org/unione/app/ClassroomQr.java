package org.unione.app;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

final class ClassroomQr {
    static String decode(byte[] y,int width,int height){
        if(y==null||width<=0||height<=0||(long)width*height>y.length)return null;
        try{
            var source=new PlanarYUVLuminanceSource(y,width,height,0,0,width,height,false);
            return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
        }catch(ReaderException|RuntimeException unreadable){return null;}
    }
    static boolean current(AttendanceApi.Snapshot snapshot,long user,long event,long course,String link){
        if(snapshot==null||snapshot.userId()!=user)return false;
        for(var item:snapshot.events()){
            if(item.id()==event&&item.courseId()==course)return AttendanceNativePolicy.matchesSchoolLink(item,link);
        }
        return false;
    }
}
