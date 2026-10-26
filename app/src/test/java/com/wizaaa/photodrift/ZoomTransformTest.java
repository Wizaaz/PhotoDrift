package com.wizaaa.photodrift;

import org.junit.Test;
import static org.junit.Assert.*;

public class ZoomTransformTest {
    private ZoomTransform image() { ZoomTransform t = new ZoomTransform(); t.configure(1000, 1000, 2000, 1000); return t; }
    @Test public void fitPreservesAspectAndCenters() {
        ZoomTransform t = image(); assertEquals(1000, t.width(), .01); assertEquals(500, t.height(), .01);
        assertEquals(0, t.x, .01); assertEquals(250, t.y, .01);
    }
    @Test public void zoomMaintainsTouchedImagePoint() {
        ZoomTransform t = image(); t.scaleTo(3, 400, 500);
        assertEquals(-800, t.x, .01); assertEquals(-250, t.y, .01);
        assertEquals(.4, (400-t.x)/t.width(), .001);
    }
    @Test public void panCannotLoseImageOutsideViewport() {
        ZoomTransform t = image(); t.scaleTo(3, 500, 500); t.pan(10000, -10000);
        assertEquals(0, t.x, .01); assertEquals(-500, t.y, .01);
    }
    @Test public void scaleIsBoundedAndResetRecenters() {
        ZoomTransform t = image(); t.scaleTo(100, 500, 500); assertEquals(8, t.zoom, .01);
        t.scaleTo(.1f, 50, 50); assertEquals(1, t.zoom, .01); assertEquals(0, t.x, .01); assertEquals(250, t.y, .01);
    }
    @Test public void HigherResolutionReplacementPreservesZoomAndCenter() {
        ZoomTransform t = image(); t.scaleTo(3, 400, 500); float center = t.centerX();
        t.configure(1000, 1000, 4000, 2000); assertEquals(3, t.zoom, .01); assertEquals(center, t.centerX(), .001);
    }
}
