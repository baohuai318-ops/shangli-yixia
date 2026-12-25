package org.unione.app;

import android.content.Context;
import java.io.*;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Private local text only; no provider session, account identifier, URL or image data. */
final class CxNativeDrafts {
    private static final int MAGIC=0x43584431,MAX_BYTES=400000;
    private CxNativeDrafts(){}
    record Loaded(boolean exists,Map<String,String> values){}
    private static Store store(Context c){return new Store(new File(c.getNoBackupFilesDir(),"cx-native-drafts"));}
    static String scope(Context c){return store(c).scope();}
    static boolean current(Context c,String scope){return store(c).current(scope);}
    static Loaded load(Context c,String scope,String key,String binding,String form){return store(c).load(scope,key,binding,form);}
    static boolean save(Context c,String scope,String key,String binding,String form,Map<String,String> values){return store(c).save(scope,key,binding,form,values);}
    static boolean clearAll(Context c){return store(c).clearAll();}
    static boolean clearWork(Context c,String key){return store(c).clearWork(null,key);}
    static boolean clearWork(Context c,String scope,String key){return store(c).clearWork(scope,key);}
    static String hash(String... parts){
        try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            for(String p:parts){byte[] bytes=(p==null?"":p).getBytes(StandardCharsets.UTF_8);d.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());d.update(bytes);}
            StringBuilder h=new StringBuilder();for(byte b:d.digest())h.append(String.format(Locale.ROOT,"%02x",b&255));return h.toString();
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    private static boolean validKey(String k){return k!=null&&k.matches("CHAOXING-[0-9a-f]{64}");}
    private static boolean validHash(String k){return k!=null&&k.matches("[0-9a-f]{64}");}
    private static boolean validScope(String k){return k!=null&&k.matches("[a-f0-9-]{36}");}
    private static boolean validAnswers(Map<String,String> answers){
        if(answers==null||answers.size()>40)return false;
        long total=0;for(var e:answers.entrySet()){
            String k=e.getKey(),v=e.getValue();if(k==null||!k.matches("[0-9]{1,24}")||v==null||v.length()>50000)return false;
            total+=v.getBytes(StandardCharsets.UTF_8).length;if(total>MAX_BYTES-1024)return false;
        }return true;
    }
    private static void put(DataOutputStream out,String s)throws IOException{
        byte[] b=s.getBytes(StandardCharsets.UTF_8);out.writeInt(b.length);out.write(b);
    }
    private static String get(DataInputStream in,int max)throws IOException{
        int n=in.readInt();if(n<0||n>max)throw new IOException("length");
        byte[] b=new byte[n];in.readFully(b);return new String(b,StandardCharsets.UTF_8);
    }
    private static byte[] encode(String scope,String binding,String form,Map<String,String> answers)throws IOException{
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();try(DataOutputStream out=new DataOutputStream(buffer)){
            out.writeInt(MAGIC);put(out,scope);put(out,binding);put(out,form);out.writeInt(answers.size());
            for(var e:answers.entrySet()){put(out,e.getKey());put(out,e.getValue());}
        }byte[] result=buffer.toByteArray();if(result.length>MAX_BYTES)throw new IOException("size");return result;
    }
    private static Loaded decode(byte[] data,String scope,String binding,String form)throws IOException{
        if(data.length>MAX_BYTES)return new Loaded(false,Map.of());
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(data))){
            if(in.readInt()!=MAGIC||!scope.equals(get(in,100))||!binding.equals(get(in,100))||!form.equals(get(in,100)))return new Loaded(false,Map.of());
            int count=in.readInt();if(count<0||count>40)throw new IOException("count");
            Map<String,String> answers=new LinkedHashMap<>();
            for(int i=0;i<count;i++)if(answers.put(get(in,64),get(in,MAX_BYTES))!=null)throw new IOException("duplicate");
            if(in.read()!=-1||!validAnswers(answers))throw new IOException("invalid");
            return new Loaded(true,Map.copyOf(answers));
        }
    }

    /** Same filesystem and exclusive lock across the main and Chaoxing processes. */
    static final class Store {
        private final File dir;
        Store(File dir){this.dir=dir;}
        private interface Locked<T>{T run()throws IOException;}
        private <T>T locked(T fallback,Locked<T> action){
            synchronized(CxNativeDrafts.class){
                try{
                    if(!dir.isDirectory()&&!dir.mkdirs())return fallback;
                    try(RandomAccessFile f=new RandomAccessFile(new File(dir,"lock"),"rw");FileLock lock=f.getChannel().lock()){
                        return action.run();
                    }
                }catch(Exception ignored){return fallback;}
            }
        }
        private File file(String key){return new File(dir,key+".draft");}
        private File generation(){return new File(dir,"scope");}
        private void atomic(File destination,byte[] bytes)throws IOException{
            File temporary=File.createTempFile("draft-write-",".tmp",dir);
            try{
                try(FileOutputStream out=new FileOutputStream(temporary)){out.write(bytes);out.getFD().sync();}
                Files.move(temporary.toPath(),destination.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            }finally{temporary.delete();}
        }
        private String readScope()throws IOException {
            File f=generation();if(!f.isFile()||f.length()>100)return "";
            String token=new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);
            return validScope(token)?token:"";
        }
        String scope(){return locked("",()->{
            String prior=readScope();if(!prior.isEmpty())return prior;
            String created=UUID.randomUUID().toString();atomic(generation(),created.getBytes(StandardCharsets.UTF_8));return created;
        });}
        boolean current(String scope){return validScope(scope)&&locked(false,()->scope.equals(readScope()));}
        Loaded load(String scope,String key,String binding,String form){
            Loaded absent=new Loaded(false,Map.of());
            if(!validScope(scope)||!validKey(key)||!validHash(binding)||!validHash(form))return absent;
            return locked(absent,()->{
                File f=file(key);if(!scope.equals(readScope())||!f.isFile()||f.length()>MAX_BYTES)return absent;
                return decode(Files.readAllBytes(f.toPath()),scope,binding,form);
            });
        }
        boolean save(String scope,String key,String binding,String form,Map<String,String> values){
            if(!validScope(scope)||!validKey(key)||!validHash(binding)||!validHash(form)||!validAnswers(values))return false;
            return locked(false,()->{
                if(!scope.equals(readScope()))return false;
                atomic(file(key),encode(scope,binding,form,values));return true;
            });
        }
        boolean clearWork(String scope,String key){
            if(!validKey(key))return false;
            return locked(false,()->{
                if(scope!=null&&(!validScope(scope)||!scope.equals(readScope())))return false;
                Files.deleteIfExists(file(key).toPath());return true;
            });
        }
        boolean clearAll(){
            return locked(false,()->{
                // Rotate first; a previously open form can never write into the
                // new scope even if deletion is interrupted.
                atomic(generation(),UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
                File[] files=dir.listFiles();if(files==null)return false;
                boolean ok=true;for(File f:files)if(f.getName().matches("CHAOXING-[0-9a-f]{64}\\.draft|draft-write-.*\\.tmp"))try{
                    Files.deleteIfExists(f.toPath());
                }catch(IOException e){ok=false;}
                return ok;
            });
        }
    }
}