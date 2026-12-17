package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Entrance and press-to-view share one clock, handing control back on a new touch. */
final class PhotoPresentation {
    private final View header, caption, actions, aura;
    private View photo, preview;
    private ValueAnimator motion;
    private boolean first = true;
    private float focus;

    PhotoPresentation(View header, View caption, View actions, View aura) {
        this.header = header;
        this.caption = caption;
        this.actions = actions;
        this.aura = aura;
    }

    void prepare() {
        if (first && ValueAnimator.areAnimatorsEnabled()) header.setTransitionAlpha(.42f);
    }

    void showHeader() {
        header.setTransitionAlpha(1);
    }

    void enter(View card, View back) {
        if (!first) return;
        first = false;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            showHeader();
            return;
        }
        float headerStart = header.getTransitionAlpha();
        photo = card;
        preview = back;
        play(460, t -> {
            float open = PlatterMotion.settle(t * .46f, .46f, 230, .84f);
            scale(.947f + .053f * open);
            card.setTransitionAlpha(.35f + .65f * PlatterMotion.ease(t / .34f));
            aura.setTransitionAlpha(PlatterMotion.ease(t / .82f));
            back.setTransitionAlpha(PlatterMotion.ease((t - .22f) / .63f));
            caption.setTransitionAlpha(PlatterMotion.ease((t - .27f) / .53f));
            header.setTransitionAlpha(PlatterMotion.mix(headerStart, 1, PlatterMotion.ease((t - .38f) / .62f)));
        });
    }

    void immerse(View card, View back, boolean active) {
        if (!active && photo == null) return;
        photo = card;
        preview = back;
        float start = focus;
        float startCaption = caption.getTransitionAlpha();
        float startHeader = header.getTransitionAlpha();
        float startPreview = back.getTransitionAlpha();
        float zoom = Math.min(.043f, 20 * card.getResources().getDisplayMetrics().density
                / Math.max(1, card.getWidth()));
        play(active ? 260 : 310, t -> {
            focus = PlatterMotion.mix(start, active ? 1 : 0, PlatterMotion.ease(t));
            scale(1 + zoom * focus);
            float text = active ? 1 - PlatterMotion.ease(t / .72f)
                    : PlatterMotion.mix(startCaption, 1, PlatterMotion.ease((t - .12f) / .72f));
            caption.setTransitionAlpha(text);
            actions.setTransitionAlpha(text);
            header.setTransitionAlpha(active ? 1 - PlatterMotion.ease(t / .88f)
                    : PlatterMotion.mix(startHeader, 1, PlatterMotion.ease((t - .29f) / .71f)));
            back.setTransitionAlpha(active ? 1 - PlatterMotion.ease(t / .6f)
                    : PlatterMotion.mix(startPreview, 1, PlatterMotion.ease(t / .8f)));
        });
    }

    private interface Frame { void draw(float fraction); }

    private void play(long duration, Frame frame) {
        if (motion != null) motion.cancel();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            frame.draw(1);
            return;
        }
        frame.draw(0);
        motion = ValueAnimator.ofFloat(0, 1);
        motion.setDuration(duration);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(a -> frame.draw((float) a.getAnimatedValue()));
        motion.start();
    }

    private void scale(float value) {
        photo.setScaleX(value);
        photo.setScaleY(value);
    }

    void finish() {
        if (photo == null) return;
        if (motion != null) motion.cancel();
        motion = null;
        focus = 0;
        scale(1);
        photo.setTransitionAlpha(1);
        preview.setTransitionAlpha(1);
        aura.setTransitionAlpha(1);
        header.setTransitionAlpha(1);
        caption.setTransitionAlpha(1);
        actions.setTransitionAlpha(1);
        photo = preview = null;
    }
}
