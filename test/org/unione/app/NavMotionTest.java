package org.unione.app;

public final class NavMotionTest {
    private static int checks;
    private static void check(boolean condition,String name){
        if(!condition)throw new AssertionError(name);
        checks++;
    }
    private static void close(float actual,float expected,float epsilon,String name){
        check(Math.abs(actual-expected)<=epsilon,name+": "+actual+" != "+expected);
    }
    public static void main(String[] args){
        NavMotion m=new NavMotion(5);
        m.retarget(2);check(m.settled(),"initial target snaps");close(m.position(),2,0,"initial selected tab");
        m.retarget(4);m.advance(.05);float p=m.position(),v=m.velocity(),stretch=m.stretch();
        check(p>2&&p<4&&v>0,"first movement");
        m.retarget(0);close(m.position(),p,0,"position continuous on reversal");close(m.velocity(),v,0,"velocity continuous on reversal");close(m.stretch(),stretch,0,"stretch continuous on reversal");
        m.advance(.001);check(m.position()>p,"residual momentum before reversing");
        m.advance(.08);check(m.velocity()<0,"immediate redirect with controlled acceleration");
        m.retarget(1);m.advance(.05);m.retarget(4);m.advance(.016);
        check(m.position()>=0&&m.position()<=4,"rapid clicks stay within nav");
        m.snapTo(4);check(m.settled(),"reduced-motion snap");close(m.stretch(),0,0,"reduced motion stretch reset");
        for(int from=0;from<5;from++)for(int to=0;to<5;to++){
            m.snapTo(from);m.retarget(to);
            float previous=m.position();
            for(int i=0;i<60;i++){
                m.advance(1.0/120);
                float current=m.position();
                check(current>=0&&current<=4,"within bounds");
                check(m.stretch()>=0&&m.stretch()<=.0650001,"bounded stretch");
                check(to>=from?current>=previous:current<=previous,"no overshoot in static direction");
                previous=current;
            }
            close(m.position(),to,.005f,"settled within half a second");
        }
        NavMotion sixty=new NavMotion(5),fast=new NavMotion(5);
        sixty.retarget(0);fast.retarget(0);sixty.retarget(4);fast.retarget(4);
        for(int i=0;i<12;i++)sixty.advance(1.0/60);
        for(int i=0;i<24;i++)fast.advance(1.0/120);
        close(sixty.position(),fast.position(),.00001f,"refresh-rate independent position");
        close(sixty.velocity(),fast.velocity(),.00001f,"refresh-rate independent velocity");
        System.out.println("NavMotionTest: "+checks+" passed");
    }
}
