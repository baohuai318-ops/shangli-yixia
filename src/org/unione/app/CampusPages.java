package org.unione.app;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.util.AtomicFile;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;

final class CampusPages {
    private static final String ALUMNI="https://alumni.usst.edu.cn/_upload/article/images/9c/e4/4b182bc742cd98f20a7c140c775b/";
    private static final String ISO="https://iso.usst.edu.cn/_upload/article/images/8e/85/e03688df452f89ad47b427f0ccf9/";
    static final String[] NAMES={"军工路516号（北校区）","军工路334号（南校区）","军工路1100号（申江校区）","复兴中路校区"};
    private static final String PDF="https://iso.usst.edu.cn/_upload/article/files/8e/85/e03688df452f89ad47b427f0ccf9/";
    private static final String FLAT="https://www.usst.edu.cn/_upload/article/images/98/26/666f751b41f885ba31b585600352/934426e8-30c8-4a11-86c9-b0db6b7a82e6.png";
    private static final String[] URLS={FLAT,FLAT,ISO+"4865b585-274a-47a4-a9e4-f77ff1d17b70.jpg",
            ALUMNI+"408cc0fe-fcba-4ace-96dd-6d759e519591.jpg"};
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private static final int LIMIT=12*1024*1024;
    private static Bitmap decode(byte[] bytes)throws IOException{
       BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
       if(o.outWidth<250||o.outHeight<250||(long)o.outWidth*o.outHeight>65000000)throw new IOException("Invalid map image");
       o.inSampleSize=(long)o.outWidth*o.outHeight>18000000?2:1; o.inJustDecodeBounds=false;
       Bitmap result=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(result==null)throw new IOException("Invalid map");return result;
    }
    private static Bitmap pdf(File f)throws IOException{
        try(android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(f,android.os.ParcelFileDescriptor.MODE_READ_ONLY)){
            try(android.graphics.pdf.PdfRenderer renderer=new android.graphics.pdf.PdfRenderer(fd)){
                if(renderer.getPageCount()!=1)throw new IOException("Unexpected map page count");
                try(android.graphics.pdf.PdfRenderer.Page page=renderer.openPage(0)){
                    float scale=Math.min(4200f/page.getWidth(),4200f/page.getHeight());
                    int w=Math.max(1,Math.round(page.getWidth()*scale)),h=Math.max(1,Math.round(page.getHeight()*scale));
                    Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);image.eraseColor(Color.WHITE);
                    page.render(image,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    return image;
                }
            }
        }
    }
    private static byte[] download(String url)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setInstanceFollowRedirects(false);
        try{
            if(c.getResponseCode()!=200)throw new IOException("Map unavailable");
            return CalendarSource.read(c.getInputStream(),LIMIT);
        }finally{c.disconnect();}
    }
    static void map(DetailActivity a){
        FrameLayout canvas=new FrameLayout(a);canvas.setPadding(0,0,0,0);
        a.root.addView(canvas,new LinearLayout.LayoutParams(-1,0,1));
        ZoomImage image=new ZoomImage(a);image.setContentDescription("校区地图");canvas.addView(image,new FrameLayout.LayoutParams(-1,-1));
        TextView select=a.label("1100 · 申江  ▾",16,R.color.ink);
        select.setGravity(Gravity.CENTER);select.setPadding(a.dp(16),a.dp(9),a.dp(16),a.dp(9));select.setMinimumHeight(a.dp(46));
        boolean night=(a.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        GradientDrawable glass=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,night?new int[]{0xf729202b,0xe84f2939}:new int[]{0xcffffffF,0xc9fae9eb});
        glass.setCornerRadius(a.dp(26));glass.setStroke(a.dp(1),night?0xff754c60:0xffffffff);select.setBackground(glass);select.setElevation(a.dp(7));
        FrameLayout.LayoutParams sp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);sp.setMargins(a.dp(12),a.dp(10),a.dp(14),0);canvas.addView(select,sp);
        TextView status=a.label("",14,R.color.muted);status.setGravity(Gravity.CENTER);status.setPadding(a.dp(16),a.dp(12),a.dp(16),a.dp(12));round(a,status,R.color.surface,20);
        FrameLayout.LayoutParams ep=new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER);canvas.addView(status,ep);
        final int[] selected={2},sequence={0};
        final String[] titles={"516 · 北校区","334 · 南校区","1100 · 申江","复兴路"};
        final Runnable[] reload=new Runnable[1];
        reload[0]=()->{
            int current=selected[0],ticket=++sequence[0];select.setText(titles[current]+"  ▾");
            image.set(null);status.setVisibility(View.VISIBLE);status.setText("正在读取地图…");status.setOnClickListener(null);
            io.execute(()->{
                Bitmap value=null;boolean isPdf=false;
                AtomicFile cache=new AtomicFile(new File(a.getFilesDir(),"map-v3-"+(current==1?0:current)+".img"));
                if(current==2)value=BitmapFactory.decodeResource(a.getResources(),R.drawable.map_shenjiang);
                if(current==0||current==1)try(InputStream raw=a.getResources().openRawResource(R.drawable.map_military_flat)){value=decode(CalendarSource.read(raw,LIMIT));}catch(Exception ignored){}
                if(value==null)try{value=decode(cache.readFully());}catch(Exception ignored){}
                if(value==null)try{
                    byte[] bytes=download(URLS[current]);value=decode(bytes);
                    FileOutputStream os=cache.startWrite();try{os.write(bytes);cache.finishWrite(os);}catch(IOException e){cache.failWrite(os);}
                }catch(Exception ignored){}
                Bitmap result=value;
                a.runOnUiThread(()->{
                    if(a.isDestroyed()||a.isFinishing()||sequence[0]!=ticket)return;
                    if(result==null){status.setText("地图暂未加载 · 点击重试");status.setOnClickListener(v->reload[0].run());return;}
                    image.set(result);if(current==0)image.focusRegion(.45f,.32f,1.20f);else if(current==1)image.focusRegion(.64f,.55f,1.75f);status.setVisibility(View.GONE);
                });
            });
        };
        select.setOnClickListener(v->{
            LinearLayout choices=a.column();choices.setPadding(a.dp(6),a.dp(6),a.dp(6),a.dp(6));round(a,choices,R.color.surface,24);
            PopupWindow popup=new PopupWindow(choices,a.dp(190),-2,true);popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));popup.setOutsideTouchable(true);popup.setElevation(a.dp(12));
            for(int i=0;i<titles.length;i++){
                int n=i;TextView item=a.label(titles[n]+(selected[0]==n?"  ✓":""),16,selected[0]==n?R.color.accent:R.color.ink);
                item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(a.dp(14),a.dp(10),a.dp(12),a.dp(10));item.setMinimumHeight(a.dp(48));
                if(selected[0]==n)round(a,item,R.color.tint,18);
                item.setOnClickListener(x->{selected[0]=n;popup.dismiss();reload[0].run();});choices.addView(item,-1,-2);
            }
            popup.showAsDropDown(select,0,a.dp(6),Gravity.END);
        });
        reload[0].run();
    }    private static void round(DetailActivity a,View v,int fill,int radius){
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(a.getColor(fill));bg.setCornerRadius(a.dp(radius));v.setBackground(bg);
    }
}