package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoMotionTest {
    @Test public void releaseStartsAtTheFingerPoseAndVelocityAndComesToRest() {
        for (float velocity : new float[]{-300, 0, 1200, 6000}) {
            float start = 120, end = 1300;
            long duration = PhotoMotion.duration(end-start,velocity,1080);
            assertEquals(start,PhotoMotion.position(start,end,velocity,0,duration),.001f);
            assertEquals(end,PhotoMotion.position(start,end,velocity,1,duration),.001f);
            float dt=.0001f;
            float first=PhotoMotion.position(start,end,velocity,dt,duration);
            float last=PhotoMotion.position(start,end,velocity,1-dt,duration);
            assertEquals(velocity,(first-start)/(duration/1000f*dt),12);
            assertEquals(0,(end-last)/(duration/1000f*dt),12);
        }
    }

    @Test public void fastFlicksNeverReverseBeforeLeavingTheScreen() {
        for(float distance:new float[]{20,100,500,1500})for(float velocity:new float[]{0,1000,8000}){
            long duration=PhotoMotion.duration(distance,velocity,1080);
            float previous=0;
            for(int frame=1;frame<=120;frame++){
                float position=PhotoMotion.position(0,distance,velocity,frame/120f,duration);
                assertTrue(position+0.001f>=previous);
                assertTrue(position<=distance+.001f);
                previous=position;
            }
        }
    }
}
