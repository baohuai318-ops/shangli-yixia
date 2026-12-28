package org.unione.app;

/** Unitless navigation motion, independent of Android display size and view lifetime. */
final class NavMotion {
    static final float MAX_SECONDS=.46f;
    private static final double OMEGA=22.0; // critically damped; settles without ornamental bounce
    private final int count;
    private double position=Double.NaN,velocity;
    private int target;
    NavMotion(int count){this.count=count;}
    void retarget(int index){target=bound(index);if(Double.isNaN(position))snapTo(target);}
    void snapTo(int index){target=bound(index);position=target;velocity=0;}
    void dragTo(float index){position=Math.max(0,Math.min(count-1,index));velocity=0;}
    void releaseTo(int index,float cellsPerSecond){target=bound(index);velocity=cellsPerSecond;}
    private int bound(int index){return Math.max(0,Math.min(count-1,index));}
    void advance(double seconds){
        if(settled()||seconds<=0)return;
        // Closed form critically damped spring, preserving velocity even on direction changes
        // and independent of refresh frequency or a skipped frame.
        double offset=position-target;
        double slope=velocity+OMEGA*offset;
        double decay=Math.exp(-OMEGA*seconds);
        position=target+(offset+slope*seconds)*decay;
        velocity=(velocity-OMEGA*slope*seconds)*decay;
        if(position<0){position=0;velocity=Math.max(0,velocity);}
        if(position>count-1){position=count-1;velocity=Math.min(0,velocity);}
        if(Math.abs(position-target)<.001 && Math.abs(velocity)<.015)snapTo(target);
    }
    boolean settled(){return position==target&&velocity==0;}
    float position(){return (float)position;}
    float velocity(){return (float)velocity;}
    float stretch(){return (float)Math.min(.065,Math.abs(velocity)*.006);}
}
