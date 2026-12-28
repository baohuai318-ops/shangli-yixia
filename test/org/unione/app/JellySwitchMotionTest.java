package org.unione.app;

public final class JellySwitchMotionTest {
    private static int checks;
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);checks++;}
    private static void close(float actual,float expected,String name){check(Math.abs(actual-expected)<.00001f,name+" "+actual+" != "+expected);}
    public static void main(String[] args){
        check(JellySwitchMotion.DURATION_MS==350,"specified time");
        var off=JellySwitchMotion.rest(false);var on=JellySwitchMotion.rest(true);
        close(off.position(),0,"off");close(on.position(),1,"on");close(on.stretch(),0,"round on");
        boolean stretched=false,overshot=false,squashed=false;
        for(int i=0;i<=350;i++){
            float p=i/350f;
            var forward=JellySwitchMotion.sample(off,true,p);
            var reverse=JellySwitchMotion.sample(on,false,p);
            close(forward.position()+reverse.position(),1f,"mirrored movement");
            close(forward.stretch(),reverse.stretch(),"mirrored deformation");
            check(forward.position()>=-.04f&&forward.position()<=1.04f,"bounded path");
            check(forward.stretch()>=-.11f&&forward.stretch()<=.48f,"bounded morph");
            stretched|=forward.stretch()>.35f;overshot|=forward.position()>1; squashed|=forward.stretch()<-.025f;
            var interrupted=JellySwitchMotion.sample(forward,false,0);
            close(interrupted.position(),forward.position(),"interruption position continuous");
            close(interrupted.stretch(),forward.stretch(),"interruption morph continuous");
        }
        check(stretched,"visible capsule mid-motion");check(overshot,"spring overshoot");check(squashed,"elastic return");
        var end=JellySwitchMotion.sample(off,true,1);
        close(end.position(),1,"exact selected endpoint");close(end.stretch(),0,"rest circle");
        var retarget=JellySwitchMotion.sample(JellySwitchMotion.sample(off,true,.35f),false,1);
        close(retarget.position(),0,"rapid reversal settles correctly");close(retarget.stretch(),0,"rapid reversal circle");
        System.out.println("JellySwitchMotionTest: "+checks+" checks passed");
    }
}
