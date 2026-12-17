package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Two broad pools of reflected light. Never holds or blurs a full-resolution photo. */
final class PhotoAura extends View {
    private static final class Light {
        int[] palette;
        RadialGradient top, bottom;

        void set(int[] colors) {
            if (palette == colors) return;
            palette = colors;
            top = bottom = null;
            if (colors == null || colors.length == 0) return;
            top = glow(colors[colors.length / 2]);
            bottom = glow(colors[(colors.length - 1) * 3 / 4]);
        }

        private static RadialGradient glow(int color) {
            return new RadialGradient(0, 0, 1, new int[]{color, color, color & 0xffffff},
                    new float[]{0, .48f, 1}, Shader.TileMode.CLAMP);
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int strength;
    private final float spread;
    private Light front = new Light(), back = new Light();
    private View card, next;
    private float amount, releaseStart;
    private ValueAnimator returnLight;

    PhotoAura(Context context) {
        super(context);
        strength = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES ? 77 : 51;
        spread = getResources().getDisplayMetrics().density * 108;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void bind(View view, int[] colors) {
        stopReturn();
        if (colors != null && colors == back.palette) {
            Light old = front;
            front = back;
            back = old;
        }
        card = view;
        next = null;
        front.set(colors);
        amount = 0;
        invalidate();
    }

    void drag(View preview, int[] colors, float reveal) {
        stopReturn();
        next = preview;
        back.set(colors);
        amount = Math.min(1, Math.max(0, reveal));
        invalidate();
    }

    void release(View preview, int[] colors) {
        stopReturn();
        next = preview;
        back.set(colors);
        releaseStart = amount;
    }

    void fly(float progress) {
        amount = PlatterMotion.mix(releaseStart, 1, Math.min(1, Math.max(0, progress)));
        invalidate();
    }

    void restore() {
        if (amount == 0 || returnLight != null && returnLight.isRunning()) return;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            amount = 0;
            invalidate();
            return;
        }
        returnLight = ValueAnimator.ofFloat(amount, 0);
        returnLight.setDuration(205);
        returnLight.addUpdateListener(a -> {
            amount = (float) a.getAnimatedValue();
            invalidate();
        });
        returnLight.start();
    }

    private void stopReturn() {
        if (returnLight != null) returnLight.cancel();
        returnLight = null;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (card == null || card.getWidth() == 0) return;
        float p = next != null && next.getWidth() > 0 ? amount : 0;
        drawLight(canvas, card, front, 1 - p);
        if (p > 0) drawLight(canvas, next, back, p);
    }

    private void drawLight(Canvas canvas, View view, Light light, float weight) {
        if (light.top == null || weight <= 0) return;
        float x = (view.getLeft() + view.getRight()) * .5f;
        float y = (view.getTop() + view.getBottom()) * .5f;
        float radiusX = view.getWidth() * .5f + spread;
        float radiusY = view.getHeight() * .25f + spread;
        paint.setAlpha(Math.round(strength * weight));
        pool(canvas, light.top, x, y - view.getHeight() * .25f, radiusX, radiusY);
        pool(canvas, light.bottom, x, y + view.getHeight() * .25f, radiusX, radiusY);
    }

    private void pool(Canvas canvas, Shader shader, float x, float y, float w, float h) {
        int saved = canvas.save();
        canvas.translate(x, y);
        canvas.scale(w, h);
        paint.setShader(shader);
        canvas.drawRect(-1, -1, 1, 1, paint);
        canvas.restoreToCount(saved);
    }

    @Override protected void onDetachedFromWindow() {
        stopReturn();
        super.onDetachedFromWindow();
    }
}
