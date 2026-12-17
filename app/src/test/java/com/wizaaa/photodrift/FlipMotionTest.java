package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class FlipMotionTest {
    @Test public void halfTurnCrossesOneSharedEdgeAndReversesAlongTheSamePath() {
        assertEquals(0, FlipMotion.yaw(0), 0);
        assertEquals(-45, FlipMotion.yaw(.25f), 0);
        assertEquals(-90, FlipMotion.yaw(.5f), 0);
        assertEquals(-135, FlipMotion.yaw(.75f), 0);
        assertEquals(-180, FlipMotion.yaw(1), 0);
        for (int i = 0; i <= 1000; i++) {
            float phase = i / 1000f;
            assertEquals(-180, FlipMotion.yaw(phase) + FlipMotion.yaw(1 - phase), .0001f);
            assertEquals(FlipMotion.edgeAlpha(phase, 600, 3),
                    FlipMotion.edgeAlpha(1 - phase, 600, 3), .0001f);
        }
    }

    @Test public void physicalEdgeOnlyAppearsNearTheSilhouette() {
        assertEquals(0, FlipMotion.edgeAlpha(.49f, 600, 3), 0);
        assertEquals(0, FlipMotion.edgeAlpha(.51f, 600, 3), 0);
        assertTrue(FlipMotion.edgeAlpha(.4995f, 600, 3) > .9f);
        assertEquals(1, FlipMotion.edgeAlpha(.5f, 600, 3), 0);
        assertEquals(0, FlipMotion.edgeAlpha(.25f, 2, 3), 0);
        assertEquals(1, FlipMotion.edgeAlpha(.5f, 2, 3), 0);
    }

    @Test public void backKeepsTheOriginalDimensionsUnlessReadabilityOrViewportRequiresResize() {
        assertEquals(600, FlipMotion.backSize(600, 504, 716));
        assertEquals(504, FlipMotion.backSize(160, 504, 716));
        assertEquals(380, FlipMotion.backSize(160, 416, 380));
        assertEquals(1, FlipMotion.backSize(600, 504, 0));
        assertEquals(0, FlipMotion.resize(0), 0);
        assertEquals(0, FlipMotion.resize(.5f), 0);
        assertEquals(.5f, FlipMotion.resize(.75f), 0);
        assertEquals(1, FlipMotion.resize(1), 0);
    }
}
