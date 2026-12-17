package com.wizaaa.photodrift;

/** A pinch owns its release speed. Old motion dies out when fingers pause. */
final class FilmPinch {
    private float origin, span, previous, speed;
    private long last;

    void begin(float level, float distance, long time) {
        previous = origin = level;
        last = time;
        speed = 0;
        span = distance;
    }

    float update(float distance, long time) {
        float level = FilmGrid.level(origin, span, distance);
        long dt = time - last;
        if (dt > 0) {
            float rate = Math.max(-6, Math.min(6, 1000 * (level - previous) / dt));
            speed = dt > 100 ? 0 : speed + (rate - speed) * dt / (dt + 23f);
            last = time;
            previous = level;
        }
        // Rebase against the limit so a reversal responds immediately.
        if (level == 0 || level == 2) {
            origin = level;
            span = distance;
        }
        return level;
    }

    float velocity(long time) {
        return speed * Math.max(0, 1 - Math.max(0, time - last) / 80f);
    }

    static int target(float start, float level, float speed) {
        float projected = level + Math.max(-.21f, Math.min(.21f, speed * .065f));
        // Break away from the current stop deliberately. Fast releases can
        // complete a short gesture, but can never skip an untouched level.
        if (projected < (start < .5f ? .36f : .68f)) return 0;
        return projected > (start > 1.5f ? 1.35f : 1.54f) ? 2 : 1;
    }

    static float settle(float from, float to, float speed, float fraction, long millis) {
        float distance = to - from;
        float momentum = Math.max(0, Math.min(Math.abs(distance) * 3,
                speed * Math.signum(distance) * millis / 1000));
        float rest = 1 - fraction;
        return from + distance * PlatterMotion.ease(fraction)
                + Math.signum(distance) * momentum * fraction * rest * rest;
    }
}
