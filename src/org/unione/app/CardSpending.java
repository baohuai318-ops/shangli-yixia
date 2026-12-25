package org.unione.app;

import java.math.*;
import java.time.*;
import java.util.*;
import java.util.regex.*;

/** Pure, fail-closed model for verified campus-card successful POS consumption. */
final class CardSpending {
    static final int MAX_ROWS=1000;
    private static final Pattern CREATED=Pattern.compile("^([0-9]{4})[.\\-/]([0-9]{1,2})[.\\-/]([0-9]{1,2})\\s*(?:([0-9]{2}):([0-9]{2}):([0-9]{2})|([0-9]{2})([0-9]{2})([0-9]{2}))$");
    private static final Pattern MONEY=Pattern.compile("^[-−]?(?:[¥￥]\\s*)?([0-9]{1,7}(?:\\.[0-9]{1,2})?)\\s*(?:元)?$");
    record Raw(String created,String name,String counterparty,String amount,String status){}
    record Transaction(LocalDateTime created,String merchant,long cents){}
    record Snapshot(List<Transaction> transactions,Long todayCents,Long monthCents,boolean historyComplete,
                    String source,LocalDateTime oldest,int rowsRead,boolean reliable,String reason){}
    private CardSpending(){}

    static LocalDateTime date(String input){
        if(input==null)return null;
        Matcher m=CREATED.matcher(input.replaceAll("[\\s\\u00a0]+"," ").trim());
        if(!m.matches())return null;
        try{
            int offset=m.group(4)==null?7:4;
            return LocalDateTime.of(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(offset)),Integer.parseInt(m.group(offset+1)),Integer.parseInt(m.group(offset+2)));
        }catch(DateTimeException|NumberFormatException ignored){return null;}
    }
    static Long cents(String raw){
        if(raw==null)return null;
        Matcher m=MONEY.matcher(raw.replaceAll("[\\s\\u00a0]+"," ").trim());
        if(!m.matches())return null;
        try{return new BigDecimal(m.group(1)).movePointRight(2).longValueExact();}
        catch(ArithmeticException|NumberFormatException ignored){return null;}
    }
    static String amount(long cents){return BigDecimal.valueOf(cents,2).toPlainString();}
    static String merchant(String raw){
        if(raw==null)return "";
        // Counterparty identifiers may appear in the official table. Keep only the short
        // useful display label, never a card/account/transaction number.
        String name=raw.replaceAll("[\\r\\n\\t\\u00a0]+"," ").trim();
        if(name.matches("(?i).*(卡号|账单号|账户号|账号|订单号|流水号|交易号).*"))return "";
        name=name.replaceAll("(?:[0-9][ -]?){5,}","…").replaceAll("[\\p{Cntrl}]","").trim();
        if(name.isBlank()||name.matches("[0-9…\\- /]+"))return "";
        return name.length()>64?name.substring(0,64):name;
    }

    static final class Collector {
        private final LocalDateTime asOf;
        private final boolean allRoute;
        private final LinkedHashMap<String,Transaction> unique=new LinkedHashMap<>();
        private boolean reliable=true, endVerified=false, scope=true;
        private int expectedPage=1, rowCount=0;
        private LocalDateTime newest=null, oldest=null, last=null;
        Collector(LocalDateTime asOf,boolean allRoute){this.asOf=Objects.requireNonNull(asOf);this.allRoute=allRoute;}
        void page(int page,List<Raw> rows,boolean fullScope,boolean officialEnd){
            if(page!=expectedPage||rows==null||endVerified){reliable=false;return;}
            expectedPage++;
            scope &= fullScope;
            for(Raw row:rows){
                if(rowCount>=MAX_ROWS){reliable=false;break;}
                rowCount++;
                if(row==null){reliable=false;continue;}
                LocalDateTime date=date(row.created());
                if(date==null||date.isAfter(asOf.plusMinutes(5))){reliable=false;continue;}
                if(last!=null&&date.isAfter(last))reliable=false;
                if(newest==null||date.isAfter(newest))newest=date;
                if(oldest==null||date.isBefore(oldest))oldest=date;
                last=date;
                if(!"POS消费".equals(norm(row.name()))||!"交易成功".equals(norm(row.status())))continue;
                Long cents=cents(row.amount());
                if(cents==null||cents<=0){reliable=false;continue;}
                String merchant=merchant(row.counterparty());
                Transaction tx=new Transaction(date,merchant,cents);
                // Exact same-second / amount / merchant may be overlapping pages or two real purchases.
                // Display it once but withhold totals instead of silently under/overcounting.
                String key=date+"\u0001"+merchant+"\u0001"+cents;
                if(unique.putIfAbsent(key,tx)!=null)reliable=false;
            }
            endVerified=officialEnd;
        }
        private static String norm(String s){return s==null?"":s.replaceAll("\\s+","").trim();}
        Snapshot result(){
            LocalDateTime today=asOf.toLocalDate().atStartOfDay();
            LocalDateTime month=asOf.toLocalDate().withDayOfMonth(1).atStartOfDay();
            // Only the first-page-to-last actual all-transactions route can establish totals.
            // A chronological walk past a period boundary proves that period, even if earlier
            // history remains paginated. Explicit end also proves it if the scope is unfiltered.
            boolean proof=allRoute&&expectedPage>1&&scope&&reliable;
            boolean completeDay=proof&&(endVerified||oldest!=null&&oldest.isBefore(today));
            boolean completeMonth=proof&&(endVerified||oldest!=null&&oldest.isBefore(month));
            List<Transaction> rows=new ArrayList<>(unique.values());rows.sort(Comparator.comparing(Transaction::created).reversed());
            Long day=completeDay?total(rows,today,asOf):null;
            Long mon=completeMonth?total(rows,month,asOf):null;
            String reason=!allRoute?"仅最近交易记录，未核实完整日期区间":
                !scope?"学校交易列表存在筛选，未核实完整区间":
                !reliable?"存在重复、时间顺序或格式不确定的记录":
                completeDay&&completeMonth?"已覆盖今日和本月":completeDay?"已覆盖今日，本月未覆盖完整":"未核实完整日期区间";
            return new Snapshot(List.copyOf(rows),day,mon,proof&&endVerified,allRoute?"all":"recent",oldest,rowCount,reliable,reason);
        }
        private static long total(List<Transaction> rows,LocalDateTime start,LocalDateTime asOf){
            long total=0;
            for(Transaction row:rows)if(!row.created().isBefore(start)&&!row.created().isAfter(asOf))total=Math.addExact(total,row.cents());
            return total;
        }
    }
}
