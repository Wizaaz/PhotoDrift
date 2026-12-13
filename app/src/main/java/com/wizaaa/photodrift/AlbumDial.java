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
        float target = total > 0 ? Math.min(1f, done / (float) total) : 0;
        if (isShown() && isLaidOut() && ValueAnimator.areAnimatorsEnabled()) {
            fill.animateToFinalPosition(target);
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
        if (fraction.getValue() > 0) canvas.drawArc(circle, -90, fraction.getValue() * 360, false, paint);
        album.draw(canvas);
    }

    @Override protected void onDetachedFromWindow() {
        fill.cancel();
        super.onDetachedFromWindow();
    }
}
