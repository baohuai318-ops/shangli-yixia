package org.unione.app;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure conservative deadline extractor from a verified assignment row.
 * Format handling based on GPL-3.0 ChaoXingHtmlParser.cleanDeadline /
 * extractDeadlineFromText; independently written, without guessing a year/day/time.
 */
final class CxDirectWorkDeadline {
    private CxDirectWorkDeadline(){}
    static final ZoneId SHANGHAI=ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter OUT=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm",Locale.ROOT);
    private static final String ABS="(?:20\\d{2})[-/.年]\\d{1,2}[-/.月]\\d{1,2}日?\\s*(?:T|\\s)\\s*\\d{1,2}:\\d{1,2}(?::\\d{1,2})?";
    private static final Pattern PARTS=Pattern.compile("(20\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?\\s*(?:T|\\s)\\s*(\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}))?");
    private static final Pattern LABELED=Pattern.compile("(?i)(?:提交截止(?:时间)?|截止(?:时间)?|结束时间|deadline|due(?:\\s+date)?|end\\s*time)\\s*[:：]?\\s*("+ABS+")");
    private static final Pattern REVERSE=Pattern.compile("(?i)("+ABS+")\\s*(?:前完成|截止|结束)");
    private static final Pattern RANGE=Pattern.compile("("+ABS+")\\s*(?:至|到|~|～|—|\\s+-\\s+)\\s*("+ABS+")");
    private static final Pattern REMAIN=Pattern.compile("剩余(?:时间)?\\s*[:：]?\\s*([0-9]{1,3}\\s*天\\s*)?([0-9]{1,5}\\s*(?:小时|时)\\s*)?([0-9]{1,4}\\s*(?:分钟|分)\\s*)?([0-9]{1,3}\\s*(?:秒钟|秒)\\s*)?");
    record Value(String date,boolean estimated){}
    static final Value NONE=new Value("",false);
    static boolean deadlineAttribute(String k){
        return Set.of("data-endtime","data-end-time","endtime","end-time","data-deadline","deadline","data-deadlinetime","data-deadline-time","deadline-time","data-duetime","data-due-time","duetime","due-time").contains(k.toLowerCase(Locale.ROOT));
    }
    static boolean explicitTimeClass(String k){return Set.of("end-time","deadline","due-time","endtime","duetime","work-end-time","deadline-time").contains(k);}
    static boolean genericTimeClass(String k){return explicitTimeClass(k)||Set.of("time","status-time","work-time","date","rightBord","detailsHead","infoHead","time_box","c_999","remaining","remain-time","surplus-time").contains(k);}
    private static Instant exact(String raw){
        if(raw==null)return null;String text=raw.trim();
        try{
            Instant i;
            if(text.matches("[0-9]{13}"))i=Instant.ofEpochMilli(Long.parseLong(text));
            else if(text.matches("[0-9]{10}"))i=Instant.ofEpochSecond(Long.parseLong(text));
            else if(text.matches("20[0-9]{2}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}(:[0-9]{2}(\\.[0-9]+)?)?(Z|[+-][0-9]{2}:[0-9]{2})"))i=OffsetDateTime.parse(text).toInstant();
            else{
                Matcher m=PARTS.matcher(text);
                if(!m.matches())return null;
                int y=Integer.parseInt(m.group(1)),month=Integer.parseInt(m.group(2)),day=Integer.parseInt(m.group(3)),
                        hour=Integer.parseInt(m.group(4)),minute=Integer.parseInt(m.group(5)),second=m.group(6)==null?0:Integer.parseInt(m.group(6));
                i=LocalDateTime.of(y,month,day,hour,minute,second).atZone(SHANGHAI).toInstant();
            }
            return i.isBefore(Instant.parse("2000-01-01T00:00:00Z"))||!i.isBefore(Instant.parse("2100-01-01T00:00:00Z"))?null:i;
        }catch(RuntimeException invalid){return null;}
    }
    private static void add(Set<Instant> values,Instant i){if(i!=null)values.add(i.truncatedTo(ChronoUnit.MINUTES));}
    private static void explicitText(Set<Instant> values,String s){
        if(s==null||s.length()>100_000)return;
        String text=s.replace('\u00a0',' ').trim();
        for(Pattern p:List.of(LABELED,REVERSE,RANGE)){
            Matcher m=p.matcher(text);
            while(m.find())add(values,exact(m.group(p==RANGE?2:1)));
        }
    }
    private static long number(String part){if(part==null)return 0;return Long.parseLong(part.replaceAll("[^0-9]",""));}
    private static void relative(Set<Instant> values,String text,Instant serverDate){
        if(serverDate==null||text==null||text.length()>100_000)return;
        Matcher m=REMAIN.matcher(text);
        while(m.find())try{
            // At least minute precision; don't invent a deadline from "about a
            // day", missing units, or a countdown of zero.
            if(m.group(3)==null&&m.group(4)==null)continue;
            long days=number(m.group(1)),hours=number(m.group(2)),minutes=number(m.group(3)),seconds=number(m.group(4));
            if(days>0&&hours>23||m.group(2)!=null&&minutes>59||m.group(3)!=null&&seconds>59)continue;
            long duration=days*86400+hours*3600+minutes*60+seconds;
            if(duration<=0||duration>180L*86400)continue;
            add(values,serverDate.plusSeconds(duration));
        }catch(RuntimeException ignored){}
    }
    static Value extract(Collection<String> typed,Collection<String> timeTexts,Collection<String> rowTexts,Instant freshServerDate){
        Set<Instant> absolute=new HashSet<>();
        // Authoritative typed end/deadline attributes and explicit end-time nodes.
        for(String raw:typed){add(absolute,exact(raw));explicitText(absolute,raw);}
        // Explicit textual labels or two-full-date ranges (no unlabeled, ambiguous
        // start dates or yearless dates). Source UI is Shanghai local calendar.
        for(String raw:timeTexts)explicitText(absolute,raw);
        for(String raw:rowTexts)explicitText(absolute,raw);
        if(absolute.size()>1)return NONE;
        if(absolute.size()==1)return new Value(OUT.format(absolute.iterator().next().atZone(SHANGHAI)),false);
        Set<Instant> relative=new HashSet<>();
        for(String raw:typed)relative(relative,raw,freshServerDate);
        for(String raw:timeTexts)relative(relative,raw,freshServerDate);
        for(String raw:rowTexts)relative(relative,raw,freshServerDate);
        if(relative.size()!=1)return NONE;
        return new Value(OUT.format(relative.iterator().next().atZone(SHANGHAI)),true);
    }
}
