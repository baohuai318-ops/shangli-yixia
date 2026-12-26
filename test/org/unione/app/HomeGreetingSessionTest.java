package org.unione.app;

import java.util.HashSet;
import java.util.Random;

public final class HomeGreetingSessionTest {
    private static int checks;
    private static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);checks++;}
    public static void main(String[] args){
        int count=HomeGreeting.quoteCount();
        check(count>=60,"at least sixty quotes");
        HashSet<String> copy=new HashSet<>();
        for(int i=0;i<count;i++)check(!HomeGreeting.quote(i).isBlank()&&copy.add(HomeGreeting.quote(i)),"unique nonempty phrase");
        HashSet<String> sequences=new HashSet<>();
        for(int seed=0;seed<20;seed++){
            Random random=new Random(seed);
            String seen="";
            int previous=-1;
            StringBuilder sequence=new StringBuilder();
            for(int round=0;round<3;round++){
                HashSet<Integer> unique=new HashSet<>();
                for(int i=0;i<count;i++){
                    // Serialized state is the only retained state, as it will be across process restarts.
                    HomeGreeting.QuoteDraw draw=HomeGreeting.drawQuote(new String(seen),previous,random);
                    check(draw.index()>=0&&draw.index()<count,"valid quote index");
                    check(previous!=draw.index(),"no immediate repeat across round boundary");
                    check(unique.add(draw.index()),"random without replacement");
                    check(draw.seen().chars().filter(c->c=='1').count()==i+1,"persisted round matches visits");
                    sequence.append(draw.index()).append(',');
                    previous=draw.index();seen=draw.seen();
                }
                check(unique.size()==count,"all quotes in each round");
            }
            check(sequences.add(sequence.toString()),"different random seeds produce different full sequences");
        }
        HomeGreeting.QuoteDraw initial=HomeGreeting.drawQuote("",-1,new Random(72));
        HomeGreeting.QuoteDraw corrupt=HomeGreeting.drawQuote("invalid",initial.index(),new Random(72));
        check(corrupt.index()!=initial.index(),"bad state recovers without immediate repetition");
        HomeGreeting.QuoteDraw bad=HomeGreeting.drawQuote("x".repeat(count),Integer.MIN_VALUE,new Random(10));
        check(bad.index()>=0&&bad.index()<count,"invalid persisted value recovery");
        ForegroundQuoteSession session=new ForegroundQuoteSession();
        check(session.needsQuote(),"cold start");
        session.use(initial.index());check(!session.needsQuote(),"one quote per foreground visit");
        for(int i=0;i<10;i++)check(session.index()==initial.index()&&!session.needsQuote(),"render and tabs preserve quote");
        session.onStop(false,true);check(!session.needsQuote(),"internal activity return preserves quote");
        session.onStop(true,false);check(!session.needsQuote(),"configuration change preserves quote");
        ForegroundQuoteSession rotated=new ForegroundQuoteSession(session.index());
        check(!rotated.needsQuote()&&rotated.index()==initial.index(),"retained session preserves quote");
        session.onStop(false,false);check(session.needsQuote(),"true background refreshes");
        HomeGreeting.QuoteDraw next=HomeGreeting.drawQuote(initial.seen(),session.index(),new Random(72));
        session.use(next.index());check(!session.needsQuote()&&session.index()!=initial.index(),"new foreground updates quote");
        ForegroundQuoteSession recreated=new ForegroundQuoteSession();
        check(recreated.needsQuote(),"process recreation starts fresh");
        HomeGreeting.QuoteDraw afterRestart=HomeGreeting.drawQuote(next.seen(),next.index(),new Random(72));
        recreated.use(afterRestart.index());
        check(recreated.index()!=next.index()&&recreated.index()!=initial.index(),"persisted random bag prevents repeat");
        System.out.println("HomeGreetingSessionTest: "+checks+" checks passed, "+count+" unique phrases and 20 random seeds");
    }
}
