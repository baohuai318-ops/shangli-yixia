package org.unione.app;
import android.os.*;
import android.graphics.*;
import android.widget.*;
import android.view.*;
import android.net.Uri;
import android.content.*;
import android.provider.MediaStore;
import android.util.AtomicFile;
import java.io.*;
import java.util.List;
import java.util.concurrent.*;
final class CalendarViewer {
    final DetailActivity a;
    final int year=AcademicTerm.now().year();
    final ZoomImage image;
    final TextView info;
    final LinearLayout tabs;
    final ImageButton save;
    
    static final ExecutorService io=Executors.newSingleThreadExecutor();
    Bitmap[] pages;int selected=0;
    int loadedYear;


    CalendarViewer(DetailActivity a,Bundle state){
        this.a=a;
        save=a.button(R.drawable.download,"保存图片到相册",this::save);save.setEnabled(false);
        tabs=new LinearLayout(a);tabs.setGravity(17);a.root.addView(tabs,-1,-2);
        for(int i=0;i<2;i++){
            int index=i;TextView t=a.label(i==0?"全年校历":"课时表",16,R.color.ink);
            t.setGravity(17);t.setMinimumHeight(a.dp(48));t.setOnClickListener(v->{selected=index;display();});
            tabs.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        }
        info=a.label("正在读取校历…",14,R.color.muted);info.setGravity(17);a.root.addView(info,-1,-2);
        image=new ZoomImage(a);a.root.addView(image,new LinearLayout.LayoutParams(-1,0,1));
        // Yearly calendar images are maintained in the app resources. No network request or refresh control.
        io.execute(()->{
            try{
                Bitmap[] bundled={decode(CalendarSource.read(a.getResources().openRawResource(R.raw.calendar1),CalendarSource.LIMIT)),
                    decode(CalendarSource.read(a.getResources().openRawResource(R.raw.calendar2),CalendarSource.LIMIT))};
                ready(bundled,2026);
            }catch(Exception e){a.runOnUiThread(()->info.setText("本版校历文件无法读取，请更新应用"));}
        });
    }    Bitmap decode(byte[] b)throws IOException{
        BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(b,0,b.length,opt);
        if(opt.outWidth<500||opt.outHeight<300||opt.outWidth>10000||opt.outHeight>10000||(long)opt.outWidth*opt.outHeight>10000000)throw new IOException();
        Bitmap result=BitmapFactory.decodeByteArray(b,0,b.length);if(result==null)throw new IOException();return result;
    }
    void ready(Bitmap[] pair,int y){
        a.runOnUiThread(()->{
            if(a.isDestroyed()||a.isFinishing())return;
            pages=pair;loadedYear=y;save.setEnabled(true);display();
        });
    }    void display(){
        if(pages==null)return;
        image.set(pages[selected]);info.setText(loadedYear+"–"+(loadedYear+1)+" 学年"+(loadedYear!=year?" · 非当前学年，请更新应用":""));
        for(int i=0;i<2;i++){
            TextView t=(TextView)tabs.getChildAt(i);
            t.setTextColor(a.getColor(selected==i?R.color.accent:R.color.muted));
            android.graphics.drawable.GradientDrawable shape=new android.graphics.drawable.GradientDrawable();
            shape.setCornerRadius(a.dp(12));shape.setColor(a.getColor(selected==i?R.color.tint:R.color.paper));t.setBackground(shape);
        }
    }
    void message(String s){Toast.makeText(a,s,Toast.LENGTH_SHORT).show();}
    void save(){
        if(pages==null)return;
        Bitmap current=pages[selected];String name="UniOne-"+loadedYear+"-"+(selected+1)+"-"+System.currentTimeMillis()+".png";
        if(Build.VERSION.SDK_INT<29){
            a.pending=current;
            a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("image/png").putExtra(Intent.EXTRA_TITLE,name),71);return;
        }
        save.setEnabled(false);
        io.execute(()->{
            ContentResolver resolver=a.getContentResolver();Uri uri=null;
            try{
                ContentValues values=new ContentValues();values.put("_display_name",name);values.put("mime_type","image/png");
                values.put("relative_path","Pictures/UniOne");values.put("is_pending",1);
                uri=resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                if(uri==null)throw new IOException();
                write(resolver,uri,current);
                values.clear();values.put("is_pending",0);if(resolver.update(uri,values,null,null)<1)throw new IOException();
                a.runOnUiThread(()->message("已保存到相册"));
            }catch(Exception e){
                if(uri!=null)try{resolver.delete(uri,null,null);}catch(Exception ignored){}
                a.runOnUiThread(()->message("保存失败，请重试"));
            }finally{a.runOnUiThread(()->save.setEnabled(true));}
        });
    }
    static void write(ContentResolver resolver,Uri uri,Bitmap bitmap)throws IOException{
        try(OutputStream out=resolver.openOutputStream(uri)){if(out==null||!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException();}
    }
}