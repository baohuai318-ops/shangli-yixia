package org.unione.app;

/** Gesture classification and resistance, used identically by every opt-in refresh page. */
final class PullRefreshMotion {
    private PullRefreshMotion(){}
    static boolean relinquish(float dx,float dy,float slop){
        return Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)||dy< -slop;
    }
    static boolean starts(float dx,float dy,float slop){
        return dy>slop&&dy>Math.abs(dx)*1.2f;
    }
    static float distance(float base,float dy,float slop,float threshold,float limit){
        float distance=base+Math.max(0,dy-slop)*.6f+Math.min(0,dy);
        if(distance>threshold)distance=threshold+(distance-threshold)*.3f;
        return Math.max(0,Math.min(limit,distance));
    }
    static boolean commit(boolean dragging,boolean released,float distance,float threshold){
        return dragging&&released&&distance>=threshold;
    }
}
