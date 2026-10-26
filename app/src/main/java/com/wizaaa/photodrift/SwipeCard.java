package com.wizaaa.photodrift;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import java.util.ArrayList;
import java.util.List;

/** A direct-manipulation photo card: drag, threshold feedback, fling and spring return. */
final class SwipeCard extends RoundedFrame {
    interface Listener {
        boolean canSwipe(String direction);
        String caption(String direction);
        int color(String direction);
        int icon(String direction);
        void onDrag(String direction, float progress);
        default void onCommit(String direction) { }
        void onSwipe(String direction);
    }

    private final LinearLayout badge;
    private final TextView badgeText;
    private final ImageView badgeIcon;
    private final List<SpringAnimation> springs = new ArrayList<>();
    private final float density;
    private final int slop;
    private Listener listener;
    private VelocityTracker velocity;
    private float downX, downY;
    private float originX, originY, originRotation, originScale;
    private boolean tracking, dragged, pickedUp, thresholdCrossed, transitioning;
    private String outgoing = "up";
    private String badgeDirection;

    SwipeCard(Context context) {
        super(context, 24);
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClickable(true);
        setClipToOutline(true);
        setElevation(8 * density);
        badge = new LinearLayout(context);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(18), dp(10), dp(18), dp(10));
        badgeIcon = new ImageView(context);
        badge.addView(badgeIcon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        badgeText = new TextView(context);
        badgeText.setTextSize(18);
        badgeText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(-2, -2);
        textLp.setMarginStart(dp(8));
        badge.addView(badgeText, textLp);
        badge.setAlpha(0);
        LayoutParams lp = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(30);
        addView(badge, lp);
    }

    private int dp(float value) { return Math.round(value * density); }
    void setListener(Listener value) { listener = value; }
    boolean isTransitioning() { return transitioning; }
    boolean isDragging() { return tracking && (dragged || pickedUp); }
    private float threshold() { return Math.max(dp(64), Math.min(dp(110), getWidth() * .24f)); }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        if (listener == null || transitioning) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelSprings();
                animate().cancel();
                badge.animate().cancel();
                releaseVelocity();
                velocity = VelocityTracker.obtain();
                trackVelocity(event);
                downX = event.getRawX(); downY = event.getRawY();
                originX = getTranslationX() / resistance(getTranslationX(), true);
                originY = getTranslationY() / resistance(getTranslationY(), false);
                originRotation = getRotation(); originScale = getScaleX();
                pickedUp = Math.hypot(originX, originY) > .5f || Math.abs(originScale - 1) > .001f;
                dragged = false;
                tracking = true;
                thresholdCrossed = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return true;
                trackVelocity(event);
                float dx = event.getRawX() - downX, dy = event.getRawY() - downY;
                if (!dragged && !pickedUp && Math.max(Math.abs(dx), Math.abs(dy)) <= slop) return true;
                dragged = true;
                dx += originX; dy += originY;
                String direction = SwipeDecision.direction(dx, dy);
                boolean allowed = listener.canSwipe(direction);
                // Each axis follows the finger independently, including across diagonals and the center.
                setTranslationX(dx * resistance(dx, true));
                setTranslationY(dy * resistance(dy, false));
                float originLength = originX * originX + originY * originY;
                float weight = originLength < .25f ? 0 : Math.max(0, Math.min(1,
                        (dx * originX + dy * originY) / originLength));
                setRotation(rotationFor(getTranslationX()) + weight * (originRotation
                        - rotationFor(originX * resistance(originX, true))));
                float progress = progressFor(dx, dy);
                setScaleX(1 - progress * .025f + weight * (originScale - (1 - progressFor(originX, originY) * .025f)));
                setScaleY(getScaleX());
                showBadge(direction, allowed ? progress : Math.min(.5f, progress));
                listener.onDrag(direction, allowed ? progress : 0);
                boolean crossed = allowed && (thresholdCrossed ? progress > .74f : progress >= 1);
                if (crossed && !thresholdCrossed) performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE);
                if (!crossed && thresholdCrossed) performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE);
                thresholdCrossed = crossed;
                return true;
            case MotionEvent.ACTION_UP:
                if (!tracking) return true;
                tracking = false;
                trackVelocity(event);
                velocity.computeCurrentVelocity(1000);
                float x = originX + event.getRawX() - downX, y = originY + event.getRawY() - downY;
                String action = SwipeDecision.direction(x, y);
                boolean commit = dragged && listener.canSwipe(action) && SwipeDecision.commits(x, y,
                        velocity.getXVelocity(), velocity.getYVelocity(), threshold(), density);
                releaseVelocity();
                if (commit) animateAction(action);
                else {
                    if (!dragged && !pickedUp && Math.max(Math.abs(x), Math.abs(y)) < slop) performClick();
                    settle();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                tracking = false;
                releaseVelocity();
                settle();
                return true;
            default: return true;
        }
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    private float resistance(float value, boolean horizontal) {
        String direction = horizontal ? (value >= 0 ? "right" : "left") : (value >= 0 ? "down" : "up");
        return listener.canSwipe(direction) ? 1 : .16f;
    }

    private float rotationFor(float x) { return Math.max(-9, Math.min(9, x / Math.max(1, getWidth()) * 7)); }
    private float progressFor(float x, float y) { return Math.min(1, Math.max(Math.abs(x), Math.abs(y)) / threshold()); }

    private void trackVelocity(MotionEvent event) {
        MotionEvent screenEvent = MotionEvent.obtain(event);
        screenEvent.offsetLocation(event.getRawX() - event.getX(), event.getRawY() - event.getY());
        velocity.addMovement(screenEvent);
        screenEvent.recycle();
    }

    private void showBadge(String direction, float progress) {
        badge.bringToFront();
        if (!direction.equals(badgeDirection)) {
            badgeDirection = direction;
            badgeText.setText(listener.caption(direction));
            badgeText.setTextColor(listener.color(direction));
            badgeIcon.setImageResource(listener.icon(direction));
            badgeIcon.setColorFilter(listener.color(direction));
            GradientDrawable background = new GradientDrawable();
            background.setColor(0xF22B2833);
            background.setCornerRadius(dp(24));
            background.setStroke(dp(1), listener.color(direction));
            badge.setBackground(background);
        }
        badge.setAlpha(Math.min(1, progress * 2));
        badge.setScaleX(.92f + .08f * progress); badge.setScaleY(badge.getScaleX());
        badge.setRotation(-getRotation() * .7f);
    }

    void animateAction(String direction) {
        if (!isEnabled() || transitioning || listener == null || !listener.canSwipe(direction)) return;
        transitioning = true;
        cancelSprings();
        if (!thresholdCrossed) performHapticFeedback(HapticFeedbackConstants.GESTURE_END);
        outgoing = direction;
        releaseVelocity();
        showBadge(direction, 1);
        listener.onDrag(direction, 1);
        listener.onCommit(direction);
        float x = getTranslationX(), y = getTranslationY();
        float distance = Math.max(getRootView().getHeight(), getRootView().getWidth()) * 1.2f;
        switch (direction) {
            case "left": x = -distance; break;
            case "right": x = distance; break;
            case "down": y = distance; break;
            default: y = -distance; break;
        }
        if (!ValueAnimator.areAnimatorsEnabled()) {
            setAlpha(0);
            listener.onSwipe(direction);
            return;
        }
        animate().translationX(x).translationY(y).rotation("left".equals(direction) ? -16 :
                "right".equals(direction) ? 16 : getRotation()).alpha(.15f).scaleX(.92f).scaleY(.92f)
                .setDuration(230).setInterpolator(new PathInterpolator(.3f, 0, .8f, .15f))
                .setListener(new AnimatorListenerAdapter() {
                    private boolean cancelled;
                    @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
                    @Override public void onAnimationEnd(Animator animation) {
                        animate().setListener(null);
                        if (!cancelled) listener.onSwipe(direction);
                    }
                }).start();
    }

    void reveal() {
        boolean entering = transitioning;
        animate().setListener(null).cancel();
        cancelSprings();
        transitioning = false;
        badge.setAlpha(0);
        badgeDirection = null;
        if (!entering || !ValueAnimator.areAnimatorsEnabled()) { reset(); return; }
        setRotation(0); setAlpha(1); setScaleX(.975f); setScaleY(.975f);
        setTranslationX("left".equals(outgoing) ? dp(16) : "right".equals(outgoing) ? -dp(16) : 0);
        setTranslationY("up".equals(outgoing) ? dp(16) : "down".equals(outgoing) ? -dp(16) : 0);
        springHome();
    }

    void revealInPlace() {
        animate().setListener(null).cancel();
        badge.animate().cancel();
        cancelSprings(); releaseVelocity();
        tracking = false; dragged = false; pickedUp = false; thresholdCrossed = false; transitioning = false;
        badge.setAlpha(0); badgeDirection = null;
        reset();
    }

    private void settle() {
        if (listener != null) listener.onDrag(badgeDirection == null ? outgoing : badgeDirection, 0);
        badge.animate().alpha(0).setDuration(120).start();
        if (!ValueAnimator.areAnimatorsEnabled()) { reset(); return; }
        springHome();
    }

    private void springHome() {
        cancelSprings();
        spring(DynamicAnimation.TRANSLATION_X, 0);
        spring(DynamicAnimation.TRANSLATION_Y, 0);
        spring(DynamicAnimation.ROTATION, 0);
        spring(DynamicAnimation.SCALE_X, 1);
        spring(DynamicAnimation.SCALE_Y, 1);
        setAlpha(1);
    }

    private void spring(DynamicAnimation.ViewProperty property, float target) {
        SpringAnimation animation = new SpringAnimation(this, property);
        animation.setSpring(new SpringForce(target).setStiffness(430).setDampingRatio(.86f));
        springs.add(animation);
        animation.start();
    }

    private void cancelSprings() {
        for (SpringAnimation animation : springs) animation.cancel();
        springs.clear();
    }

    private void reset() {
        setTranslationX(0); setTranslationY(0); setRotation(0); setAlpha(1);
        setScaleX(1); setScaleY(1);
    }

    private void releaseVelocity() { if (velocity != null) { velocity.recycle(); velocity = null; } }

    @Override protected void onDetachedFromWindow() {
        animate().setListener(null).cancel();
        cancelSprings();
        releaseVelocity();
        super.onDetachedFromWindow();
    }
}
