package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class SwipeDecisionTest {
    @Test public void dominantAxisDeterminesAllFourDirections() {
        assertEquals("left", SwipeDecision.direction(-90, 10));
        assertEquals("right", SwipeDecision.direction(90, -10));
        assertEquals("up", SwipeDecision.direction(10, -90));
        assertEquals("down", SwipeDecision.direction(-10, 90));
    }

    @Test public void smallFastTapDoesNotDeleteButDeliberateFlickDoes() {
        assertFalse(SwipeDecision.commits(0, 12, 0, 3000, 80, 1));
        assertTrue(SwipeDecision.commits(0, 40, 0, 1600, 80, 1));
        assertFalse(SwipeDecision.commits(0, 40, 0, -1600, 80, 1));
        assertTrue(SwipeDecision.commits(0, 90, 0, 0, 80, 1));
    }

    @Test public void sidewaysVelocityDoesNotCommitVerticalDrag() {
        assertFalse(SwipeDecision.commits(10, 40, 4000, 100, 80, 1));
    }

    @Test public void queueUndoPreservesFavorites() {
        assertEquals(2, SwipeDecision.restoredStatus(SwipeDecision.queueStatus(2)));
        assertEquals(0, SwipeDecision.restoredStatus(SwipeDecision.queueStatus(0)));
        assertTrue(SwipeDecision.queued(4));
        assertTrue(SwipeDecision.queued(5));
        assertFalse(SwipeDecision.queued(3));
    }
}
