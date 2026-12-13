package com.wizaaa.photodrift;

/**
 * Native timing functions adapted from chen08209/prism_ui, lib/popup.dart
 * (63450c0, GPL-3.0). Time is in seconds, mass is one.
 */
final class PlatterMotion {
    private PlatterMotion() {}

    static float spring(float t, float stiffness, float damping) {
        if (t <= 0) return 0;
        double w = Math.sqrt(stiffness);
        double decay = damping * w;
        double wd = w * Math.sqrt(1 - damping * damping);
        return (float) (1 - Math.exp(-decay * t)
                * (Math.cos(wd * t) + decay / wd * Math.sin(wd * t)));
    }

    static float pulse(float t, float peak, float sharpness) {
        double x = Math.max(0, t / peak);
        return (float) (Math.pow(x, sharpness) * Math.exp(sharpness * (1 - x)));
    }

    static float ease(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    static float mix(float from, float to, float p) {
        return from + (to - from) * p;
    }

    static float settle(float t, float end, float k, float damping) {
        return mix(spring(t, k, damping), 1, ease(1 + (t - end) / .1f));
    }
}
