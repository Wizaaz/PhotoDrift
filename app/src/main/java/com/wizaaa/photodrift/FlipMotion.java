package com.wizaaa.photodrift;

/** Geometry of a half turn, shared by the photo and its reverse. */
final class FlipMotion {
    private FlipMotion() { }

    static float yaw(float phase) {
        return -180 * phase;
    }

    static float edgeAlpha(float phase, float width, float thickness) {
        float projectedWidth = Math.max(width, 8 * thickness) * Math.abs((float) Math.cos(Math.PI * phase));
        return 1 - PlatterMotion.ease(projectedWidth / (2 * thickness));
    }

    static float resize(float phase) {
        // A compact photo only expands once its back is coming into view.
        return PlatterMotion.ease(2 * phase - 1);
    }

    static int backSize(int photo, int minimum, int viewport) {
        return Math.max(1, Math.min(viewport, Math.max(photo, minimum)));
    }
}
