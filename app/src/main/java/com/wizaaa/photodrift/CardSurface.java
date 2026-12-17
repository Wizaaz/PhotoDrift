package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Grip, specular edge and optical offset share the same card-local coordinates. */
final class CardSurface {
    private final SwipeCard card;
    private final float d;
    private final Path outline = new Path();
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix matrix = new Matrix();
    private final LinearGradient shine;
    private float gripX, gripY, pressure, x, y, strength;
    private ValueAnimator pulse;
    private int width, height;

    CardSurface(SwipeCard card) {
        this.card = card;
        d = card.getResources().getDisplayMetrics().density;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1, d * 1.15f));
        shine = new LinearGradient(0, 0, 1, 0,
                new int[]{0x00ffffff, 0x25ffffff, 0xefffffff, 0x40ffffff, 0x00ffffff},
                new float[]{0, .30f, .57f, .76f, 1}, Shader.TileMode.CLAMP);
        edge.setShader(shine);
    }

    void press(float gx, float gy) {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        gripX = gx;
        gripY = gy;
        animateTo(1, 105);
    }

    void release() {
        if (pressure > 0 || strength > 0 || pulse != null) animateTo(0, 175);
    }

    private void animateTo(float end, long duration) {
        stop();
        float oldX = x, oldY = y, oldLight = strength, oldPressure = pressure;
        pulse = ValueAnimator.ofFloat(0, 1);
        pulse.setInterpolator(new DecelerateInterpolator(1.5f));
        pulse.setDuration(duration);
        pulse.addUpdateListener(a -> {
            float t = a.getAnimatedFraction();
            tilt(PlatterMotion.mix(oldPressure, end, t));
            if (end == 0) offset(oldX * (1 - t), oldY * (1 - t), oldLight * (1 - t));
        });
        pulse.start();
    }

    private void tilt(float p) {
        if (p == 0 && pressure == 0) return;
        pressure = p;
        card.setRotationX(-gripY * p * 1.4f);
        card.setRotationY(gripX * p * 1.4f);
    }

    void drag(float dx, float dy) {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        stop();
        float amount = Math.min(1, (float) Math.hypot(dx, dy) / (78 * d));
        tilt(Math.min(pressure, 1 - amount));
        offset(dx, dy, amount);
    }

    private void offset(float dx, float dy, float light) {
        x = dx;
        y = dy;
        strength = light;
        if (card.getChildCount() == 0) return;
        View photo = card.getChildAt(0);
        float zoom = Math.min(.038f, .038f * (float) Math.hypot(dx, dy) / (98 * d));
        float limitX = photo.getWidth() * zoom * .48f;
        float limitY = photo.getHeight() * zoom * .48f;
        photo.setScaleX(1 + zoom);
        photo.setScaleY(1 + zoom);
        photo.setTranslationX(Math.max(-limitX, Math.min(limitX, -dx * .064f)));
        photo.setTranslationY(Math.max(-limitY, Math.min(limitY, -dy * .064f)));
        card.invalidate();
    }

    void draw(Canvas canvas) {
        if (strength <= 0) return;
        if (width != card.getWidth() || height != card.getHeight()) {
            width = card.getWidth();
            height = card.getHeight();
            float inset = edge.getStrokeWidth() / 2;
            ContinuousCorner.set(outline, new RectF(inset, inset, width - inset, height - inset),
                    ContinuousCorner.photoRadius(width, height, d) - inset);
        }
        float w = Math.max(width, height) * .86f;
        float cx = width * (.5f + .27f * gripX) + x * .47f;
        float cy = height * (.5f + .27f * gripY) + y * .47f;
        matrix.setScale(w, 1);
        matrix.postTranslate(cx - .57f * w, cy);
        matrix.postRotate(32 + card.getRotation() * 5 + 12 * gripY, cx, cy);
        shine.setLocalMatrix(matrix);
        edge.setAlpha(Math.round(225 * strength));
        canvas.drawPath(outline, edge);
    }

    private void stop() {
        if (pulse != null) pulse.cancel();
        pulse = null;
    }

    void clear() {
        stop();
        tilt(0);
        offset(0, 0, 0);
    }
}
