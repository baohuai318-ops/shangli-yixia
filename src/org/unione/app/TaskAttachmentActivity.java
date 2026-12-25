package org.unione.app;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.CookieManager;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;

public final class TaskAttachmentActivity extends Activity {
    private static final long MAX=25L*1024*1024;
    private static final int SAVE=671;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private LinearLayout root,tools;private TextView status,position;private Button save,prev,next;private ZoomImage image;
    private volatile File file;private String name,url,mime;private int page=0,pages=0;
    private boolean pdf;private volatile boolean closed;private ScrollView wordView;private TextView wordText;
    static boolean allowed(String link){
        if(link==null)return false;
        try{Uri u=Uri.parse(link);return "https".equals(u.getScheme())&&"1906.usst.edu.cn".equals(u.getHost())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getPath()!=null&&u.getPath().matches("/api/uploads/reference/[0-9]+/blob")&&u.getQuery()==null&&u.getFragment()==null;}catch(Exception e){return false;}
    }
    private int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
    private TextView label(String value,int size,int color){TextView t=new TextView(this);t.setText(value);Chrome.type(t,size);t.setTextColor(getColor(color));t.setPadding(dp(16),dp(10),dp(16),dp(10));return t;}
    private Button button(String text,Runnable onClick){Button t=new Button(this);t.setText(text);t.setAllCaps(false);t.setTextColor(getColor(R.color.accent));t.setElevation(0);t.setStateListAnimator(null);GradientDrawable b=new GradientDrawable();b.setColor(getColor(R.color.tint));b.setCornerRadius(dp(22));t.setBackground(b);t.setOnClickListener(v->onClick.run());return t;}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);url=getIntent().getStringExtra("url");name=getIntent().getStringExtra("name");
        if(!allowed(url)||name==null||name.isBlank()||name.length()>260){finish();return;}
        name=name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_");if(name.isBlank())name="作业附件";
        WebProfiles.prepare(true);
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(getColor(R.color.paper));root.setPadding(dp(8),dp(8),dp(8),dp(8));
        root.addView(button("‹ 返回",this::finish),-1,-2);root.addView(label(name,20,R.color.ink),-1,-2);
        status=label("正在读取学校附件…",14,R.color.muted);root.addView(status,-1,-2);
        image=new ZoomImage(this);image.setContentDescription("作业附件预览");root.addView(image,new LinearLayout.LayoutParams(-1,0,1));
        wordView=new ScrollView(this);wordView.setFillViewport(true);wordView.setVisibility(View.GONE);
        wordText=label("",16,R.color.ink);wordText.setTextIsSelectable(true);wordText.setLineSpacing(dp(5),1.08f);
        wordText.setPadding(dp(18),dp(16),dp(18),dp(32));
        GradientDrawable paper=new GradientDrawable();paper.setColor(getColor(R.color.surface));paper.setCornerRadius(dp(20));wordText.setBackground(paper);
        wordView.addView(wordText,new ScrollView.LayoutParams(-1,-2));root.addView(wordView,new LinearLayout.LayoutParams(-1,0,1));
        tools=new LinearLayout(this);tools.setGravity(Gravity.CENTER);prev=button("上一页",()->change(-1));next=button("下一页",()->change(1));position=label("",14,R.color.muted);
        tools.addView(prev);tools.addView(position);tools.addView(next);tools.setVisibility(View.GONE);root.addView(tools,-1,-2);
        save=button("保存附件",this::chooseSave);save.setEnabled(false);root.addView(save,-1,-2);
        Chrome.install(this,root);io.execute(this::download);
    }
    private static final class AttachmentError extends IOException{AttachmentError(String message){super(message);}}
    private void download(){
        File dst=null;HttpURLConnection connection=null;
        try{
            String hop=url;int code=-1;
            for(int redirects=0;redirects<=5;redirects++){
                String cookie=CookieManager.getInstance().getCookie(hop);
                if(cookie==null||cookie.isBlank())throw new AttachmentError("请先在账号管理同步一网畅学。");
                connection=(HttpURLConnection)new URL(hop).openConnection();
                connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(12000);connection.setReadTimeout(18000);
                connection.setRequestProperty("Cookie",cookie);connection.setRequestProperty("User-Agent",android.webkit.WebSettings.getDefaultUserAgent(this));connection.setRequestProperty("Referer","https://1906.usst.edu.cn/");connection.setRequestProperty("Accept","application/pdf,application/octet-stream,image/*,*/*");
                code=connection.getResponseCode();
                if(code<300||code>=400)break;
                String location=connection.getHeaderField("Location");if(location==null)throw new AttachmentError("学校未返回有效附件地址。");
                URL next=new URL(new URL(hop),location);if("http".equals(next.getProtocol())&&"1906.usst.edu.cn".equals(next.getHost())&&next.getUserInfo()==null&&(next.getPort()==-1||next.getPort()==80))next=new URL("https",next.getHost(),-1,next.getFile());
                if(!"https".equals(next.getProtocol())||!"1906.usst.edu.cn".equals(next.getHost())||next.getUserInfo()!=null||next.getPort()==0||next.getPort()>65535)throw new AttachmentError("学校附件跳转至独立服务："+next.getProtocol()+"://"+next.getHost()+(next.getPort()>0?":"+next.getPort():"")+"，暂未验证该服务授权。");
                if(next.getPath().toLowerCase(java.util.Locale.ROOT).contains("login"))throw new AttachmentError("学校附件需要重新认证，请先同步一网畅学。");
                for(String set:connection.getHeaderFields().keySet())if(set!=null&&set.equalsIgnoreCase("Set-Cookie"))for(String value:connection.getHeaderFields().get(set))CookieManager.getInstance().setCookie(hop,value);
                CookieManager.getInstance().flush();connection.disconnect();connection=null;hop=next.toString();
            }
            if(connection==null||code!=200)throw new AttachmentError("学校附件返回 HTTP "+code+"，未成功读取。");
            if(connection.getContentLengthLong()>MAX)throw new IOException("附件超过 25 MB，暂不支持预览。");
            String detected=connection.getContentType();if(detected!=null&&detected.toLowerCase().contains("text/html"))throw new AttachmentError("平台返回登录页面，请重新认证。");
            dst=File.createTempFile("work-attachment-",".bin",getCacheDir());
            try(InputStream in=connection.getInputStream();OutputStream out=new FileOutputStream(dst)){byte[] buf=new byte[8192];long total=0;int n;while((n=in.read(buf))!=-1){if(closed)throw new IOException();total+=n;if(total>MAX)throw new IOException("附件超过 25 MB，暂不支持预览。");out.write(buf,0,n);}if(total==0)throw new IOException("附件内容为空。");}
            if(closed){dst.delete();return;}file=dst;dst=null;
            mime=detected;String lower=name.toLowerCase(java.util.Locale.ROOT);if(lower.endsWith(".pdf"))mime="application/pdf";else if(lower.endsWith(".doc"))mime="application/msword";else if(lower.endsWith(".docx"))mime="application/vnd.openxmlformats-officedocument.wordprocessingml.document";else if(mime==null||mime.isBlank())mime="application/octet-stream";
            if("application/pdf".equals(mime)){
                try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd)){pages=renderer.getPageCount();pdf=pages>0;}
                catch(Exception e){pdf=false;}
            }
            boolean isWord="application/msword".equals(mime)||"application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(mime);
            if(isWord){
                try{
                    WordPreview.Result preview=WordPreview.read(file);
                    runOnUiThread(()->{if(closed)return;image.setVisibility(View.GONE);wordText.setText(preview.text());wordView.setVisibility(View.VISIBLE);save.setEnabled(true);
                        status.setText(preview.truncated()?"Word 轻量预览 · 内容较长，仅展示部分文字；复杂公式、图片可能不完整":"Word 轻量预览 · 复杂公式、图片可能不完整，可保存原文件");});
                }catch(Exception e){runOnUiThread(()->{if(closed)return;image.setVisibility(View.GONE);wordView.setVisibility(View.VISIBLE);wordText.setText("此文档可能已加密、损坏或不支持文字预览。原文件仍可保存。");status.setText("Word 暂无法预览");save.setEnabled(true);});}
                return;
            }
            if(pdf){render(0);}else if(mime.startsWith("image/")){
                BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getPath(),opt);if(opt.outWidth>0&&opt.outHeight>0&&(long)opt.outWidth*opt.outHeight<50000000){
                    opt.inSampleSize=(long)opt.outWidth*opt.outHeight>10000000?2:1;opt.inJustDecodeBounds=false;Bitmap b=BitmapFactory.decodeFile(file.getPath(),opt);if(b!=null)runOnUiThread(()->{if(!closed)image.set(b);});
                }
            }
            runOnUiThread(()->{if(closed)return;save.setEnabled(true);status.setText(pdf?"PDF 预览 · 可缩放":mime.startsWith("image/")?"图片附件":"附件已读取，可保存到设备中");tools.setVisibility(pdf?View.VISIBLE:View.GONE);});
        }catch(Exception e){if(dst!=null)dst.delete();runOnUiThread(()->{if(!closed)status.setText(e instanceof AttachmentError?e.getMessage():e instanceof java.net.SocketTimeoutException?"附件读取超时，请稍后重试。":"附件读取失败，请重试或重新登录。");});}
        finally{if(connection!=null)connection.disconnect();}
    }
    private void change(int delta){if(!pdf||file==null)return;int target=page+delta;if(target<0||target>=pages)return;page=target;prev.setEnabled(false);next.setEnabled(false);io.execute(()->render(target));}
    private void render(int target){
        if(closed||file==null)return;
        try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(fd);PdfRenderer.Page p=renderer.openPage(target)){
            float zoom=Math.min(1800f/p.getWidth(),2200f/p.getHeight());Bitmap bitmap=Bitmap.createBitmap(Math.max(1,(int)(p.getWidth()*zoom)),Math.max(1,(int)(p.getHeight()*zoom)),Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.WHITE);p.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            runOnUiThread(()->{if(closed){bitmap.recycle();return;}image.set(bitmap);position.setText((target+1)+" / "+pages);prev.setEnabled(target>0);next.setEnabled(target+1<pages);});
        }catch(Exception e){runOnUiThread(()->{if(!closed)status.setText("预览暂不可用，可保存文件。");});}
    }
    private void chooseSave(){if(file==null)return;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(mime==null?"application/octet-stream":mime).addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name),SAVE);}
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(req!=SAVE||result!=RESULT_OK||data==null||data.getData()==null||file==null)return;
        Uri target=data.getData();io.execute(()->{try(InputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(target,"w")){if(out==null)throw new IOException();in.transferTo(out);runOnUiThread(()->Toast.makeText(this,"附件已保存",Toast.LENGTH_SHORT).show());}catch(Exception e){runOnUiThread(()->Toast.makeText(this,"保存失败",Toast.LENGTH_SHORT).show());}});
    }
    @Override protected void onDestroy(){closed=true;io.shutdownNow();File f=file;if(f!=null)f.delete();super.onDestroy();}
}