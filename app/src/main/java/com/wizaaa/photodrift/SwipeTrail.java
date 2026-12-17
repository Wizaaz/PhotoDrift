package com.wizaaa.photodrift;

/** One bounded drag + exit path. Replay by distance so pauses do not stall an undo. */
final class SwipeTrail {
    private static final int LIMIT = 96;
    private final float[] x = new float[LIMIT], y = new float[LIMIT], angle = new float[LIMIT];
    private final float[] sx = new float[LIMIT], sy = new float[LIMIT], length = new float[LIMIT];
    private int count;
    private float step;

    SwipeTrail(float density) {
        step = Math.max(1, density * 2);
        add(0, 0, 0, 1, 1);
    }

    void add(float dx, float dy, float degrees, float scaleX, float scaleY) {
        float distance = 0;
        if (count != 0) {
            distance = (float) Math.hypot(dx - x[count - 1], dy - y[count - 1]);
            if (distance < step) return;
        }
        if (count == LIMIT) {
            // Retain the two endpoints even for a prolonged back-and-forth drag.
            for (int i = 1; i <= LIMIT / 2; i++) {
                int j = Math.min(i * 2, LIMIT - 1);
                x[i] = x[j]; y[i] = y[j]; angle[i] = angle[j];
                sx[i] = sx[j]; sy[i] = sy[j]; length[i] = length[j];
            }
            count = LIMIT / 2 + 1;
            step = Math.min(16, step * 1.5f);
        }
        x[count] = dx;
        y[count] = dy;
        angle[count] = degrees;
        sx[count] = scaleX;
        sy[count] = scaleY;
        length[count] = count == 0 ? 0 : length[count - 1] + distance;
        count++;
    }

    interface Target {
        void apply(float dx, float dy, float degrees, float scaleX, float scaleY);
    }

    void rewind(float progress, Target target) {
        if (count < 2 || progress >= 1) {
            target.apply(0, 0, 0, 1, 1);
            return;
        }
        float distance = length[count - 1] * (1 - Math.max(0, progress));
        int i = count - 1;
        while (i > 1 && length[i - 1] > distance) i--;
        float p = (distance - length[i - 1]) / (length[i] - length[i - 1]);
        target.apply(at(x, i, p), at(y, i, p), at(angle, i, p), at(sx, i, p), at(sy, i, p));
    }

    private static float at(float[] values, int i, float p) {
        return values[i - 1] + (values[i] - values[i - 1]) * p;
    }
}
