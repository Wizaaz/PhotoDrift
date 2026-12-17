package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Progress of the active album, surrounding its album picker shortcut. */
final class AlbumDial extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF circle = new RectF();
    private final Drawable album;
    private final int accent, ink;
    private final float density;
    private int lastDone, lastTotal;
    private float pulse, sweep;
    private ValueAnimator accentMotion;
    private final FloatValueHolder fraction = new FloatValueHolder();
    private final SpringAnimation fill = new SpringAnimation(fraction)
            .setSpring(new SpringForce().setStiffness(440).setDampingRatio(1))
            .setMinimumVisibleChange(.0001f);

    AlbumDial(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        ink = context.getColor(R.color.ink);
        accent = AppAppearance.accent(context);
        album = context.getDrawable(R.drawable.ic_album).mutate();
        album.setTint(ink);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3 * density);
        fill.addUpdateListener((animation, value, velocity) -> invalidate());
        setFocusable(true);
        setTooltipText("切换相册");
    }

    void update(int done, int total) {
        update(done, total, false);
    }

    void update(int done, int total, boolean reviewing) {
        boolean advanced = reviewing && lastTotal == total && done > lastDone && total > 0;
        boolean milestone = advanced && (long) done * 4 / total > (long) lastDone * 4 / total;
        lastDone = done;
        lastTotal = total;
        if (accentMotion != null) accentMotion.cancel();
        pulse = sweep = 0;
        float target = total > 0 ? Math.min(1f, done / (float) total) : 0;
        if (isShown() && isLaidOut() && ValueAnimator.areAnimatorsEnabled()) {
            fill.animateToFinalPosition(target);
            if (advanced) {
                accentMotion = ValueAnimator.ofFloat(0, milestone ? .56f : .32f);
                accentMotion.setDuration(milestone ? 560 : 320);
                accentMotion.setInterpolator(new android.view.animation.LinearInterpolator());
                accentMotion.addUpdateListener(a -> {
                    float t = (float) a.getAnimatedValue();
                    pulse = PlatterMotion.pulse(t, .095f, 5) * (1 - PlatterMotion.ease((t - .23f) / .09f));
                    sweep = milestone ? PlatterMotion.ease((t - .1f) / .46f) : 0;
                    invalidate();
                });
                accentMotion.start();
            }
        } else {
            fill.cancel();
            fraction.setValue(target);
            invalidate();
        }
    }

    @Override public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        float scale = pressed ? .91f : 1;
        animate().scaleX(scale).scaleY(scale).setDuration(pressed ? 85 : 180).start();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        float x = w / 2f, y = h / 2f, radius = 19 * density;
        circle.set(x - radius, y - radius, x + radius, y + radius);
        int edge = Math.round(10 * density);
        album.setBounds(w / 2 - edge, h / 2 - edge, w / 2 + edge, h / 2 + edge);
    }

    @Override protected void onDraw(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(getContext().getColor(R.color.header_controls));
        canvas.drawCircle(circle.centerX(), circle.centerY(), getHeight() / 2f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(ink);
        paint.setAlpha(36);
        canvas.drawOval(circle, paint);
        paint.setColor(accent);
        float arc = fraction.getValue() * 360;
        if (arc > 0) {
            canvas.drawArc(circle, -90, arc, false, paint);
            if (sweep > 0 && sweep < 1) {
                float center = sweep * arc;
                float half = Math.min(19, Math.min(center, arc - center));
                paint.setColor(0x66ffffff);
                canvas.drawArc(circle, center - 90 - half, 2 * half, false, paint);
                paint.setColor(0x99ffffff);
                canvas.drawArc(circle, center - 90 - half / 3, 2 * half / 3, false, paint);
            }
            if (pulse > 0) {
                double angle = Math.toRadians(arc - 90);
                paint.setColor(accent);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(circle.centerX() + (float)Math.cos(angle) * circle.width() / 2,
                        circle.centerY() + (float)Math.sin(angle) * circle.height() / 2,
                        (1.5f + 1.5f * pulse) * density, paint);
            }
        }
        album.draw(canvas);
    }

    @Override protected void onDetachedFromWindow() {
        fill.cancel();
        if (accentMotion != null) accentMotion.cancel();
        super.onDetachedFromWindow();
    }
}
