package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class ReviewHistoryTest {
    @Test public void handledPhotosRemainReachableInBothDirections() {
        ReviewHistory history = new ReviewHistory();
        history.show(10); history.forwardTo(30); history.forwardTo(20);
        assertEquals(30, history.neighbor(-1, id -> true).getAsLong());
        history.backTo(30);
        assertEquals(10, history.neighbor(-1, id -> true).getAsLong());
        assertEquals(20, history.neighbor(1, id -> true).getAsLong());
        history.backTo(10);
        assertEquals(30, history.neighbor(1, id -> true).getAsLong());
    }

    @Test public void firstVisitToOlderPhotoKeepsTheOriginalAsNext() {
        ReviewHistory history = new ReviewHistory();
        history.show(50); history.backTo(40);
        assertEquals(50, history.neighbor(1, id -> true).getAsLong());
        for (int i = 0; i < 5; i++) {
            history.forwardTo(50); history.backTo(40);
            assertEquals(50, history.neighbor(1, id -> true).getAsLong());
        }
        assertEquals(2, history.snapshot().length);
    }

    @Test public void removedQueuedAndOutOfScopePhotosAreSkippedWithoutLosingHistory() {
        ReviewHistory history = new ReviewHistory();
        history.show(10); history.forwardTo(20); history.forwardTo(30);
        history.backTo(10);
        assertEquals(30, history.neighbor(1, id -> id != 20).getAsLong());
        assertEquals(20, history.neighbor(1, id -> true).getAsLong());
    }

    @Test public void completionCanReturnToLastViewedPhoto() {
        ReviewHistory history = new ReviewHistory();
        history.show(10); history.forwardTo(20); history.forwardTo(ReviewHistory.END);
        assertEquals(20, history.neighbor(-1, id -> true).getAsLong());
        history.backTo(20);
        assertEquals(ReviewHistory.END, history.neighbor(1, id -> true).getAsLong());
    }

    @Test public void refreshDoesNotPutACompletionBoundaryBetweenPhotoVisits() {
        ReviewHistory history = new ReviewHistory();
        history.show(10); history.forwardTo(ReviewHistory.END); history.forwardTo(20);
        history.backTo(10);
        assertEquals(20, history.neighbor(1, id -> true).getAsLong());
    }

    @Test public void recreationRestoresBothSidesOfTheCurrentVisit() {
        ReviewHistory original = new ReviewHistory();
        original.show(10); original.forwardTo(20); original.forwardTo(30); original.backTo(20);
        ReviewHistory restored = new ReviewHistory();
        restored.restore(original.snapshot(), original.position());
        assertTrue(restored.isCurrent(20));
        assertEquals(10, restored.neighbor(-1, id -> true).getAsLong());
        assertEquals(30, restored.neighbor(1, id -> true).getAsLong());
    }
}
