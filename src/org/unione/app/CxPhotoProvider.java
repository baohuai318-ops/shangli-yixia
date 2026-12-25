package org.unione.app;

import android.content.*;
import android.database.*;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;

/** One-time camera grants to random, app-private captures; never exposes other files. */
public final class CxPhotoProvider extends ContentProvider {
    private static final String DIR="cx-photo-captures";
    private static final long RAW_LIMIT=25L*1024*1024;
    @Override public boolean onCreate(){return true;}
    static String authority(Context c){return c.getPackageName()+".cxphotos";}
    private static File dir(Context c){return new File(c.getCacheDir(),DIR);}
    static Uri create(Context c)throws IOException{
        File root=dir(c);if(!root.isDirectory()&&!root.mkdirs())throw new IOException("capture unavailable");
        File[] stale=root.listFiles();
        if(stale!=null)for(File f:stale)if(f.isFile()&&f.getName().matches("[a-f0-9]{32}\\.jpg")&&System.currentTimeMillis()-f.lastModified()>86400000L)f.delete();
        String name=UUID.randomUUID().toString().replace("-","")+".jpg";
        File f=new File(root,name);if(!f.createNewFile())throw new IOException("capture unavailable");
        return new Uri.Builder().scheme("content").authority(authority(c)).appendPath(name).build();
    }
    static boolean own(Context c,Uri uri){
        return uri!=null&&"content".equals(uri.getScheme())&&authority(c).equals(uri.getAuthority())&&uri.getQuery()==null&&uri.getFragment()==null&&uri.getPathSegments().size()==1&&uri.getLastPathSegment().matches("[a-f0-9]{32}\\.jpg");
    }
    static File file(Context c,Uri uri)throws FileNotFoundException{
        if(!own(c,uri))throw new FileNotFoundException();
        File f=new File(dir(c),uri.getLastPathSegment());
        if(!f.isFile())throw new FileNotFoundException();
        return f;
    }
    static void delete(Context c,Uri uri){
        if(!own(c,uri))return;
        try{c.revokeUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}catch(Exception ignored){}
        try{file(c,uri).delete();}catch(Exception ignored){}
    }
    static long normalize(Context c,Uri uri)throws Exception{
        File f=file(c,uri);if(f.length()<=0||f.length()>RAW_LIMIT)throw new IOException("capture size");
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.getPath(),bounds);
        if(bounds.outWidth<100||bounds.outHeight<100||bounds.outWidth>16000||bounds.outHeight>16000||!"image/jpeg".equals(bounds.outMimeType))throw new IOException("capture type");
        int scale=1;while(Math.max(bounds.outWidth,bounds.outHeight)/scale>3200||(long)(bounds.outWidth/scale)*(bounds.outHeight/scale)>8000000L)scale*=2;
        BitmapFactory.Options read=new BitmapFactory.Options();read.inSampleSize=scale;
        Bitmap source=BitmapFactory.decodeFile(f.getPath(),read);if(source==null)throw new IOException("capture read");
        Bitmap finalImage=source;File tmp=null;
        try{
            ExifInterface exif=new ExifInterface(f.getPath());int orientation=exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL);
            Matrix transform=new Matrix();
            switch(orientation){
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.setScale(-1,1);
                case ExifInterface.ORIENTATION_ROTATE_180 -> transform.setRotate(180);
                case ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.setScale(1,-1);
                case ExifInterface.ORIENTATION_TRANSPOSE -> {transform.setRotate(90);transform.postScale(-1,1);}
                case ExifInterface.ORIENTATION_ROTATE_90 -> transform.setRotate(90);
                case ExifInterface.ORIENTATION_TRANSVERSE -> {transform.setRotate(-90);transform.postScale(-1,1);}
                case ExifInterface.ORIENTATION_ROTATE_270 -> transform.setRotate(-90);
                default -> {}
            }
            if(!transform.isIdentity())finalImage=Bitmap.createBitmap(source,0,0,source.getWidth(),source.getHeight(),transform,true);
            tmp=File.createTempFile("capture-", ".tmp",dir(c));
            for(int quality:new int[]{90,82,72}){
                try(FileOutputStream out=new FileOutputStream(tmp)){if(!finalImage.compress(Bitmap.CompressFormat.JPEG,quality,out))throw new IOException("capture encode");out.getFD().sync();}
                if(CxAttachmentPolicy.validSize(tmp.length())){
                    try(InputStream in=new FileInputStream(tmp);OutputStream out=new FileOutputStream(f)){
                        byte[] buffer=new byte[16384];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                    }
                    if(f.length()!=tmp.length())throw new IOException("capture incomplete");
                    return f.length(); // re-encoding removes EXIF/GPS metadata
                }
            }
            throw new IOException("capture too large");
        }finally{if(tmp!=null)tmp.delete();if(finalImage!=source)finalImage.recycle();source.recycle();}
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        File f=file(getContext(),uri);
        if("r".equals(mode))return ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
        if("w".equals(mode)||"wt".equals(mode))return ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_WRITE_ONLY|ParcelFileDescriptor.MODE_TRUNCATE);
        if("rw".equals(mode)||"rwt".equals(mode))return ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_WRITE|("rwt".equals(mode)?ParcelFileDescriptor.MODE_TRUNCATE:0));
        throw new FileNotFoundException();
    }
    @Override public String getType(Uri uri){return own(getContext(),uri)?"image/jpeg":null;}
    @Override public Cursor query(Uri uri,String[] projection,String sel,String[] args,String sort){
        try{File f=file(getContext(),uri);String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            MatrixCursor cursor=new MatrixCursor(cols);Object[] values=new Object[cols.length];
            for(int i=0;i<cols.length;i++)if(OpenableColumns.DISPLAY_NAME.equals(cols[i]))values[i]="作业拍照.jpg";else if(OpenableColumns.SIZE.equals(cols[i]))values[i]=f.length();
            cursor.addRow(values);return cursor;
        }catch(FileNotFoundException e){return null;}
    }
    @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues v,String sel,String[] args){throw new UnsupportedOperationException();}
}