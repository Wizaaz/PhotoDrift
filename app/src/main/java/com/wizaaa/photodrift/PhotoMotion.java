package com.wizaaa.photodrift;

/** Finite, velocity-continuous travel from a finger-controlled pose to rest. */
final class PhotoMotion {
    private PhotoMotion() { }

    static long duration(float distance, float forwardVelocity, float viewport) {
        float speed = Math.max(viewport * 4, forwardVelocity);
        float milliseconds = Math.max(120, Math.min(280, 1000 * distance / Math.max(1, speed)));
        // Keep fast releases monotone without throwing away their initial velocity.
        if (forwardVelocity > 0) milliseconds = Math.min(milliseconds, 3000 * distance / forwardVelocity);
        return Math.max(1, (long) milliseconds);
    }

    static float position(float start, float end, float velocity, float fraction, long duration) {
        double t = Math.max(0, Math.min(1, fraction));
        double remaining = 1 - t;
        // Carry the finger's velocity into release, then finish with zero velocity and acceleration.
        double blend = t * t * (6 - 8 * t + 3 * t * t);
        double momentum = t * remaining * remaining * remaining;
        return (float) (start + (end - start) * blend + velocity * (duration / 1000.0) * momentum);
    }
}
