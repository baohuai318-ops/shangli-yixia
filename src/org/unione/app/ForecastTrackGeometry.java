package org.unione.app;

/** The rendered score track uses the same horizontal inset as the native SeekBar touch range. */
final class ForecastTrackGeometry {
    private ForecastTrackGeometry(){}
    static float x(float left,float right,float fraction){
        return left+Math.max(0,right-left)*Math.max(0,Math.min(1,fraction));
    }
}
