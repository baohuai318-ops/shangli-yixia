package org.unione.app;
import android.content.SharedPreferences;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
public class QuickRefreshEpochTest {
 static void ok(boolean b,String reason){if(!b)throw new AssertionError(reason);}
 public static void main(String[] args)throws Exception {
  Map<String,Boolean> prefs=new HashMap<>();
  SharedPreferences settings=(SharedPreferences)Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),new Class[]{SharedPreferences.class},(proxy,m,a)->{
    if(m.getName().equals("contains"))return prefs.containsKey(a[0]);
    if(m.getName().equals("getBoolean"))return prefs.getOrDefault(a[0],(Boolean)a[1]);
    throw new AssertionError(m.getName());
  });
  Field f=MainActivity.class.getDeclaredField("QUICK_GENERATION");f.setAccessible(true);
  AtomicLong gen=(AtomicLong)f.get(null);
  Method valid=MainActivity.class.getDeclaredMethod("quickGenerationValid",long.class,SyncState.Source.class,SharedPreferences.class);
  valid.setAccessible(true);
  prefs.put("campus-connected",true);prefs.put("linked-CHAOXING",true);
  long old=gen.incrementAndGet();
  ok((Boolean)valid.invoke(null,old,SyncState.Source.USST,settings),"linked source accepts current generation");
  long newer=gen.incrementAndGet();
  ok(!(Boolean)valid.invoke(null,old,SyncState.Source.USST,settings),"old result rejected even if campus remains linked after reauth");
  ok(!(Boolean)valid.invoke(null,old,SyncState.Source.CHAOXING,settings),"old learning result rejected after transition");
  prefs.put("campus-connected",false);prefs.put("linked-USST",true);
  ok(!(Boolean)valid.invoke(null,newer,SyncState.Source.USST,settings),"explicit campus logout wins over stale platform flag");
  prefs.put("linked-CHAOXING",false);
  ok(!(Boolean)valid.invoke(null,newer,SyncState.Source.CHAOXING,settings),"learning logout rejects current generation too");
  prefs.put("campus-connected",true);
  ok((Boolean)valid.invoke(null,newer,SyncState.Source.USST,settings),"fresh authenticated generation allowed");
  System.out.println("QuickRefreshEpochTest PASS");
 }
}
