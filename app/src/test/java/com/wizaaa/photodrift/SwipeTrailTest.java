package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class SwipeTrailTest {
    private final float[] pose = new float[5];
    private final SwipeTrail.Target card = (x, y, angle, sx, sy) -> {
        pose[0] = x; pose[1] = y; pose[2] = angle; pose[3] = sx; pose[4] = sy;
    };

    @Test public void reverseKeepsTheGripRotationAndTheBendInThePath() {
        SwipeTrail trail = new SwipeTrail(2);
        trail.add(-30, 40, -2, .98f, .96f);
        trail.add(-80, 40, -4, 1, .94f);
        trail.rewind(0, card);
        assertArrayEquals(new float[]{-80, 40, -4, 1, .94f}, pose, .0001f);
        trail.rewind(.25f, card);
        assertArrayEquals(new float[]{-55, 40, -3, .99f, .95f}, pose, .0001f);
        trail.rewind(.5f, card);
        assertArrayEquals(new float[]{-30, 40, -2, .98f, .96f}, pose, .0001f);
        trail.rewind(1, card);
        assertArrayEquals(new float[]{0, 0, 0, 1, 1}, pose, .0001f);
    }

    @Test public void compactingVeryLongDragsPreservesBothEnds() {
        SwipeTrail trail = new SwipeTrail(1);
        for (int i = 0; i <= 4096; i++) {
            trail.add(i * 20, i % 2 == 0 ? 0 : 20, 2, 1, 1);
        }
        trail.rewind(0, card);
        assertEquals(4096 * 20, pose[0], .01f);
        float last = pose[0];
        for (int i = 1; i <= 100; i++) {
            trail.rewind(i / 100f, card);
            assertTrue(pose[0] < last);
            last = pose[0];
        }
        assertArrayEquals(new float[]{0, 0, 0, 1, 1}, pose, .0001f);
    }

    @Test public void shortStationarySamplesDoNotDivideByZero() {
        SwipeTrail trail = new SwipeTrail(2);
        trail.add(1, 0, .1f, 1, 1);
        trail.rewind(.5f, card);
        assertArrayEquals(new float[]{0, 0, 0, 1, 1}, pose, 0);
    }
}
