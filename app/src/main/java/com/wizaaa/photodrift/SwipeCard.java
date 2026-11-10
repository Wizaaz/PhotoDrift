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
final class SwipeCard extends RoundedFrame {
    interface Listener {
        boolean canSwipe(String direction);
        String caption(String direction);
        int color(String direction);
        int icon(String direction);
        void onDrag(String direction, float progress);
        default void onCommit(String direction) { }
        default android.graphics.RectF viewport() { return null; }
        default android.graphics.PointF destination(String direction) { return null; }
        default void onRelease(String direction,long duration,android.animation.TimeInterpolator easing) { }
        void onSwipe(String direction);
    }

    private final List<SpringAnimation> springs = new ArrayList<>();
    private final float density;
    private final int slop;
    private Listener listener;
    private VelocityTracker velocity;
    private ValueAnimator flight;
    private float downX, downY;
    private float originX, originY, originRotation, originScale;
    private float leftGain=1,rightGain=1,upGain=1,downGain=1;
    private boolean tracking, dragged, pickedUp, thresholdCrossed, transitioning;
    private String outgoing = "up";
    private String badgeDirection;
    private final Runnable releaseRate = this::releaseMotionRate;

    SwipeCard(Context context) {
        super(context, ContinuousCorner.PHOTO_RADIUS_DP);
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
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

    private boolean allowed(String direction, boolean fromStage) {
        return (!fromStage||"up".equals(direction)||"down".equals(direction))&&listener.canSwipe(direction);
    }

    private boolean handleTouch(MotionEvent event, boolean fromStage) {
        if (!isEnabled()) return false;
        if (listener == null || transitioning) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                boolean left=allowed("left",fromStage), right=allowed("right",fromStage);
                boolean up=allowed("up",fromStage), down=allowed("down",fromStage);
                if(!left&&!right&&!up&&!down){tracking=false;return true;}
                leftGain=left?1:.16f;rightGain=right?1:.16f;upGain=up?1:.16f;downGain=down?1:.16f;
                boostMotionRate();
                cancelSprings();
                animate().cancel();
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
                boolean allowed = allowed(direction,fromStage);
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
                boolean commit = dragged && allowed(action,fromStage) && SwipeDecision.commits(x, y,
                        velocity.getXVelocity(), velocity.getYVelocity(), threshold(), density);
                float velocityX = velocity.getXVelocity(), velocityY = velocity.getYVelocity();
                releaseVelocity();
                if (commit) animateAction(action, velocityX, velocityY);
                else {
                    if (!fromStage && !dragged && !pickedUp && Math.max(Math.abs(x), Math.abs(y)) < slop) performClick();
                    settle(velocityX,velocityY);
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
        return horizontal?(value>=0?rightGain:leftGain):(value>=0?downGain:upGain);
    }

    private float rotationFor(float x) { return Math.max(-9, Math.min(9, x / Math.max(1, getWidth()) * 7)); }
    private float progressFor(float x, float y) { return Math.min(1, Math.max(Math.abs(x), Math.abs(y)) / threshold()); }

    private void trackVelocity(MotionEvent event) {
        MotionEvent screenEvent = MotionEvent.obtain(event);
        screenEvent.offsetLocation(event.getRawX() - event.getX(), event.getRawY() - event.getY());
        velocity.addMovement(screenEvent);
        screenEvent.recycle();
    }

    void animateAction(String direction) {
        animateAction(direction, 0, 0);
    }

    private void animateAction(String direction, float velocityX, float velocityY) {
        if (!isEnabled() || transitioning || listener == null || !listener.canSwipe(direction)) return;
        transitioning = true;
        boostMotionRate();
        cancelSprings();
        performHapticFeedback("right".equals(direction) ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.GESTURE_END);
        outgoing = direction;
        releaseVelocity();
        badgeDirection = direction;
        listener.onCommit(direction);
        float x = getTranslationX(), y = getTranslationY();
        boolean horizontal="left".equals(direction)||"right".equals(direction);
        android.view.View parent=getParent() instanceof android.view.View?(android.view.View)getParent():getRootView();
        android.graphics.RectF viewport=listener.viewport();
        if(viewport==null)viewport=new android.graphics.RectF(0,0,parent.getWidth(),parent.getHeight());
        android.graphics.PointF destination=listener.destination(direction);
        boolean recycling="right".equals(direction);
        float scale=destination!=null?Math.min(.10f,dp(22)/(float)Math.max(1,Math.max(getWidth(),getHeight()))):recycling?.82f:horizontal?.90f:.94f;
        float rotation=destination!=null?0:horizontal?("left".equals(direction)?-3:3):getRotation();
        double radians=Math.toRadians(rotation);
        float rotatedWidth=scale*(float)(getWidth()*Math.abs(Math.cos(radians))+getHeight()*Math.abs(Math.sin(radians)));
        float rotatedHeight=scale*(float)(getHeight()*Math.abs(Math.cos(radians))+getWidth()*Math.abs(Math.sin(radians)));
        float centerX=getLeft()+getWidth()/2f, centerY=getTop()+getHeight()/2f;
        switch (direction) {
            case "left": x = viewport.left-centerX-rotatedWidth/2-dp(12); break;
            case "right": x = viewport.right-centerX+rotatedWidth/2+dp(12); break;
            case "down": y = viewport.bottom-centerY+rotatedHeight/2+dp(12); break;
            default: y = viewport.top-centerY-rotatedHeight/2-dp(12); break;
        }
        if(destination!=null){x=destination.x-centerX;y=destination.y-centerY;}
        boolean alreadyOutside=horizontal?(x<0?getTranslationX()<=x:getTranslationX()>=x):(y<0?getTranslationY()<=y:getTranslationY()>=y);
        if ((alreadyOutside&&destination==null) || !ValueAnimator.areAnimatorsEnabled()) {
            listener.onRelease(direction,0,null);
            setAlpha(0);
            listener.onSwipe(direction);
            return;
        }
        float remaining=horizontal?Math.abs(x-getTranslationX()):Math.abs(y-getTranslationY());
        float axisVelocity=horizontal?velocityX:velocityY;
        float signedVelocity=axisVelocity*Math.signum(horizontal?x-getTranslationX():y-getTranslationY());
        long duration=PhotoMotion.duration(remaining,signedVelocity,horizontal?parent.getWidth():parent.getHeight());
        float startX=getTranslationX(),startY=getTranslationY(),startRotation=getRotation(),startScale=getScaleX();
        float targetX=x,targetY=y;
        float start=horizontal?startX:startY,target=horizontal?targetX:targetY;
        android.animation.TimeInterpolator easing=t->(PhotoMotion.position(start,target,axisVelocity,t,duration)-start)/(target-start);
        listener.onRelease(direction,duration,easing);
        // Each axis starts at the release velocity, including a diagonal's smaller component.
        // The incoming card uses the same flight clock and is promoted without a second entrance.
        flight=ValueAnimator.ofFloat(0,1);
        flight.setDuration(duration);
        flight.setInterpolator(new android.view.animation.LinearInterpolator());
        float rotationVelocity=Math.abs(startRotation)<9?velocityX/Math.max(1,getWidth())*7:0;
        flight.addUpdateListener(a->{
            float t=(float)a.getAnimatedValue();
            setTranslationX(PhotoMotion.position(startX,targetX,velocityX,t,duration));
            setTranslationY(PhotoMotion.position(startY,targetY,velocityY,t,duration));
            setRotation(PhotoMotion.position(startRotation,rotation,rotationVelocity,t,duration));
            float size=PhotoMotion.position(startScale,scale,0,t,duration);
            setScaleX(size);setScaleY(size);
        });
        flight.addListener(new AnimatorListenerAdapter() {
                    private boolean cancelled;
                    @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
                    @Override public void onAnimationEnd(Animator animation) {
                        flight=null;
                        if (!cancelled) listener.onSwipe(direction);
                    }
                });
        flight.start();
    }

    void reveal() {
        boolean entering = transitioning;
        cancelFlight();
        animate().setListener(null).cancel();
        cancelSprings();
        transitioning = false;
        badgeDirection = null;
        if (!entering || !ValueAnimator.areAnimatorsEnabled()) { reset(); return; }
        setRotation(0); setAlpha(1); setScaleX(.975f); setScaleY(.975f);
        setTranslationX("left".equals(outgoing) ? dp(16) : "right".equals(outgoing) ? -dp(16) : 0);
        setTranslationY("up".equals(outgoing) ? dp(16) : "down".equals(outgoing) ? -dp(16) : 0);
        springHome();
    }

    void revealInPlace() {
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
        spring(DynamicAnimation.SCALE_X, 1, 320, .62f, 1.15f);
        spring(DynamicAnimation.SCALE_Y, 1, 320, .62f, 1.15f);
        postDelayed(releaseRate, 500);
    }

    void adoptPreview() {
        // The preview is already on screen. Keep its live scale spring running.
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
        cancelSprings();
        spring(DynamicAnimation.TRANSLATION_X, 0,430,.86f,velocityX);
        spring(DynamicAnimation.TRANSLATION_Y, 0,430,.86f,velocityY);
        spring(DynamicAnimation.ROTATION, 0);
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
        boolean moving=tracking||transitioning;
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
        springs.add(animation);
        animation.start();
    }

    private void cancelSprings() {
        for (SpringAnimation animation : springs) animation.cancel();
        springs.clear();
    }

    private void cancelFlight() {
        if(flight!=null){flight.cancel();flight=null;}
    }

    private void reset() {
        setTranslationX(0); setTranslationY(0); setRotation(0); setAlpha(1);
        setScaleX(1); setScaleY(1);
    }

    private void releaseVelocity() { if (velocity != null) { velocity.recycle(); velocity = null; } }

    @Override protected void onDetachedFromWindow() {
        cancelFlight();
        removeCallbacks(releaseRate);
        setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
        animate().setListener(null).cancel();
        cancelSprings();
        releaseVelocity();
        super.onDetachedFromWindow();
    }
}
