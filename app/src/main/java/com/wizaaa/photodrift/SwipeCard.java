package com.wizaaa.photodrift;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import java.util.ArrayList;
import java.util.List;

/** A direct-manipulation photo card: drag, threshold feedback, fling and spring return. */
final class SwipeCard extends RoundedFrame implements SwipeTrail.Target {
    private static final float DRAG_SHRINK = .025f;
    private static final float DRAG_STRETCH_X = .035f;
    private static final float DRAG_COMPRESS_Y = .015f;

    interface Listener {
        boolean canSwipe(String direction);
        String caption(String direction);
        int color(String direction);
        int icon(String direction);
        void onDrag(String direction, float progress);
        default void onFlip() { }
        default void onImmersion(boolean active) { }
        default void onCommit(String direction) { }
        default android.graphics.RectF viewport() { return null; }
        default void onRelease(String direction) { }
        default void onFlightProgress(float progress) { }
        default void onFlightEnd(boolean animated) { }
        void onSwipe(String direction);
    }

    private final List<SpringAnimation> springs = new ArrayList<>();
    private final float density;
    private final int slop;
    private Listener listener;
    private VelocityTracker velocity;
    private ValueAnimator flight;
    private boolean coasting;
    private SwipeTrail trail;
    private final CardSurface surface;
    private final int doubleSlop;
    private boolean secondTap;
    private final Runnable openPhoto = this::performClick;
    private boolean tickOnReturn;

    SwipeTrail takeTrail() {
        SwipeTrail result = trail;
        trail = null;
        return result;
    }

    private void samplePose() {
        if (trail == null) trail = new SwipeTrail(density);
        trail.add(getTranslationX(), getTranslationY(), getRotation(), getScaleX(), getScaleY());
    }

    @Override public void apply(float x, float y, float angle, float sx, float sy) {
        setTranslationX(x);
        setTranslationY(y);
        setRotation(angle);
        setScaleX(sx);
        setScaleY(sy);
    }
    private float downX, downY, gripX, gripY, angularVelocity;
    private final SpringAnimation turn = new SpringAnimation(this, DynamicAnimation.ROTATION)
            .setSpring(new SpringForce(0).setStiffness(840).setDampingRatio(.79f))
            .setMinimumVisibleChange(.006f);
    private boolean immersed;
    private final Runnable hold = this::beginImmersion;
    private float originX, originY, scaleOffsetX, scaleOffsetY;
    private float leftGain=1,rightGain=1,upGain=1,downGain=1;
    private boolean tracking, dragged, pickedUp, thresholdCrossed, transitioning;
    private String outgoing = "up";
    private String badgeDirection;
    private final Runnable releaseRate = this::releaseMotionRate;

    SwipeCard(Context context) {
        super(context, ContinuousCorner.PHOTO_RADIUS_DP, false);
        density = getResources().getDisplayMetrics().density;
        surface = new CardSurface(this);
        doubleSlop = ViewConfiguration.get(context).getScaledDoubleTapSlop();
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        turn.addUpdateListener((animation, angle, speed) -> angularVelocity = speed);
        setClickable(true);
        setClipToOutline(true);
        setElevation(0);
    }

    private int dp(float value) { return Math.round(value * density); }
    void setListener(Listener value) { listener = value; }
    boolean isTransitioning() { return transitioning; }
    boolean isDragging() { return tracking && (dragged || pickedUp); }
    private float threshold() { return Math.max(dp(64), Math.min(dp(110), getWidth() * .24f)); }

    @android.annotation.SuppressLint("ClickableViewAccessibility") // Shared handleTouch calls performClick only for a photo tap.
    @Override public boolean onTouchEvent(MotionEvent event) { return handleTouch(event,false); }

    boolean onStageTouchEvent(MotionEvent event) { return handleTouch(event,true); }

    @Override public void onDrawForeground(android.graphics.Canvas canvas) {
        super.onDrawForeground(canvas);
        surface.draw(canvas);
    }

    void cancelTap() {
        removeCallbacks(openPhoto);
        secondTap = false;
    }

    private void beginImmersion() {
        if (!tracking || dragged || pickedUp || transitioning || !isEnabled() || !isShown()
                || !listener.canSwipe("up")) return;
        surface.release();
        immersed = true;
        releaseVelocity();
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        listener.onImmersion(true);
    }

    void cancelHold() {
        cancelTap();
        removeCallbacks(hold);
        if (immersed) {
            immersed = tracking = false;
            listener.onImmersion(false);
            releaseMotionRate();
        }
    }

    private boolean handleTouch(MotionEvent event, boolean fromStage) {
        int actionType = event.getActionMasked();
        if (actionType != MotionEvent.ACTION_MOVE) removeCallbacks(hold);
        if (immersed) {
            if (actionType == MotionEvent.ACTION_UP || actionType == MotionEvent.ACTION_CANCEL
                    || actionType == MotionEvent.ACTION_POINTER_DOWN) cancelHold();
            return true;
        }
        if (!isEnabled()) return false;
        if (listener == null || transitioning) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                boolean left=listener.canSwipe("left"), right=listener.canSwipe("right");
                boolean up=listener.canSwipe("up"), down=listener.canSwipe("down");
                if(!left&&!right&&!up&&!down){tracking=false;return true;}
                leftGain=left?1:.16f;rightGain=right?1:.16f;upGain=up?1:.16f;downGain=down?1:.16f;
                boostMotionRate();
                cancelSprings();
                animate().cancel();
                releaseVelocity();
                velocity = VelocityTracker.obtain();
                trackVelocity(event);
                secondTap = !fromStage && getHandler() != null && getHandler().hasCallbacks(openPhoto)
                        && Math.hypot(event.getRawX() - downX, event.getRawY() - downY) <= doubleSlop;
                removeCallbacks(openPhoto);
                downX = event.getRawX(); downY = event.getRawY();
                originX = getTranslationX() / resistance(getTranslationX(), true);
                originY = getTranslationY() / resistance(getTranslationY(), false);
                float originScaleX = getScaleX(), originScaleY = getScaleY();
                pickedUp = Math.hypot(originX, originY) > .5f || Math.abs(originScaleX - 1) > .001f
                        || Math.abs(originScaleY - 1) > .001f;
                gripX = fromStage ? 0 : 2 * event.getX() / Math.max(1, getWidth()) - 1;
                gripY = fromStage ? 0 : 2 * event.getY() / Math.max(1, getHeight()) - 1;
                if (!fromStage && !pickedUp) {
                    if (getRotation() != 0) turn.animateToFinalPosition(0);
                    if (!secondTap) surface.press(gripX, gripY);
                    postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                }
                float originProgress = progressFor(originX, originY);
                float originSqueeze = horizontalProgress(originX, originY, originProgress);
                float originBase = 1 - originProgress * DRAG_SHRINK;
                scaleOffsetX = originScaleX - (originBase + DRAG_STRETCH_X * originSqueeze);
                scaleOffsetY = originScaleY - (originBase - DRAG_COMPRESS_Y * originSqueeze);
                trail = null;
                dragged = false;
                tracking = true;
                thresholdCrossed = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return true;
                trackVelocity(event);
                float dx = event.getRawX() - downX, dy = event.getRawY() - downY;
                if (!dragged && !pickedUp && Math.max(Math.abs(dx), Math.abs(dy)) <= slop) return true;
                if (!dragged) removeCallbacks(hold);
                dragged = true;
                dx += originX; dy += originY;
                String direction = SwipeDecision.direction(dx, dy);
                boolean allowed = listener.canSwipe(direction);
                // Each axis follows the finger independently, including across diagonals and the center.
                setTranslationX(dx * resistance(dx, true));
                setTranslationY(dy * resistance(dy, false));
                if (ValueAnimator.areAnimatorsEnabled()) {
                    turn.animateToFinalPosition(PhotoMotion.tilt(gripX, gripY,
                            getTranslationX() / threshold(), getTranslationY() / threshold()));
                }
                float progress = progressFor(dx, dy);
                float originLength = originX * originX + originY * originY;
                float weight = originLength < .25f ? 1 - progress : Math.max(0, Math.min(1,
                        (dx * originX + dy * originY) / originLength));
                float squeeze = horizontalProgress(dx, dy, progress);
                float base = 1 - progress * DRAG_SHRINK;
                setScaleX(base + DRAG_STRETCH_X * squeeze + weight * scaleOffsetX);
                setScaleY(base - DRAG_COMPRESS_Y * squeeze + weight * scaleOffsetY);
                surface.drag(getTranslationX(), getTranslationY());
                samplePose();
                badgeDirection = direction;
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
                velocity.computeCurrentVelocity(1000,ViewConfiguration.get(getContext()).getScaledMaximumFlingVelocity());
                float x = originX + event.getRawX() - downX, y = originY + event.getRawY() - downY;
                String action = SwipeDecision.direction(x, y);
                boolean commit = dragged && listener.canSwipe(action) && SwipeDecision.commits(x, y,
                        velocity.getXVelocity(), velocity.getYVelocity(), threshold(), density);
                float velocityX = velocity.getXVelocity(), velocityY = velocity.getYVelocity();
                releaseVelocity();
                surface.release();
                if (commit) animateAction(action, velocityX, velocityY);
                else {
                    if (!fromStage && !dragged && !pickedUp && Math.max(Math.abs(x), Math.abs(y)) < slop) {
                        if (secondTap) {
                            surface.clear();
                            listener.onFlip();
                            releaseMotionRate();
                            return true;
                        }
                        postDelayed(openPhoto, ViewConfiguration.getDoubleTapTimeout());
                    }
                    boolean substantial = dragged && Math.hypot(getTranslationX(), getTranslationY()) > dp(32);
                    if (dragged || pickedUp) settle(velocityX, velocityY);
                    else postDelayed(releaseRate, 200);
                    tickOnReturn = substantial && ValueAnimator.areAnimatorsEnabled();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                cancelTap();
                surface.release();
                tracking = false;
                releaseVelocity();
                settle();
                return true;
            default: return true;
        }
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    private float resistance(float value, boolean horizontal) {
        return horizontal?(value>=0?rightGain:leftGain):(value>=0?downGain:upGain);
    }

    private float progressFor(float x, float y) { return Math.min(1, Math.max(Math.abs(x), Math.abs(y)) / threshold()); }

    private static float horizontalProgress(float x, float y, float progress) {
        float horizontal = x * x;
        return progress * horizontal / Math.max(1, horizontal + y * y);
    }

    private void trackVelocity(MotionEvent event) {
        MotionEvent screenEvent = MotionEvent.obtain(event);
        screenEvent.offsetLocation(event.getRawX() - event.getX(), event.getRawY() - event.getY());
        velocity.addMovement(screenEvent);
        screenEvent.recycle();
    }

    void animateAction(String direction) {
        trail = null;
        animateAction(direction, 0, 0);
    }

    private void animateAction(String direction, float velocityX, float velocityY) {
        if (!isEnabled() || transitioning || listener == null || !listener.canSwipe(direction)) return;
        cancelHold();
        float spin = angularVelocity;
        float startAngle = getRotation();
        float targetAngle = dragged ? 1.4f * PhotoMotion.tilt(gripX, gripY,
                (getTranslationX() + velocityX * .065f) / threshold(),
                (getTranslationY() + velocityY * .065f) / threshold()) : 0;
        transitioning = true;
        boostMotionRate();
        cancelSprings();
        samplePose();
        outgoing = direction;
        releaseVelocity();
        badgeDirection = direction;
        listener.onCommit(direction);
        float x = getTranslationX(), y = getTranslationY();
        boolean horizontal="left".equals(direction)||"right".equals(direction);
        android.view.View parent=getParent() instanceof android.view.View?(android.view.View)getParent():getRootView();
        android.graphics.RectF viewport=listener.viewport();
        if(viewport==null)viewport=new android.graphics.RectF(0,0,parent.getWidth(),parent.getHeight());
        float targetScaleX = horizontal ? .98f : .94f;
        float targetScaleY = horizontal ? .955f : .94f;
        float scaledWidth = targetScaleX * getWidth();
        float scaledHeight = targetScaleY * getHeight();
        float centerX=getLeft()+getWidth()/2f, centerY=getTop()+getHeight()/2f;
        switch (direction) {
            case "left": x = viewport.left-centerX-scaledWidth/2-dp(12); break;
            case "right": x = viewport.right-centerX+scaledWidth/2+dp(12); break;
            case "down": y = viewport.bottom-centerY+scaledHeight/2+dp(12); break;
            default: y = viewport.top-centerY-scaledHeight/2-dp(12); break;
        }
        // Include the swept corner in the exit distance.
        float clearance = Math.abs((float)Math.sin(Math.toRadians(targetAngle))) * .5f;
        if (horizontal) x += Math.signum(x) * scaledHeight * clearance;
        else y += Math.signum(y) * scaledWidth * clearance;
        boolean alreadyOutside=horizontal?(x<0?getTranslationX()<=x:getTranslationX()>=x):(y<0?getTranslationY()<=y:getTranslationY()>=y);
        listener.onRelease(direction);
        if (!horizontal) performHapticFeedback(HapticFeedbackConstants.GESTURE_END);
        if (alreadyOutside || !ValueAnimator.areAnimatorsEnabled()) {
            trail.add(x, y, targetAngle, targetScaleX, targetScaleY);
            setAlpha(0);
            listener.onFlightEnd(false);
            listener.onSwipe(direction);
            return;
        }
        float remaining=horizontal?Math.abs(x-getTranslationX()):Math.abs(y-getTranslationY());
        float axisVelocity=horizontal?velocityX:velocityY;
        float signedVelocity=axisVelocity*Math.signum(horizontal?x-getTranslationX():y-getTranslationY());
        long duration=PhotoMotion.duration(remaining,signedVelocity,horizontal?parent.getWidth():parent.getHeight());
        float startX=getTranslationX(),startY=getTranslationY();
        float startScaleX = getScaleX(), startScaleY = getScaleY();
        float targetX=x,targetY=y;
        float start=horizontal?startX:startY,target=horizontal?targetX:targetY;
        // Each axis starts at the release velocity, including a diagonal's smaller component.
        // The incoming card uses the same flight clock and is promoted without a second entrance.
        SwipeTrail path = trail;
        flight=ValueAnimator.ofFloat(0,1);
        flight.setDuration(duration);
        flight.setInterpolator(new android.view.animation.LinearInterpolator());
        flight.addUpdateListener(a->{
            float t=(float)a.getAnimatedValue();
            float frameX = PhotoMotion.position(startX,targetX,velocityX,t,duration);
            float frameY = PhotoMotion.position(startY,targetY,velocityY,t,duration);
            setRotation(PhotoMotion.position(startAngle, targetAngle, spin, t, duration));
            setTranslationX(frameX);
            setTranslationY(frameY);
            setScaleX(PhotoMotion.position(startScaleX,targetScaleX,0,t,duration));
            setScaleY(PhotoMotion.position(startScaleY,targetScaleY,0,t,duration));
            path.add(frameX, frameY, getRotation(), getScaleX(), getScaleY());
            if (!coasting) listener.onFlightProgress(((horizontal ? frameX : frameY) - start) / (target - start));
        });
        flight.addListener(new AnimatorListenerAdapter() {
                    private boolean cancelled;
                    @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
                    @Override public void onAnimationEnd(Animator animation) {
                        flight=null;
                        if (coasting) {
                            coasting = false;
                            setVisibility(INVISIBLE);
                            transitioning = false;
                            releaseMotionRate();
                        } else if (!cancelled) {
                            listener.onFlightEnd(true);
                            listener.onSwipe(direction);
                        }
                    }
                });
        flight.start();
    }

    // Detach the existing trajectory from the deck's progress callbacks. The
    // very same view finishes moving, without a snapshot or restarting its clock.
    void handOffFlight() {
        if (flight == null || coasting || flight.getAnimatedFraction() < .28f) return;
        coasting = true;
        setEnabled(false);
        setTranslationZ("down".equals(outgoing) ? 0 : dp(1.5f));
        listener.onFlightEnd(true);
        listener.onSwipe(outgoing);
    }

    boolean coasting() { return coasting; }

    void reveal() {
        boolean entering = transitioning;
        cancelHold();
        cancelFlight();
        animate().setListener(null).cancel();
        cancelSprings();
        transitioning = false;
        badgeDirection = null;
        if (!entering || !ValueAnimator.areAnimatorsEnabled()) { reset(); return; }
        setAlpha(1); setScaleX(.975f); setScaleY(.975f);
        setTranslationX("left".equals(outgoing) ? dp(16) : "right".equals(outgoing) ? -dp(16) : 0);
        setTranslationY("up".equals(outgoing) ? dp(16) : "down".equals(outgoing) ? -dp(16) : 0);
        springHome();
    }

    void revealInPlace() {
        cancelHold();
        cancelFlight();
        animate().setListener(null).cancel();
        cancelSprings(); releaseVelocity();
        tracking = false; dragged = false; pickedUp = false; thresholdCrossed = false; transitioning = false;
        badgeDirection = null;
        reset();
        boostMotionRate();
        postDelayed(releaseRate,500);
    }

    void springArrivalScale() {
        cancelSprings();
        boostMotionRate();
        float velocity = .55f + 8 * (1 - getScaleX());
        spring(DynamicAnimation.SCALE_X, 1, 320, .62f, velocity);
        spring(DynamicAnimation.SCALE_Y, 1, 320, .62f, velocity);
        postDelayed(releaseRate, 500);
    }

    void adoptPreview() {
        // The preview is already on screen. Keep its live scale spring running.
        cancelHold();
        cancelFlight();animate().setListener(null).cancel();
        releaseVelocity();
        tracking = dragged = pickedUp = thresholdCrossed = transitioning = false;
        badgeDirection = null;
    }

    private void settle() {
        settle(0,0);
    }

    private void settle(float velocityX,float velocityY) {
        if (listener != null) listener.onDrag(badgeDirection == null ? outgoing : badgeDirection, 0);
        if (!ValueAnimator.areAnimatorsEnabled()) { reset(); removeCallbacks(releaseRate); post(releaseRate); return; }
        springHome(velocityX*resistance(getTranslationX(),true),velocityY*resistance(getTranslationY(),false));
    }

    private void springHome() {
        springHome(0,0);
    }

    private void springHome(float velocityX,float velocityY) {
        boostMotionRate();
        float spin = angularVelocity;
        cancelSprings();
        turn.setStartVelocity(spin);
        turn.animateToFinalPosition(0);
        spring(DynamicAnimation.TRANSLATION_X, 0,430,.76f,velocityX);
        spring(DynamicAnimation.TRANSLATION_Y, 0,430,.86f,velocityY);
        spring(DynamicAnimation.SCALE_X, 1);
        spring(DynamicAnimation.SCALE_Y, 1);
        setAlpha(1);
        postDelayed(releaseRate,500);
    }

    private void boostMotionRate() {
        removeCallbacks(releaseRate);
        setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_HIGH);
    }

    private void releaseMotionRate() {
        boolean moving=tracking||transitioning||turn.isRunning();
        for(SpringAnimation spring:springs) moving|=spring.isRunning();
        if(moving)postDelayed(releaseRate,80);
        else setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
    }

    private void spring(DynamicAnimation.ViewProperty property, float target) {
        spring(property, target, 430, .86f, 0);
    }

    private void spring(DynamicAnimation.ViewProperty property, float target,
                        float stiffness, float damping, float velocity) {
        SpringAnimation animation = new SpringAnimation(this, property);
        animation.setSpring(new SpringForce(target).setStiffness(stiffness).setDampingRatio(damping));
        animation.setStartVelocity(velocity);
        if (property == DynamicAnimation.TRANSLATION_X || property == DynamicAnimation.TRANSLATION_Y) {
            animation.addUpdateListener((a, value, speed) -> {
                if (tickOnReturn && Math.hypot(getTranslationX(), getTranslationY()) <= dp(2)) {
                    tickOnReturn = false;
                    if (isShown() && hasWindowFocus()) performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK);
                }
            });
        }
        springs.add(animation);
        animation.start();
    }

    private void cancelSprings() {
        tickOnReturn = false;
        turn.cancel();
        turn.setStartVelocity(0);
        angularVelocity = 0;
        for (SpringAnimation animation : springs) animation.cancel();
        springs.clear();
    }

    private void cancelFlight() {
        if(flight!=null){flight.cancel();flight=null;}
    }

    private void reset() {
        surface.clear();
        turn.cancel();
        setRotation(0);
        setTranslationX(0); setTranslationY(0); setAlpha(1);
        setScaleX(1); setScaleY(1);
    }

    private void releaseVelocity() { if (velocity != null) { velocity.recycle(); velocity = null; } }

    @Override protected void onDetachedFromWindow() {
        surface.clear();
        cancelHold();
        cancelFlight();
        removeCallbacks(releaseRate);
        setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
        animate().setListener(null).cancel();
        cancelSprings();
        releaseVelocity();
        super.onDetachedFromWindow();
    }
}
