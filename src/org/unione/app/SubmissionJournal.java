package org.unione.app;
import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
/** The journal stores only a task hash and submission state, never the homework or account. */
final class SubmissionJournal{
    private static boolean valid(String k){return k!=null&&k.matches("(?:USST|CHAOXING)-[0-9a-f]{64}");}
    private static File dir(Context c){return new File(c.getFilesDir(),"submission-journal");}
    private static AtomicFile path(Context c,String k){if(!valid(k))return null;return new AtomicFile(new File(dir(c),k));}
    static String state(Context c,String k){AtomicFile f=path(c,k);if(f==null)return "";try{return new String(f.readFully(),StandardCharsets.UTF_8);}catch(Exception e){return "";}}
    static boolean put(Context c,String k,String state){if(!state.equals("PENDING")&&!state.equals("VERIFIED"))return false;AtomicFile f=path(c,k);if(f==null)return false;dir(c).mkdirs();FileOutputStream out=null;try{out=f.startWrite();out.write(state.getBytes(StandardCharsets.UTF_8));f.finishWrite(out);return true;}catch(Exception e){if(out!=null)f.failWrite(out);return false;}}
    static void clear(Context c,String k){AtomicFile f=path(c,k);if(f!=null)f.delete();}
    static void clearSource(Context c,String source){if(!"USST".equals(source)&&!"CHAOXING".equals(source))return;File[] files=dir(c).listFiles();if(files!=null)for(File f:files)if(valid(f.getName())&&f.getName().startsWith(source+"-"))new AtomicFile(f).delete();}
    static void clearAll(Context c){File[] files=dir(c).listFiles();if(files!=null)for(File f:files)if(valid(f.getName()))new AtomicFile(f).delete();}
}