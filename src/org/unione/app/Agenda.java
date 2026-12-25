package org.unione.app;
import java.time.*;
import java.util.*;
import java.util.regex.*;

final class Agenda {
    static final int[] START={0,480,525,585,630,675,780,825,885,930,975,1080,1125,1170};
    static final Pattern SLOT=Pattern.compile("第\\s*(\\d+)(?:\\s*[-—~至]\\s*(\\d+))?\\s*节");
    static final Pattern RANGE=Pattern.compile("(\\d+)(?:\\s*[-—~至]\\s*(\\d+))?");
    record Slot(int first,int last) {
        int begin(){return START[first];}
        int end(){return START[last]+45;}
        String time(){return format(begin())+"–"+format(end());}
    }
    static Slot parse(String value){
        Matcher m=SLOT.matcher(value);
        if(!m.find())return null;
        int a=Integer.parseInt(m.group(1)),b=m.group(2)==null?a:Integer.parseInt(m.group(2));
        return a>0&&b>=a&&b<START.length?new Slot(a,b):null;
    }
    static String format(int n){return String.format(Locale.ROOT,"%02d:%02d",n/60,n%60);}
    static boolean occurs(String v,long week){
        int pos=v.indexOf('节');
        if(pos<0)return true;
        boolean known=false;
        for(String part:v.substring(pos+1).split("[,，、;；]")){
            Matcher m=RANGE.matcher(part);
            while(m.find()){
                known=true;
                int a=Integer.parseInt(m.group(1)),b=m.group(2)==null?a:Integer.parseInt(m.group(2));
                if(week>=a&&week<=b&&!(part.contains("单")&&week%2==0)&&!(part.contains("双")&&week%2!=0))return true;
            }
        }
        return !known;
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