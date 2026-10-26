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
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

/** A direct-manipulation photo card: drag, threshold feedback, fling and spring return. */
final class SwipeCard extends FrameLayout {
    interface Listener {
        boolean canSwipe(String direction);
        String caption(String direction);
        int color(String direction);
        void onSwipe(String direction);
    }

    private final TextView badge;
    private final float density;
    private final int slop;
    private Listener listener;
    private VelocityTracker velocity;
    private float downX, downY;
    private boolean tracking, thresholdCrossed, transitioning;
    private String outgoing = "up";
    private String badgeDirection;

    SwipeCard(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClickable(true);
        setClipToOutline(true);
        setElevation(8 * density);
        badge = new TextView(context);
        badge.setTextSize(23);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(22), dp(12), dp(22), dp(12));
        badge.setAlpha(0);
        LayoutParams lp = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(30);
        addView(badge, lp);
    }

    private int dp(float value) { return Math.round(value * density); }
    void setListener(Listener value) { listener = value; }
    boolean isTransitioning() { return transitioning; }
    private float threshold() { return Math.max(dp(64), Math.min(dp(110), getWidth() * .24f)); }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (listener == null || transitioning) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                animate().cancel();
                releaseVelocity();
                velocity = VelocityTracker.obtain();
                velocity.addMovement(event);
                downX = event.getRawX(); downY = event.getRawY();
                tracking = true;
                thresholdCrossed = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return true;
                velocity.addMovement(event);
                float dx = event.getRawX() - downX, dy = event.getRawY() - downY;
                if (Math.max(Math.abs(dx), Math.abs(dy)) <= slop) return true;
                String direction = SwipeDecision.direction(dx, dy);
                boolean allowed = listener.canSwipe(direction);
                float resistance = allowed ? 1 : .16f;
                setTranslationX(dx * resistance);
                setTranslationY(dy * resistance);
                setRotation(Math.max(-11, Math.min(11, dx / Math.max(1, getWidth()) * 12)));
                float progress = Math.min(1, Math.max(Math.abs(dx), Math.abs(dy)) / threshold());
                setScaleX(1 - progress * .025f); setScaleY(getScaleX());
                if (allowed) showBadge(direction, progress);
                else badge.setAlpha(0);
                boolean crossed = allowed && progress >= 1;
                if (crossed && !thresholdCrossed) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                thresholdCrossed = crossed;
                return true;
            case MotionEvent.ACTION_UP:
                if (!tracking) return true;
                tracking = false;
                velocity.addMovement(event);
                velocity.computeCurrentVelocity(1000);
                float x = event.getRawX() - downX, y = event.getRawY() - downY;
                String action = SwipeDecision.direction(x, y);
                boolean commit = listener.canSwipe(action) && SwipeDecision.commits(x, y,
                        velocity.getXVelocity(), velocity.getYVelocity(), threshold(), density);
                releaseVelocity();
                if (commit) animateAction(action);
                else {
                    if (Math.max(Math.abs(x), Math.abs(y)) < slop) performClick();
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

    private void showBadge(String direction, float progress) {
        badge.bringToFront();
        if (!direction.equals(badgeDirection)) {
            badgeDirection = direction;
            badge.setText(listener.caption(direction));
            badge.setTextColor(listener.color(direction));
            GradientDrawable background = new GradientDrawable();
            background.setColor(Color.argb(235, 20, 27, 35));
            background.setCornerRadius(dp(20));
            background.setStroke(dp(1), listener.color(direction));
            badge.setBackground(background);
        }
        badge.setAlpha(Math.min(1, progress * 1.6f));
        badge.setScaleX(.9f + .1f * progress); badge.setScaleY(badge.getScaleX());
    }

    void animateAction(String direction) {
        if (transitioning || listener == null || !listener.canSwipe(direction)) return;
        transitioning = true;
        outgoing = direction;
        releaseVelocity();
        showBadge(direction, 1);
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
                .setDuration(220).setInterpolator(new PathInterpolator(.3f, 0, 1, 1))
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
        transitioning = false;
        badge.setAlpha(0);
        badgeDirection = null;
        if (!entering || !ValueAnimator.areAnimatorsEnabled()) { reset(); return; }
        setRotation(0); setAlpha(0); setScaleX(.97f); setScaleY(.97f);
        setTranslationX("left".equals(outgoing) ? dp(28) : "right".equals(outgoing) ? -dp(28) : 0);
        setTranslationY("up".equals(outgoing) ? dp(24) : "down".equals(outgoing) ? -dp(24) : 0);
        animate().translationX(0).translationY(0).scaleX(1).scaleY(1).alpha(1)
                .setDuration(320).setInterpolator(new OvershootInterpolator(.7f)).start();
    }

    private void settle() {
        badge.animate().alpha(0).setDuration(120).start();
        if (!ValueAnimator.areAnimatorsEnabled()) { reset(); return; }
        animate().translationX(0).translationY(0).rotation(0).scaleX(1).scaleY(1).alpha(1)
                .setDuration(360).setInterpolator(new OvershootInterpolator(1.1f)).start();
    }

    private void reset() {
        setTranslationX(0); setTranslationY(0); setRotation(0); setAlpha(1);
        setScaleX(1); setScaleY(1);
    }

    private void releaseVelocity() { if (velocity != null) { velocity.recycle(); velocity = null; } }

    @Override protected void onDetachedFromWindow() {
        animate().setListener(null).cancel();
        releaseVelocity();
        super.onDetachedFromWindow();
    }
}
