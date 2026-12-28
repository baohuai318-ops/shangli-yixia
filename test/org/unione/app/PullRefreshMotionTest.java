package org.unione.app;

public final class PullRefreshMotionTest {
    private static int checks;
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);checks++;}
    private static void close(float actual,float expected,String name){check(Math.abs(actual-expected)<.001f,name);}
    public static void main(String[] args){
        float slop=8,threshold=58,limit=90;
        check(!PullRefreshMotion.starts(0,4,slop),"tap does not pull");
        check(!PullRefreshMotion.starts(50,10,slop),"horizontal drag never pulls");
        check(PullRefreshMotion.relinquish(50,10,slop),"horizontal drag passed to page");
        check(PullRefreshMotion.relinquish(0,-20,slop),"upward scroll passed to page");
        check(!PullRefreshMotion.starts(40,42,slop),"ambiguous diagonal does not pull");
        check(PullRefreshMotion.starts(6,40,slop),"clear downward drag");
        close(PullRefreshMotion.distance(0,4,slop,threshold,limit),0,"touch slop");
        close(PullRefreshMotion.distance(0,40,slop,threshold,limit),19.2f,"first resistance");
        close(PullRefreshMotion.distance(0,108,slop,threshold,limit),58.6f,"progress beyond threshold resists");
        close(PullRefreshMotion.distance(0,400,slop,threshold,limit),limit,"max pull capped");
        close(PullRefreshMotion.distance(24,-10,slop,threshold,limit),14,"interrupted pull reverses from current position");
        check(!PullRefreshMotion.commit(true,true,threshold-.01f,threshold),"short pull does not refresh");
        check(PullRefreshMotion.commit(true,true,threshold,threshold),"deliberate release refreshes");
        check(!PullRefreshMotion.commit(true,false,limit,threshold),"cancel never refreshes");
        check(!PullRefreshMotion.commit(false,true,limit,threshold),"no captured drag never refreshes");
        for(int i=-30;i<=400;i++) {
            float distance=PullRefreshMotion.distance(0,i,slop,threshold,limit);
            check(distance>=0&&distance<=limit,"all positions bounded");
        }
        System.out.println("PullRefreshMotionTest: "+checks+" checks passed");
    }
}
