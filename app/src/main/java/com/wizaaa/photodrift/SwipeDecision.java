package com.wizaaa.photodrift;

/** Pure gesture decisions, shared by touch handling and local regression tests. */
final class SwipeDecision {
    static String direction(float x, float y) {
        return Math.abs(x) > Math.abs(y) ? (x > 0 ? "right" : "left") : (y > 0 ? "down" : "up");
    }

    static boolean commits(float x, float y, float vx, float vy, float threshold, float density) {
        boolean horizontal = Math.abs(x) > Math.abs(y);
        float distance = horizontal ? x : y;
        float velocity = horizontal ? vx : vy;
        return Math.abs(distance) >= threshold || (Math.abs(distance) > 28 * density
                && Math.abs(velocity) > 1100 * density && distance * velocity > 0);
    }

    static boolean queued(int status) { return status == 4 || status == 5; }
    static int queueStatus(int status) { return status == 2 ? 5 : 4; }
    static int restoredStatus(int status) { return status == 5 ? 2 : 0; }
}
