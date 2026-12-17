package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.SparseArray;
import android.view.View;
import android.view.animation.LinearInterpolator;

import static com.wizaaa.photodrift.PlatterMotion.*;

/** One draw-only layer above both cards. The progress belongs to a gesture, never to a photo. */
final class SwipeCue extends View {
    private final float d = getResources().getDisplayMetrics().density;
    private final float radius = 24*d, trackRadius = 16.5f*d;
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final Path wipe = new Path();
    private final SparseArray<Drawable> icons = new SparseArray<>();
    private final int[] location = new int[2];
    private String direction, label;
    private Drawable glyph, inverse;
    private float labelWidth;
    private float x, y, targetX, targetY, progress, flight, releaseFrom;
    private float confirmation, pulse;
    private boolean anchored, armed, waitingForSave;
    private ValueAnimator recoil, pop;

    SwipeCue(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        boolean dark = Color.luminance(context.getColor(R.color.control_surface)) < .5f;
        // A single quiet surface, even when the photo underneath is very bright or busy.
        shadow.setColor(dark ? 0xff2c2c30 : 0xfffafbfc);
        shadow.setShadowLayer(10*d, 0, 4*d, dark ? 0x46000000 : 0x210e1524);
        glass.setShader(new LinearGradient(0, -radius, 0, radius,
                dark ? 0xff343438 : 0xffffffff, dark ? 0xff242428 : 0xfff7f8fa, Shader.TileMode.CLAMP));
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1, .75f*d));
        rim.setShader(new LinearGradient(0, -radius, 0, radius,
                dark ? 0x44ffffff : 0xffffffff, dark ? 0x0fffffff : 0x100d1c33, Shader.TileMode.CLAMP));
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        ring.setStrokeWidth(1.8f*d);
        text.setColor(context.getColor(R.color.ink));
        text.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        text.setTextSize(Math.min(19*d, android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, 15, getResources().getDisplayMetrics())));
    }

    private Drawable icon(int id, boolean filled) {
        int key = filled ? -id : id;
        Drawable drawable = icons.get(key);
        if (drawable == null) {
            drawable = getContext().getDrawable(id).mutate();
            int half = Math.round(9.5f*d);
            drawable.setBounds(-half, -half, half, half);
            icons.put(key, drawable);
        }
        return drawable;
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
            int tint = listener.color(next);
            disc.setColor(tint);
            ring.setColor(tint);
            int id = listener.icon(next);
            glyph = icon(id, false);
            glyph.setTint(tint);
            inverse = icon(id, true);
            inverse.setTint(Color.luminance(tint) > .179 ? Color.BLACK : Color.WHITE);
        }
        float margin = radius + (labelWidth+14*d)/2 + 10*d;
        float center = card.getLeft() + card.getWidth()/2f;
        x = Math.max(margin, Math.min(getWidth()-margin, center + Math.max(-12*d, Math.min(12*d, card.getTranslationX()*.09f))));
        // Sit in the gap if it fits. Otherwise keep the whole cue inside the image.
        float gap = card.getTop() - headerBottom;
        y = gap >= 72*d ? card.getTop() - Math.min(52*d, gap/2) : card.getTop() + 48*d;
        y = Math.min(getHeight()/2f, Math.max(headerBottom+32*d, y));
        progress = Math.min(1, amount);
        arm(progress >= 1);
        invalidate();
    }

    private void arm(boolean ready) {
        if (armed == ready) return;
        armed = ready;
        if (pop != null) pop.cancel();
        float target = ready ? 1 : 0;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            confirmation = target;
            pulse = 0;
            return;
        }
        float start = confirmation, previousPulse = pulse;
        pop = ValueAnimator.ofFloat(0, ready ? .28f : .12f);
        pop.setDuration(ready ? 280 : 120);
        pop.setInterpolator(new LinearInterpolator());
        pop.addUpdateListener(a -> {
            float t = (float)a.getAnimatedValue();
            confirmation = mix(start, target, ease(t/(ready ? .135f : .12f)));
            pulse = previousPulse*(1-ease(t/.09f));
            if (ready) pulse += (1-start)*pulse(t,.095f,3)*(1-a.getAnimatedFraction());
            invalidate();
        });
        pop.start();
    }

    void release(String action, View target) {
        if (recoil != null || !action.equals(direction)) { clear(); return; }
        releaseFrom = progress;
        arm(true);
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

    void waitForFavorite() {
        if ("left".equals(direction)) waitingForSave = true;
    }

    boolean favoriteOrigin(android.graphics.PointF point) {
        if (!waitingForSave || !isShown()) return false;
        getLocationOnScreen(location);
        point.set(x + location[0], y + location[1]);
        return true;
    }

    void finishFlight() {
        if (!waitingForSave) clear();
        else fly(1);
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
        arm(false);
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
        waitingForSave = anchored = armed = false;
        progress = flight = pulse = confirmation = 0;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (progress <= 0 || (flight >= 1 && !waitingForSave)) return;
        float show = ease(progress/.32f);
        float expand = ease((progress-.14f)/.62f) * (1-ease(flight/.48f));
        float travel = waitingForSave ? 0 : ease((flight-.12f)/.88f);
        float opacity = waitingForSave ? show : show * (1-ease((flight-(anchored ? .68f : .25f))/(anchored ? .32f : .72f)));
        float extra = (labelWidth + 14*d) * expand;
        float cx = anchored ? mix(x, targetX, travel) : x;
        float cy = anchored ? mix(y, targetY, travel) - 56*d*travel*(1-travel)
                : y + ("down".equals(direction) ? 1 : -1)*travel*32*d;
        float scale = (.72f+.28f*show+.046f*pulse)*(1-.38f*travel);
        int save = canvas.save();
        canvas.translate(cx, cy+7*d*(1-show)-1.7f*d*pulse);
        canvas.scale(scale, scale);
        bounds.set(-radius-extra/2, -radius, radius+extra/2, radius);
        // Fade the compact group as one layer, without a full-screen offscreen buffer.
        if (opacity < 1) canvas.saveLayerAlpha(bounds.left-24*d,-48*d,bounds.right+24*d,52*d,Math.round(255*opacity));
        canvas.drawRoundRect(bounds, radius, radius, shadow);
        canvas.drawRoundRect(bounds, radius, radius, glass);
        float inset = rim.getStrokeWidth()/2;
        bounds.inset(inset, inset);
        canvas.drawRoundRect(bounds, radius-inset, radius-inset, rim);

        canvas.translate(-extra/2, 0);
        float reveal = ease((expand-.72f)/.28f);
        if (reveal > 0) {
            // Keep the whole word inside the rounded end, even on a slow reversal.
            float fit = Math.min(1, (extra-9*d)/labelWidth);
            int caption = canvas.save();
            canvas.translate(25*d, 2*d*(1-reveal));
            canvas.scale(fit, fit);
            text.setAlpha(Math.round(255*reveal));
            canvas.drawText(label, 0, -(text.ascent()+text.descent())/2, text);
            canvas.restoreToCount(caption);
        }
        drawProgress(canvas, Math.max(confirmation, ease(flight/.32f)));
        canvas.restoreToCount(save);
    }

    private void drawProgress(Canvas canvas, float fill) {
        float r = trackRadius;
        disc.setAlpha(23);
        canvas.drawCircle(0, 0, r, disc);
        ring.setAlpha(36);
        canvas.drawCircle(0, 0, r, ring);
        ring.setAlpha(255);
        canvas.drawArc(-r,-r,r,r,-90,360*progress,false,ring);
        // Fill inward from the completed progress ring. Clip the contrasting
        // glyph to the same moving edge, so it never flashes between two tints.
        float scale = .96f + .04f*progress + .18f*pulse;
        if (fill < 1) drawGlyph(canvas, glyph, scale);
        if (fill > 0) {
            float outer = r + ring.getStrokeWidth()/2;
            float inner = (r-ring.getStrokeWidth()/2)*(1-fill);
            wipe.rewind();
            wipe.addCircle(0,0,outer,Path.Direction.CW);
            if (inner > 0) wipe.addCircle(0,0,inner,Path.Direction.CCW);
            disc.setAlpha(255);
            canvas.drawPath(wipe, disc);
            int save = canvas.save();
            canvas.clipPath(wipe);
            drawGlyph(canvas, inverse, scale);
            canvas.restoreToCount(save);
        }
    }

    private void drawGlyph(Canvas canvas, Drawable drawable, float scale) {
        int save = canvas.save();
        canvas.scale(scale, scale);
        drawable.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override protected void onDetachedFromWindow() { clear(); super.onDetachedFromWindow(); }
}
