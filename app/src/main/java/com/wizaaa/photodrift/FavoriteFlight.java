package com.wizaaa.photodrift;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.drawable.Drawable;
import android.view.View;
import androidx.core.graphics.ColorUtils;
import android.view.animation.LinearInterpolator;

import static com.wizaaa.photodrift.PlatterMotion.*;

/** A separate, non-interactive overlay so the next card can already follow a finger. */
final class FavoriteFlight extends View {
    private final float density = getResources().getDisplayMetrics().density;
    private final int[] location = new int[2];
    private final PointF start = new PointF();
    private final Paint badge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable heart, rim;
    private float endX, endY, lift, phase;
    private int tint;
    private ValueAnimator motion;

    FavoriteFlight(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int half = Math.round(11 * density);
        heart = context.getDrawable(R.drawable.ic_favorite).mutate();
        rim = context.getDrawable(R.drawable.ic_favorite).mutate();
        heart.setBounds(-half, -half, half, half);
        rim.setBounds(-half, -half, half, half);
        rim.setTint(Color.WHITE);
        badge.setShadowLayer(7 * density, 0, 3 * density, 0x27000000);
    }

    void send(SwipeCue cue, HeaderIconButton menu, int color) {
        stop();
        if (!ValueAnimator.areAnimatorsEnabled() || !isLaidOut() || !cue.favoriteOrigin(start)) {
            menu.confirm(R.drawable.ic_favorite, color);
            return;
        }
        tint = color;
        getLocationOnScreen(location);
        start.offset(-location[0], -location[1]);
        endX = -location[0];
        endY = -location[1];
        menu.getLocationOnScreen(location);
        endX += location[0] + menu.getWidth() / 2f;
        endY += location[1] + menu.getHeight() / 2f;
        lift = Math.min(54 * density, Math.max(0, (start.y + endY) * .5f - 26 * density));
        phase = 0;
        motion = ValueAnimator.ofFloat(0, 1);
        motion.setDuration(315);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (motion != animation) return;
                motion = null;
                invalidate();
                menu.confirm(R.drawable.ic_favorite, color);
            }
        });
        motion.start();
    }

    void stop() {
        if (motion == null) return;
        motion.removeAllListeners();
        motion.cancel();
        motion = null;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (motion == null) return;
        float t = phase;
        float p = t * t * (2 - t);
        float detach = ease(t / .35f);
        float rise = 4 * p * (1 - p);
        int save = canvas.save();
        canvas.translate(mix(start.x, endX, p), mix(start.y, endY, p) - lift * rise);
        if (detach < 1) {
            badge.setColor(getContext().getColor(R.color.header_controls));
            badge.setAlpha(Math.round(255 * (1 - detach)));
            canvas.drawCircle(0, 0, (24 - 10 * detach) * density, badge);
            badge.setColor(tint);
            badge.setAlpha(Math.round(255 * (1 - detach)));
            canvas.drawCircle(0, 0, 17 * (1 - detach) * density, badge);
        }
        float size = .87f + .13f * detach + .36f * pulse(t, .36f, 4) * (1 - p);
        canvas.scale(size, size);
        canvas.rotate(-16 * rise);
        int edge = canvas.save();
        canvas.scale(1.17f, 1.17f);
        rim.setAlpha(Math.round(230 * detach * (1 - ease((t - .78f) / .22f))));
        rim.draw(canvas);
        canvas.restoreToCount(edge);
        heart.setTint(ColorUtils.blendARGB(Color.luminance(tint) > .179 ? Color.BLACK : Color.WHITE, tint, detach));
        heart.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
