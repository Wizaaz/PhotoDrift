package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.widget.ImageView;

/** Only the preview image is filtered. The parent still clips a crisp, continuous corner. */
final class PhotoDepth {
    private static final int STEPS = 16;
    private final RenderEffect[] blur = new RenderEffect[STEPS + 1];
    private final PorterDuffColorFilter[] shade = new PorterDuffColorFilter[STEPS + 1];
    private ImageView image;
    private int level;
    private float focus, releaseFocus;
    private ValueAnimator returnMotion;

    void reveal(ImageView view, float fraction) {
        stopReturn();
        if (image != view) {
            clear();
            image = view;
        }
        apply(fraction);
    }

    void release() {
        stopReturn();
        releaseFocus = focus;
    }

    void fly(float fraction) {
        apply(PlatterMotion.mix(releaseFocus, 1, fraction));
    }

    void rest(ImageView view, boolean animate) {
        if (!animate || image != view || focus <= 0 || !ValueAnimator.areAnimatorsEnabled()) {
            reveal(view, 0);
            return;
        }
        stopReturn();
        returnMotion = ValueAnimator.ofFloat(focus, 0);
        returnMotion.setDuration(210);
        returnMotion.addUpdateListener(a -> apply((float) a.getAnimatedValue()));
        returnMotion.start();
    }

    private void apply(float fraction) {
        if (image == null) return;
        focus = Math.max(0, Math.min(1, fraction));
        int step = ValueAnimator.areAnimatorsEnabled()
                ? Math.round(STEPS * (1 - PlatterMotion.ease(focus / .85f))) : 0;
        if (step == level) return;
        level = step;
        if (step != 0 && blur[step] == null) {
            float radius = 4.2f * image.getResources().getDisplayMetrics().density * step / STEPS;
            blur[step] = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP);
            shade[step] = new PorterDuffColorFilter((step * 2) << 24, PorterDuff.Mode.SRC_ATOP);
        }
        image.setRenderEffect(blur[step]);
        image.setColorFilter(shade[step]);
    }

    private void stopReturn() {
        if (returnMotion != null) returnMotion.cancel();
        returnMotion = null;
    }

    void clear() {
        stopReturn();
        if (image != null) {
            image.setRenderEffect(null);
            image.clearColorFilter();
        }
        image = null;
        level = 0;
        focus = releaseFocus = 0;
    }
}
