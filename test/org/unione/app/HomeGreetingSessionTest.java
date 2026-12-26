package org.unione.app;

import java.util.HashSet;

public final class HomeGreetingSessionTest {
    private static int checks;
    private static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);checks++;}
    public static void main(String[] args){
        int count=HomeGreeting.quoteCount();
        check(count>=60,"at least sixty quotes");
        int initial=HomeGreeting.nextQuoteIndex(-1,17);
        check(initial==17,"random starting index");
        check(HomeGreeting.nextQuoteIndex(Integer.MIN_VALUE,-1)==count-1,"invalid persisted value recovery");
        HashSet<String> unique=new HashSet<>();
        int previous=initial;
        for(int i=0;i<count;i++){
            String quote=HomeGreeting.quote(previous);
            check(!quote.isBlank(),"nonempty quote");
            check(unique.add(quote),"unique quote across full rotation");
            int next=HomeGreeting.nextQuoteIndex(previous,0);
            check(next!=previous,"do not immediately repeat");
            previous=next;
        }
        check(previous==initial,"complete rotation");
        ForegroundQuoteSession session=new ForegroundQuoteSession();
        check(session.needsQuote(),"cold start");
        session.use(initial);check(!session.needsQuote(),"one quote per foreground visit");
        for(int i=0;i<10;i++)check(session.index()==initial&&!session.needsQuote(),"render and tabs preserve quote");
        session.onStop(false,true);check(!session.needsQuote(),"internal activity return preserves quote");
        session.onStop(true,false);check(!session.needsQuote(),"configuration change preserves quote");
        ForegroundQuoteSession rotated=new ForegroundQuoteSession(session.index());
        check(!rotated.needsQuote()&&rotated.index()==initial,"retained session preserves quote");
        session.onStop(false,false);check(session.needsQuote(),"true background refreshes");
        int next=HomeGreeting.nextQuoteIndex(session.index(),0);
        session.use(next);check(!session.needsQuote()&&session.index()!=initial,"new foreground updates quote");
        ForegroundQuoteSession recreated=new ForegroundQuoteSession();
        check(recreated.needsQuote(),"process recreation starts fresh");
        recreated.use(HomeGreeting.nextQuoteIndex(next,0));check(recreated.index()!=next,"persisted cursor prevents repeat");
        System.out.println("HomeGreetingSessionTest: "+checks+" checks passed, "+count+" unique quotes");
    }
}
