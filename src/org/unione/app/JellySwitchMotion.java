package org.unione.app;

/** Pure unitless thumb state, shared by the view and its regression tests. */
final class JellySwitchMotion {
    static final long DURATION_MS=350L;
    record Frame(float position,float stretch) {}
    private JellySwitchMotion(){}
    static Frame rest(boolean checked){return new Frame(checked?1f:0f,0f);}
    static Frame sample(Frame from,boolean checked,float phase){
        if(phase<=0f)return from;
        if(phase>=1f)return rest(checked);
        // A damped spring with a small overshoot. Normalize the endpoint to avoid a final snap.
        double progress=spring(phase)/spring(1);
        float target=checked?1f:0f;
        float position=(float)(from.position()+(target-from.position())*progress);
        double travel=Math.min(1,Math.max(0,progress));
        double extension=.46*Math.sin(Math.PI*travel);
        double rebound=.07*Math.min(1,Math.max(0,(progress-1)/.03));
        float stretch=(float)(from.stretch()*(1-phase)*(1-phase)+extension-rebound);
        return new Frame(Math.max(-.04f,Math.min(1.04f,position)),Math.max(-.11f,Math.min(.48f,stretch)));
    }
    private static double spring(double phase){
        double z=.73,w=20*.35*phase,b=Math.sqrt(1-z*z);
        return 1-Math.exp(-z*w)*(Math.cos(b*w)+z/b*Math.sin(b*w));
    }
}
