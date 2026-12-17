package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class FilmPinchTest {
    @Test public void spanAndRenderedScaleStayProportionalThroughTheStrip() {
        for (int span = 480; span >= 120; span--) {
            float level = FilmGrid.level(0, 480, span);
            float scale = level < 1 ? 1 - .5f * FilmGrid.travel(level)
                    : .5f - .25f * FilmGrid.travel(level - 1);
            assertEquals(span / 480f, scale, .0001f);
        }
    }

    @Test public void releaseRespectsVelocityButAQuietHoldClearsIt() {
        FilmPinch pinch = new FilmPinch();
        pinch.begin(1, 400, 0);
        pinch.update(350, 16);
        float level = pinch.update(302, 32);
        assertEquals(2, FilmPinch.target(1, level, pinch.velocity(32)));
        assertEquals(1, FilmPinch.target(1, level, pinch.velocity(150)));
        assertEquals(1, FilmPinch.target(2, 1.48f, -4));
        assertEquals(0, FilmPinch.target(0, .08f, 6));
    }

    @Test public void reversingAtEitherLimitHasNoDeadTravel() {
        FilmPinch pinch = new FilmPinch();
        pinch.begin(1, 300, 0);
        assertEquals(2, pinch.update(80, 16), 0);
        assertTrue(pinch.update(84, 32) < 2);
        assertEquals(0, pinch.update(510, 48), 0);
        assertTrue(pinch.update(490, 64) > 0);
    }

    @Test public void settlingNeverOvershootsOrMovesInTheOppositeDirection() {
        for (float from : new float[]{.03f, .84f, 1.1f, 1.82f}) {
            for (int to = 0; to <= 2; to++) for (float speed : new float[]{-10, 0, 10}) {
                float last = from;
                for (int i = 1; i <= 100; i++) {
                    float value = FilmPinch.settle(from, to, speed, i / 100f, 220);
                    assertTrue((value - last) * (to - from) >= -.00001f);
                    last = value;
                }
                assertEquals(to, last, .00001f);
            }
        }
    }

    @Test public void wallHasDecodedRowsAtBothEdgesAndTheSidesAreWithinTiles() {
        FilmGrid grid = new FilmGrid(4071, 1200, 2608, 3);
        float scroll = grid.focus(661);
        for (int x : new int[]{0, 1199}) for (int y : new int[]{0, 2607}) {
            int index = grid.hit(x, y, scroll);
            assertTrue(index >= grid.first(scroll) && index < grid.end(scroll));
        }
    }
}
