package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class FilmGridTest {
    @Test public void pinchIsContinuousAndReversibleAcrossBothLevels() {
        assertEquals(0, FilmGrid.level(0, 400, 410), .001);
        assertEquals(1, FilmGrid.level(0, 400, 200), .001);
        assertEquals(2, FilmGrid.level(0, 400, 95), .001);
        assertEquals(0, FilmGrid.level(2, 100, 400), .001);
        float p = FilmGrid.level(1, 400, 310);
        assertTrue(p > 1 && p < 2);
        assertEquals(1, FilmGrid.level(p, 310, 400), .001);
    }

    @Test public void targetRemainsSelectableAfterScrollingInBothOrientations() {
        for (int width : new int[]{640, 780, 1688}) {
            FilmGrid grid = new FilmGrid(21073, width, width > 800 ? 780 : 1688, 2);
            for (int i : new int[]{0, 1, 377, 10451, grid.count - 1}) {
                float offset = grid.focus(i);
                assertEquals(i, grid.hit(grid.x(i), grid.y(i, offset), offset));
                assertTrue(grid.first(offset) <= i && grid.end(offset) > i);
                assertTrue(grid.end(offset) - grid.first(offset) < 80);
            }
            assertEquals(0, grid.scroll(-100), 0);
            assertEquals(grid.maxScroll, grid.scroll(Float.MAX_VALUE), 0);
        }
    }

    @Test public void emptySpaceOnLastRowDoesNotSelectAnotherPicture() {
        FilmGrid grid = new FilmGrid(5, 780, 1688, 2);
        assertEquals(0, grid.maxScroll, 0);
        assertEquals(-1, grid.hit(grid.x(5), grid.y(5, 0), 0));
        assertEquals(-1, grid.hit(grid.x(1), grid.top - 1, 0));
    }
}
