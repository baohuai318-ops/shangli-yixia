package org.unione.app;
import java.time.*;
import java.util.*;
import java.util.regex.*;

final class Agenda {
    static final int[] START={0,480,525,585,630,675,780,825,885,930,975,1080,1125,1170};
    static final int PERIOD_MINUTES=40;
    static final Pattern SLOT=Pattern.compile("第\\s*(\\d+)(?:\\s*[-—~至]\\s*(\\d+))?\\s*节");
    static final Pattern RANGE=Pattern.compile("^(\\d{1,2})(?:[-—~至](\\d{1,2}))?(?:周)?(?:(?:[（(]([单双])周?[)）]周?|([单双])周?))?$");
    record Slot(int first,int last) {
        int begin(){return START[first];}
        int end(){return START[last]+PERIOD_MINUTES;}
        String time(){return format(begin())+"–"+format(end());}
    }
    static Slot parse(String value){
        Matcher m=SLOT.matcher(value);
        if(!m.find())return null;
        try{
            int a=Integer.parseInt(m.group(1)),b=m.group(2)==null?a:Integer.parseInt(m.group(2));
            return a>0&&b>=a&&b<START.length?new Slot(a,b):null;
        }catch(NumberFormatException invalid){return null;}
    }
    static String format(int n){return String.format(Locale.ROOT,"%02d:%02d",n/60,n%60);}
    private static List<int[]> ranges(String raw){
        if(raw==null||raw.isBlank()||raw.length()>200)return List.of();
        List<int[]> result=new ArrayList<>();
        for(String part:raw.replaceAll("\\s+","").split("[,，、;；]",-1)){
            Matcher m=RANGE.matcher(part);if(!m.matches())return List.of();
            int start=Integer.parseInt(m.group(1)),end=m.group(2)==null?start:Integer.parseInt(m.group(2));
            if(start<1||end<start||end>30)return List.of();
            String parity=m.group(3)==null?m.group(4):m.group(3);
            result.add(new int[]{start,end,"单".equals(parity)?1:"双".equals(parity)?2:0});
        }
        return result;
    }
    static boolean validWeeks(String raw){return !ranges(raw).isEmpty();}
    static boolean occurs(String v,long week){
        int pos=v.indexOf('节');if(pos<0)return false;
        String raw=v.substring(pos+1).trim();
        if(raw.isBlank())return true; // Legacy rows without a week label.
        for(int[] r:ranges(raw))if(week>=r[0]&&week<=r[1]&&
                !(r[2]==1&&week%2==0)&&!(r[2]==2&&week%2!=0))return true;
        return false;
    }
    static List<String> labels(List<Slot> a,int minute){
        if(a.isEmpty())return List.of();
        if(a.get(0).begin()>minute+10)return List.of("下节");
        return a.size()>1?List.of("这节","下节"):List.of("这节");
    }
    static long days(Instant now,Instant exam){
        if(exam==null||!exam.isAfter(now))return -1;
        long n=exam.atZone(AcademicTerm.SHANGHAI).toLocalDate().toEpochDay()-now.atZone(AcademicTerm.SHANGHAI).toLocalDate().toEpochDay();
        return n<=30?n:-1;
    }
}