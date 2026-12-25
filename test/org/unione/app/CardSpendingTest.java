package org.unione.app;
import java.time.*;
import java.util.*;

public final class CardSpendingTest{
    static final LocalDateTime NOW=LocalDateTime.of(2026,12,25,20,30);
    static void check(boolean v){if(!v)throw new AssertionError();}
    static CardSpending.Raw row(String time,String name,String merchant,String amount,String status){return new CardSpending.Raw(time,name,merchant,amount,status);}
    public static void main(String[] args){
        var one=row("2026.12.25 182233","POS消费","食堂一楼","-12.30","交易成功");
        var failed=row("2026.12.25 16:00:01","POS消费","食堂二楼","8.00","交易失败");
        var topup=row("2026.12.25 15:00:00","充值","校园卡","100.00","交易成功");
        var yesterday=row("2026.12.24 10:01:22","POS消费","食堂三楼","￥8.25元","交易成功");
        var lastMonth=row("2026.11.30 11:00:00","POS消费","超市","5","交易成功");
        var c=new CardSpending.Collector(NOW,true);c.page(1,List.of(one,failed,topup,yesterday),true,false);
        check(c.result().todayCents()==1230);check(c.result().monthCents()==null);
        c.page(2,List.of(lastMonth),true,false);check(c.result().monthCents()==2055);check(!c.result().historyComplete());
        var recent=new CardSpending.Collector(NOW,false);recent.page(1,List.of(one,lastMonth),true,true);check(recent.result().todayCents()==null&&recent.result().monthCents()==null);
        var complete=new CardSpending.Collector(NOW,true);complete.page(1,List.of(one),true,true);check(complete.result().monthCents()==1230&&complete.result().historyComplete());
        var filtered=new CardSpending.Collector(NOW,true);filtered.page(1,List.of(one,lastMonth),false,true);check(filtered.result().todayCents()==null);
        var dupe=new CardSpending.Collector(NOW,true);dupe.page(1,List.of(one),true,false);dupe.page(2,List.of(one,lastMonth),true,true);check(dupe.result().transactions().size()==2&&dupe.result().todayCents()==null);
        var outOfOrder=new CardSpending.Collector(NOW,true);outOfOrder.page(1,List.of(yesterday,one,lastMonth),true,true);check(outOfOrder.result().todayCents()==null);
        var gap=new CardSpending.Collector(NOW,true);gap.page(1,List.of(one),true,false);gap.page(3,List.of(lastMonth),true,true);check(gap.result().todayCents()==null);
        var malformed=new CardSpending.Collector(NOW,true);malformed.page(1,List.of(row("2026.12.25 090000","POS消费","餐厅","+20","交易成功"),lastMonth),true,true);check(malformed.result().todayCents()==null);
        var missDate=new CardSpending.Collector(NOW,true);missDate.page(1,List.of(row("2026.12.25","POS消费","餐厅","5","交易成功"),lastMonth),true,true);check(missDate.result().todayCents()==null);
        var noSpend=new CardSpending.Collector(NOW,true);noSpend.page(1,List.of(topup,lastMonth),true,true);check(noSpend.result().todayCents()==0&&noSpend.result().monthCents()==0);
        var empty=new CardSpending.Collector(NOW,true);empty.page(1,List.of(),true,true);check(empty.result().todayCents()==0&&empty.result().monthCents()==0);
        check(CardSpending.merchant("账号 12345678").isEmpty());
        check(CardSpending.merchant("1234567890").isEmpty());
        check(!CardSpending.merchant("食堂12345678").contains("12345678"));
        check(!CardSpending.merchant("食堂 1234 5678").contains("5678"));
        check(CardSpending.merchant("1100第四食堂1楼").equals("1100第四食堂1楼"));
        check(CardSpending.date("2026.02.30 120000")==null);
        check(CardSpending.date("2026-12-25 23:59:59")!=null);
        check(CardSpending.cents("1.234")==null);
        check(CardSpending.amount(1230).equals("12.30"));
        System.out.println("CardSpendingTest PASS: strict amounts/dates, separate known POS, complete date boundaries, duplicates, gaps, filters, previews, zero and identifier masking");
    }
}
