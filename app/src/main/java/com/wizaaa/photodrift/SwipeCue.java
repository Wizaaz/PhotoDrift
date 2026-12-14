package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.SparseArray;
import android.view.View;
import android.view.animation.LinearInterpolator;

import static com.wizaaa.photodrift.PlatterMotion.*;

/** One draw-only layer above both cards. Its progress belongs to the gesture, never to a photo. */
final class SwipeCue extends View {
    private final float d = getResources().getDisplayMetrics().density;
    private final Paint plate = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final SparseArray<Drawable> icons = new SparseArray<>();
    private final int[] location = new int[2];
    private final int surface;
    private String direction, label;
    private Drawable glyph;
    private int tint, onTint, glyphTint;
    private float labelWidth;
    private float x, y, targetX, targetY, progress, flight, releaseFrom, pulse;
    private boolean anchored;
    private ValueAnimator recoil, pop;

    SwipeCue(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        surface = context.getColor(R.color.control_surface);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        ring.setStrokeWidth(2*d);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        text.setTextSize(Math.min(18*d, android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, 14, getResources().getDisplayMetrics())));
        plate.setShadowLayer(9*d, 0, 3*d, 0x38000000);
    }

    void track(SwipeCard card, SwipeCard.Listener listener, String next, float amount, int headerBottom) {
        if (amount <= 0) {
            retract();
            return;
        }
        if (recoil != null) { recoil.cancel(); recoil = null; }
        if (!next.equals(direction)) {
            clear();
            direction = next;
            label = listener.caption(next);
            labelWidth = text.measureText(label);
            glyphTint = 0;
            tint = listener.color(next);
            onTint = Color.luminance(tint) > .179 ? Color.BLACK : Color.WHITE;
            int id = listener.icon(next);
            glyph = icons.get(id);
            if (glyph == null) {
                glyph = getContext().getDrawable(id).mutate();
                int half = Math.round(9*d);
                glyph.setBounds(-half, -half, half, half);
                icons.put(id, glyph);
            }
        }
        x = card.getLeft() + card.getWidth() / 2f + Math.max(-24*d, Math.min(24*d, card.getTranslationX()*.15f));
        x = Math.max(64*d, Math.min(getWidth()-64*d, x));
        y = Math.min(getHeight()/2f, Math.max(headerBottom+36*d, Math.min(headerBottom+88*d, card.getTop()+32*d)));
        if (amount >= 1 && progress < 1 && ValueAnimator.areAnimatorsEnabled()) {
            if (pop != null) pop.cancel();
            pop = ValueAnimator.ofFloat(0, .28f);
            pop.setDuration(280);
            pop.setInterpolator(new LinearInterpolator());
            pop.addUpdateListener(a -> {
                pulse = pulse((float)a.getAnimatedValue(), .078f, 3) * (1-a.getAnimatedFraction());
                invalidate();
            });
            pop.start();
        }
        progress = amount;
        invalidate();
    }

    void release(String action, View target) {
        if (recoil != null || !action.equals(direction)) { clear(); return; }
        releaseFrom = progress;
        anchored = target != null;
        if (anchored) {
            getLocationOnScreen(location);
            targetX = -location[0];
            targetY = -location[1];
            target.getLocationOnScreen(location);
            targetX += location[0] + target.getWidth()/2f;
            targetY += location[1] + target.getHeight()/2f;
        }
    }

    void fly(float fraction) {
        if (direction == null) return;
        flight = Math.max(0, Math.min(1, fraction));
        progress = mix(releaseFrom, 1, ease(flight/.35f));
        invalidate();
    }

    private void retract() {
        if (progress == 0 || recoil != null) return;
        if (!ValueAnimator.areAnimatorsEnabled()) { clear(); return; }
        recoil = ValueAnimator.ofFloat(progress, 0);
        recoil.setDuration(165);
        recoil.addUpdateListener(a -> {
            progress = (float)a.getAnimatedValue();
            if (progress == 0) direction = null;
            invalidate();
        });
        recoil.start();
    }

    void clear() {
        if (recoil != null) { recoil.cancel(); recoil = null; }
        if (pop != null) { pop.cancel(); pop = null; }
        direction = null;
        progress = flight = pulse = 0;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (progress <= 0 || flight >= 1) return;
        float show = ease(progress/.38f);
        float expand = ease((progress-.18f)/.61f) * (1-ease(flight/.55f));
        float travel = ease((flight-.1f)/.9f);
        float opacity = show * (1-ease((flight-(anchored ? .68f : .25f))/(anchored ? .32f : .72f)));
        float width = (labelWidth+8*d) * expand;
        float cx = anchored ? mix(x, targetX, travel) : x;
        float cy = anchored ? mix(y, targetY, travel) - 20*d*travel*(1-travel)
                : y + ("down".equals(direction) ? 1 : -1)*travel*32*d;
        float scale = (.65f+.35f*show+.105f*pulse)*(1-.36f*travel);
        int save = canvas.save();
        canvas.translate(cx, cy+8*d*(1-show));
        canvas.scale(scale, scale);
        boolean armed = progress >= 1 || flight > .35f;
        int ink = armed ? onTint : tint;
        plate.setColor(armed ? tint : surface);
        plate.setAlpha(Math.round(255*opacity));
        bounds.set(-22*d-width/2, -22*d, 22*d+width/2, 22*d);
        canvas.drawRoundRect(bounds, 22*d, 22*d, plate);
        canvas.translate(-width/2, 0);
        ring.setColor(ink);
        ring.setAlpha(Math.round(40*opacity));
        canvas.drawCircle(0, 0, 15*d, ring);
        ring.setAlpha(Math.round((armed ? 110 : 255)*opacity));
        canvas.drawArc(-15*d,-15*d,15*d,15*d,-90,360*progress,false,ring);
        if (glyphTint != ink) { glyph.setTint(ink); glyphTint = ink; }
        glyph.setAlpha(Math.round(255*opacity));
        glyph.draw(canvas);
        if (expand > .65f) {
            text.setColor(ink);
            text.setAlpha(Math.round(255*opacity*ease((expand-.65f)/.35f)));
            canvas.drawText(label, 20*d, -(text.ascent()+text.descent())/2, text);
        }
        canvas.restoreToCount(save);
    }

    @Override protected void onDetachedFromWindow() { clear(); super.onDetachedFromWindow(); }
}
