package com.wizaaa.photodrift;

/** Finite, velocity-continuous travel from a finger-controlled pose to rest. */
final class PhotoMotion {
    private PhotoMotion() { }

    // A panorama should uncover its successor as its short edge moves away.
    // Both axes contribute, without switching curves at the diagonal.
    static float reveal(float dx, float dy, float width, float height, float minTravel) {
        float x = dx / Math.max(minTravel, width * .88f);
        float y = dy / Math.max(minTravel, height * .82f);
        float p = Math.min(1, (float)Math.hypot(x, y));
        return p * (1.45f - .45f*p);
    }

    // Torque around the centre, in units of one drag threshold. A soft limit
    // keeps the far corner close to the finger even on very tall photos.
    static float tilt(float grabX, float grabY, float x, float y) {
        return 3.6f * (float) Math.tanh((grabX * y - grabY * x) * .86f);
    }

    // Land before the outgoing card clears the screen. The next drag can
    // take over with no discontinuity in the preview's position or scale.
    static float arrival(float progress) {
        float p = Math.max(0, Math.min(1, progress / .66f));
        return p * (1 + p * (1 - p));
    }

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
