package org.unione.app;

final class ForecastTrackGeometryTest {
    public static void main(String[] args){
        int checks=0;
        for(int width:new int[]{100,160,240,320,480,1080}){
            for(int inset:new int[]{0,16,32}){
                float left=inset,right=Math.max(left,width-inset),span=right-left;
                for(int score=0;score<=100;score++){
                    float x=ForecastTrackGeometry.x(left,right,score/100f);
                    if(Math.abs(x-(left+span*score/100f))>.001f)throw new AssertionError("score="+score+" width="+width);
                    if(x<left||x>right)throw new AssertionError("out of track");
                    checks+=2;
                }
                if(ForecastTrackGeometry.x(left,right,0)!=left||ForecastTrackGeometry.x(left,right,1)!=right)throw new AssertionError("endpoints");
                if(Math.abs(ForecastTrackGeometry.x(left,right,.6f)-(left+.6f*span))>.001f)throw new AssertionError("passing tick");
                checks+=3;
            }
        }
        if(ForecastTrackGeometry.x(16,16,.6f)!=16||ForecastTrackGeometry.x(16,100,-1)!=16||ForecastTrackGeometry.x(16,100,2)!=100)throw new AssertionError("clamp");
        System.out.println("ForecastTrackGeometryTest: "+(checks+3)+" passed");
    }
}
