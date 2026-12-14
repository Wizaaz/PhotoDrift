package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class DetailMotionTest {
    @Test public void dismissalRespectsSpeedDirectionAndDensity() {
        for (float d : new float[]{1, 2, 3.5f}) {
            assertFalse(DetailMotion.dismiss(12*d, 4000*d, 800*d, d));
            assertFalse(DetailMotion.dismiss(60*d, 0, 800*d, d));
            assertTrue(DetailMotion.dismiss(60*d, 1200*d, 800*d, d));
            assertTrue(DetailMotion.dismiss(160*d, 0, 800*d, d));
            assertFalse(DetailMotion.dismiss(160*d, -1600*d, 800*d, d));
        }
    }

    @Test public void travelStartsAtFingerVelocityAndArrivesExactlyAtRest() {
        for (float velocity : new float[]{-3500, 0, 300, 5500}) {
            float dt = .00001f;
            assertEquals(160, DetailMotion.travel(160, velocity, 0), 0);
            float first = DetailMotion.travel(160, velocity, dt);
            assertEquals(velocity, (first-160)/dt, 4);
            assertEquals(0, DetailMotion.travel(160, velocity, .38f), .001f);
            assertEquals(0, DetailMotion.travel(160, velocity, .38f-dt), .001f);
        }
    }

    @Test public void pulledImageAlwaysReturnsToItsCardWithoutChangingAspect() {
        for (float dy : new float[]{-200, 0, 100, 500, 4000}) {
            float pull = DetailMotion.pull(dy, 1800);
            assertTrue(pull >= 0 && pull <= 1);
            assertEquals(240, DetailMotion.size(240, 480, 0, pull), 0);
            for (int i=0; i<=60; i++) {
                float p = i/60f;
                float w = DetailMotion.size(240, 480, p, pull);
                float h = DetailMotion.size(1080, 2160, p, pull);
                assertEquals(4.5f, h/w, .001f);
                assertTrue(w >= 240 && w <= 480);
            }
        }
    }

    @Test public void shortAndLongEdgesUncoverThePreviewAtDifferentRates() {
        assertEquals(0, PhotoMotion.reveal(0,0,340,40,144), 0);
        assertTrue(PhotoMotion.reveal(0,60,340,40,144) > PhotoMotion.reveal(60,0,340,40,144));
        assertEquals(1, PhotoMotion.reveal(0,144,340,40,144), .0001f);
        float previous = 0;
        for (int i=0; i<=500; i++) {
            float next = PhotoMotion.reveal(i,i,340,500,144);
            assertTrue(next >= previous && next <= 1);
            previous = next;
        }
    }
}
