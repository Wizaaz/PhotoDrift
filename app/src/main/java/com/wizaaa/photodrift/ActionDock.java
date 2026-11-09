package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.widget.LinearLayout;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** One row of actions inside the persistent dock shell. */
final class ActionDock extends LinearLayout {
    static final int PADDING_DP = 4;
    static final int EDGE_MARGIN_DP = 21;
    static final int MAX_WIDTH_DP = 360;
    static final int HEIGHT_DP = 62;

    private final Paint lens = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path lensPath = new Path();
    private final RectF lensBounds = new RectF();
    private final SpringAnimation travel, lift, jelly, shellPull, shellPress;
    private final FloatValueHolder jellyAmount = new FloatValueHolder();
    private final FloatValueHolder pullAmount = new FloatValueHolder();
    private final FloatValueHolder pressAmount = new FloatValueHolder();
    private View shell;
    private long velocityTime;
    private float lastVelocity;
    private float center, raised, slotWidth, requestedLift;
    private float touchStart;
    private final int touchSlop;
    private PhotoActionButton pressed, selected, dragTarget;
    private boolean navigationStyle, dragging;
    private final Runnable drop = new Runnable() {
        @Override public void run() {
            boolean arrived = selected == null || Math.abs(center - midpoint(selected)) <= slotWidth * .04f;
            if (requestedLift == 1 && (raised < .975f || !arrived)) {
                postOnAnimation(this);
            } else {
                moveLens(selected, 0, false);
            }
        }
    };

    ActionDock(Context context) {
        super(context);
        int inset = Math.round(PADDING_DP * getResources().getDisplayMetrics().density);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setPadding(inset, inset, inset, inset);
        setClipChildren(false);
        setClipToPadding(false);
        setWillNotDraw(false);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        lens.setColor(context.getColor(R.color.dock_lens));
        travel = spring("lensCenter", true, 247, .85f);
        lift = spring("lensLift", false, 632, 1);
        jelly = effect(jellyAmount, 100, .4f, this::invalidate);
        shellPull = effect(pullAmount, 2742, 1, this::paintShell);
        shellPress = effect(pressAmount, 311, .593f, this::paintShell);
        travel.addUpdateListener((animation, position, velocity) -> deformLens(velocity));
        travel.addEndListener((animation, canceled, position, velocity) -> {
            velocityTime = 0;
            lastVelocity = 0;
            if (!canceled) retarget(jelly, 0);
        });
    }

    void useNavigationStyle(View surface) {
        navigationStyle = true;
        shell = surface;
    }

    boolean paintsSelection() {
        return navigationStyle;
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (!navigationStyle) return;
        if (selected == null) {
            selected = (PhotoActionButton) getChildAt(getChildCount() - 1);
            selected.setSelected(true);
        }
        if (changed || slotWidth == 0) {
            travel.cancel();
            center = midpoint(selected);
            slotWidth = selected.getWidth();
        }
    }

    void select(PhotoActionButton button) {
        if (!navigationStyle || selected == button) return;
        if (selected != null) selected.setSelected(false);
        selected = button;
        selected.setSelected(true);
        if (!dragging && pressed == null && requestedLift == 0) moveLens(selected, 0, false);
    }

    void feedback(String direction, float progress) {
        PhotoActionButton target = null;
        for (int i = 0; i < getChildCount(); i++) {
            PhotoActionButton button = (PhotoActionButton) getChildAt(i);
            boolean active = !direction.isEmpty() && button.direction.equals(direction) && button.isEnabled();
            button.feedback(active ? progress : 0);
            if (active) target = button;
        }
        if (!dragging && pressed == null && (target != null || requestedLift > 0)) {
            removeCallbacks(drop);
            if (target != null && progress > 0) moveLens(target, progress, true);
            else moveLens(selected, 0, false);
        }
    }

    void press(PhotoActionButton button, boolean down) {
        if (dragging) return;
        removeCallbacks(drop);
        if (down) {
            pressed = button;
            retarget(shellPress, 1);
            moveLens(button, 1, false);
        } else if (pressed == button) {
            pressed = null;
            retarget(shellPress, 0);
            settleToSelection();
        }
    }

    private void settleToSelection() {
        if (selected != null) moveCenter(midpoint(selected), false);
        if (ValueAnimator.areAnimatorsEnabled()) postOnAnimation(drop);
        else moveLens(selected, 0, false);
    }

    private void moveLens(PhotoActionButton target, float amount, boolean follow) {
        float next = target == null ? 0 : Math.max(0, Math.min(1, amount));
        if (target != null) {
            slotWidth = target.getWidth();
            moveCenter(midpoint(target), follow);
        }
        boolean animate = ValueAnimator.areAnimatorsEnabled();
        if (next != requestedLift) {
            requestedLift = next;
            if (animate) {
                float stiffness = follow ? 1024 : 632;
                float damping = follow ? .9f : 1f;
                lift.getSpring().setStiffness(stiffness).setDampingRatio(damping);
                lift.animateToFinalPosition(next);
            } else raised = next;
        }
        invalidate();
    }

    private void moveCenter(float position, boolean follow) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            travel.cancel();
            center = position;
            invalidate();
            return;
        }
        if (!navigationStyle && raised < .01f) center = position;
        travel.getSpring().setStiffness(follow ? 1024 : 247).setDampingRatio(follow ? .9f : .85f);
        travel.animateToFinalPosition(position);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (!navigationStyle) return super.onInterceptTouchEvent(event);
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) touchStart = event.getX();
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE && pressed != null
                && Math.abs(event.getX() - touchStart) > touchSlop) {
            dragging = true;
            pressed = null;
            removeCallbacks(drop);
            followPointer(event.getX());
            return true;
        }
        return super.onInterceptTouchEvent(event);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!dragging) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE -> followPointer(event.getX());
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                PhotoActionButton target = event.getActionMasked() == MotionEvent.ACTION_UP
                        && event.getY() >= -dp(8) && event.getY() <= getHeight() + dp(8)
                        ? enabledButtonAt(event.getX()) : null;
                dragging = false;
                retarget(shellPull, 0);
                retarget(shellPress, 0);
                if (dragTarget != null) dragTarget.feedback(0);
                dragTarget = null;
                if (target != null) target.performClick();
                settleToSelection();
            }
        }
        return true;
    }

    private void followPointer(float x) {
        PhotoActionButton target = enabledButtonAt(x);
        if (target != dragTarget) {
            if (dragTarget != null) dragTarget.feedback(0);
            dragTarget = target;
            if (target != null) {
                target.feedback(1);
                performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK);
            }
        }
        float first = midpoint((PhotoActionButton) getChildAt(0));
        float last = midpoint((PhotoActionButton) getChildAt(getChildCount() - 1));
        float edge = Math.max(Math.min(first, last), Math.min(Math.max(first, last), x));
        float pitch = Math.abs(last - first) / (getChildCount() - 1);
        float overflow = x - Math.max(0, Math.min(getWidth(), x));
        retarget(shellPull, rubberBand(overflow, getHeight() * 7f / 32));
        moveCenter(edge + rubberBand(x - edge, pitch * .35f), true);
    }

    private static float rubberBand(float distance, float limit) {
        if (limit <= 0) return 0;
        return Math.copySign(limit * (1 - 1 / (1 + .55f * Math.abs(distance) / limit)), distance);
    }

    private void deformLens(float pixelsPerSecond) {
        if (!navigationStyle || slotWidth == 0) return;
        long now = SystemClock.elapsedRealtimeNanos();
        float velocity = pixelsPerSecond / slotWidth;
        float braking = velocityTime == 0 || now == velocityTime ? 0
                : Math.max(0, -(velocity - lastVelocity) * Math.signum(velocity)
                        * 1_000_000_000f / (now - velocityTime));
        retarget(jelly, .20f * (float) Math.tanh(Math.abs(velocity) / 3)
                - .15f * (float) Math.tanh(braking / 25));
        lastVelocity = velocity;
        velocityTime = now;
    }

    private static SpringAnimation effect(FloatValueHolder holder, float stiffness, float damping, Runnable draw) {
        SpringAnimation animation = new SpringAnimation(holder)
                .setMinimumVisibleChange(.001f)
                .setSpring(new SpringForce(0).setStiffness(stiffness).setDampingRatio(damping));
        animation.addUpdateListener((spring, value, velocity) -> draw.run());
        return animation;
    }

    private static void retarget(SpringAnimation animation, float target) {
        if (ValueAnimator.areAnimatorsEnabled()
                && (animation.isRunning() || animation.getSpring().getFinalPosition() != target))
            animation.animateToFinalPosition(target);
    }

    private void paintShell() {
        if (shell == null || getWidth() == 0 || getVisibility() != VISIBLE) return;
        float swell = 1 + Math.max(0, pressAmount.getValue()) * dp(16) / getWidth();
        float pull = pullAmount.getValue();
        shell.setScaleX(swell * (1 + .5f * Math.abs(pull) / getWidth()));
        shell.setScaleY(swell);
        shell.setTranslationX(pull);
    }

    private PhotoActionButton enabledButtonAt(float x) {
        for (int i = 0; i < getChildCount(); i++) {
            PhotoActionButton child = (PhotoActionButton) getChildAt(i);
            if (x >= child.getLeft() && x <= child.getRight() && child.isEnabled()) return child;
        }
        return null;
    }

    private static float midpoint(PhotoActionButton button) {
        return button.getLeft() + button.getWidth() / 2f;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if ((!navigationStyle && raised <= .001f) || slotWidth == 0) return;
        float amount = Math.max(0, Math.min(1.08f, raised));
        float growth = dp(16) * amount;
        float stretch = navigationStyle ? jellyAmount.getValue() : 0;
        float width = (slotWidth + dp(8) + growth) * (1 + stretch);
        float height = (getHeight() - dp(8) + growth) * (1 - 1.4f * stretch);
        float middle = getHeight() / 2f;
        lensBounds.set(center - width / 2, middle - height / 2,
                center + width / 2, middle + height / 2);
        ContinuousCorner.set(lensPath, lensBounds, height / 2);
        lens.setAlpha(navigationStyle ? 255 : Math.round(255 * Math.min(1, amount * 2.2f)));
        canvas.drawPath(lensPath, lens);
        if (navigationStyle) {
            float inkHalf = dp(14);
            for (int i = 0; i < getChildCount(); i++) {
                PhotoActionButton button = (PhotoActionButton) getChildAt(i);
                float x = midpoint(button);
                float overlap = Math.min(lensBounds.right, x + inkHalf)
                        - Math.max(lensBounds.left, x - inkHalf);
                float coverage = Math.max(0, Math.min(1, overlap / (2 * inkHalf)));
                button.paintLens(coverage, amount * coverage);
            }
        }
    }

    private SpringAnimation spring(String name, boolean horizontal, float stiffness, float damping) {
        FloatPropertyCompat<ActionDock> property = new FloatPropertyCompat<>(name) {
            @Override public float getValue(ActionDock dock) { return horizontal ? dock.center : dock.raised; }
            @Override public void setValue(ActionDock dock, float value) {
                if (horizontal) dock.center = value;
                else dock.raised = value;
                dock.invalidate();
            }
        };
        return new SpringAnimation(this, property)
                .setMinimumVisibleChange(horizontal ? .25f : .001f)
                .setSpring(new SpringForce(0).setStiffness(stiffness).setDampingRatio(damping));
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(drop);
        travel.cancel();
        lift.cancel();
        jelly.cancel();
        shellPull.cancel();
        shellPress.cancel();
        if (shell != null) {
            shell.setScaleX(1);
            shell.setScaleY(1);
            shell.setTranslationX(0);
        }
        pressed = dragTarget = null;
        dragging = false;
        raised = requestedLift = 0;
        super.onDetachedFromWindow();
    }

    private float dp(int value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
