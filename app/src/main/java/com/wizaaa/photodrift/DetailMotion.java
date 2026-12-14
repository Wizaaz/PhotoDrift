package com.wizaaa.photodrift;

/** Geometry shared by the direct pull, predictive back and time-driven return. */
final class DetailMotion {
    private DetailMotion() {}

    static float pull(float dy, float height) {
        float distance = Math.max(0, dy) / Math.max(1, height);
        return distance / (.22f + distance);
    }

    static boolean dismiss(float dy, float vy, float height, float density) {
        float threshold = Math.min(148*density, height*.18f);
        // Require intentional travel, but let a short flick carry the image over the boundary.
        float projected = dy + Math.max(-threshold, Math.min(threshold, vy*.105f));
        return dy > 24*density && projected >= threshold;
    }

    static float travel(float start, float speed, float seconds) {
        // Decaying velocity term is zero at both ends and has unit initial derivative.
        float remaining = 1-PlatterMotion.settle(seconds, .38f, 370, .86f);
        float momentum = seconds * (float)Math.exp(-18*seconds) * (1-PlatterMotion.ease((seconds-.28f)/.1f));
        return start*remaining + speed*momentum;
    }

    static float size(float card, float full, float open, float pull) {
        return PlatterMotion.mix(card, full*(1-.31f*pull), open);
    }
}
