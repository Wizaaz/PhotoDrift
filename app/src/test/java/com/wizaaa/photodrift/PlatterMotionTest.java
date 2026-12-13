package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlatterMotionTest {
    @Test public void openingLeadsCornerRelease() {
        assertEquals(0, PlatterMotion.spring(0,400,.754f),0);
        assertEquals(0, PlatterMotion.spring(-.07f,324,.75f),0);
        float opening = PlatterMotion.spring(.1f,400,.754f);
        assertTrue(opening > .6f && opening < .8f);
        assertTrue(PlatterMotion.spring(.03f,324,.75f) < .15f);
        assertTrue(PlatterMotion.spring(.24f,400,.754f) > 1);
    }

    @Test public void liftPeaksOnceAndSettles() {
        assertEquals(0,PlatterMotion.pulse(0,.098f,3.3f),0);
        assertEquals(1,PlatterMotion.pulse(.098f,.098f,3.3f),0);
        assertTrue(PlatterMotion.pulse(.45f,.098f,3.3f)<.002f);
        assertEquals(1,PlatterMotion.settle(.35f,.35f,165,.8f),0);
        assertEquals(1,PlatterMotion.settle(.36f,.36f,355,.76f),0);
    }
}
