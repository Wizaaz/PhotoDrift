package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class PhotoMotionTest {
    @Test public void landingFinishesSmoothlyBeforeTheExit() {
        assertEquals(0, PhotoMotion.arrival(0), 0);
        assertEquals(1, PhotoMotion.arrival(.66f), 0);
        assertEquals(1, PhotoMotion.arrival(.659f), .00001f);
        assertEquals(1, PhotoMotion.arrival(1), 0);
    }

    @Test public void torqueChangesSignWithGripOrDirectionAndSaturates() {
        float angle = PhotoMotion.tilt(0, -.8f, 1, 0);
        assertTrue(angle > 1);
        assertEquals(-angle, PhotoMotion.tilt(0, .8f, 1, 0), .001f);
        assertEquals(-angle, PhotoMotion.tilt(0, -.8f, -1, 0), .001f);
        assertEquals(angle, PhotoMotion.tilt(.8f, 0, 0, 1), .001f);
        assertEquals(0, PhotoMotion.tilt(0, 0, 2, 3), 0);
        assertEquals(0, PhotoMotion.tilt(.5f, .5f, 1, 1), 0);
        assertTrue(Math.abs(PhotoMotion.tilt(-1, 1, 100, 50)) <= 3.6f);
    }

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
