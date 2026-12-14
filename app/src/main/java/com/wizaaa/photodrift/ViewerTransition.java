package com.wizaaa.photodrift;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.animation.LinearInterpolator;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedDispatcher;

import static com.wizaaa.photodrift.PlatterMotion.*;

/** Draw the real photo across the boundary between the two windows, with one owner at a time. */
final class ViewerTransition implements OnBackAnimationCallback {
    private final Activity activity;
    private final ZoomPhotoView photo;
    private final View toolbar;
    private final ViewerPreview source;
    private final float d;
    private final RectF origin = new RectF(), frame = new RectF(), clip = new RectF();
    private final Path path = new Path();
    private ValueAnimator clock;
    private VelocityTracker tracker;
    private float open = 1, x, y, pull, downX, downY, backStart;
    private boolean dragging, closing, systemBack;

    ViewerTransition(Activity activity, ZoomPhotoView photo, View toolbar, ViewerPreview source) {
        this.activity = activity;
        this.photo = photo;
        this.toolbar = toolbar;
        this.source = source;
        d = photo.getResources().getDisplayMetrics().density;
        activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, this);
        photo.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                photo.getViewTreeObserver().removeOnPreDrawListener(this);
                if (closing || !source.locate(photo, origin)) return true;
                if (!ValueAnimator.areAnimatorsEnabled()) return true;
                source.showSource(false);
                open = 0;
                update();
                settle(false, 0, 0);
                return true;
            }
        });
    }

    private void update() {
        float controls = ease((open-.42f)/.58f) * (1-ease(pull/.36f));
        source.foldActions(ease(open * (1 - pull) / .72f));
        toolbar.setAlpha(controls);
        toolbar.setTranslationY(-16*d*(1-controls));
        photo.invalidate();
    }

    void draw(Canvas canvas, Bitmap bitmap, RectF full, Paint paint) {
        float shade = open*(1-.92f*pull);
        canvas.drawColor(Color.argb(Math.round(255*shade), 0, 0, 0));
        if (open == 1 && pull == 0 && x == 0 && y == 0) {
            canvas.drawBitmap(bitmap, null, full, paint);
            return;
        }
        float cx = mix(origin.centerX(), full.centerX(), open)+x;
        float cy = mix(origin.centerY(), full.centerY(), open)+y;
        float w = DetailMotion.size(origin.width(), full.width(), open, pull);
        float h = DetailMotion.size(origin.height(), full.height(), open, pull);
        frame.set(cx-w/2, cy-h/2, cx+w/2, cy+h/2);
        // When leaving a zoomed image, shrink the visible window and its crop together.
        clip.set(frame);
        if (full.width() > photo.getWidth()+1 || full.height() > photo.getHeight()+1) {
            clip.intersect(mix(origin.left,0,open), mix(origin.top,0,open),
                    mix(origin.right,photo.getWidth(),open), mix(origin.bottom,photo.getHeight(),open));
        }
        ContinuousCorner.set(path, clip, ContinuousCorner.photoRadius(clip.width(), clip.height(), d)*(1-open*(1-pull)));
        int save = canvas.save();
        canvas.clipPath(path);
        if (bitmap.hasAlpha()) canvas.drawColor((source.surface & 0xffffff) | (Math.round(255*(1-shade)) << 24));
        canvas.drawBitmap(bitmap, null, frame, paint);
        canvas.restoreToCount(save);
    }

    // Observe the same untransformed pointer stream as the zoom detectors. A second
    // pointer cancels dismissal for the entire gesture, even after one finger lifts.
    boolean touch(MotionEvent e, boolean fitted) {
        if (closing || systemBack) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                stopTracking();
                if (fitted && !origin.isEmpty()) {
                    tracker = VelocityTracker.obtain();
                    downX = e.getX();
                    downY = e.getY();
                    tracker.addMovement(e);
                }
            }
            case MotionEvent.ACTION_MOVE -> {
                if (tracker == null || !fitted) return false;
                tracker.addMovement(e);
                float dx = e.getX()-downX, dy = e.getY()-downY;
                if (!dragging) {
                    int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
                    if (Math.max(Math.abs(dx), Math.abs(dy)) <= slop) return false;
                    if (dy <= Math.abs(dx)) { stopTracking(); return false; }
                    stopClock();
                    dragging = true;
                    if (ValueAnimator.areAnimatorsEnabled()) {
                        photo.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH);
                    }
                    downX += dx * slop/dy - x;
                    downY += slop - y;
                }
                x = e.getX()-downX;
                y = Math.max(0, e.getY()-downY);
                pull = DetailMotion.pull(y, photo.getHeight());
                if (ValueAnimator.areAnimatorsEnabled()) update();
            }
            case MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                if (dragging) {
                    tracker.addMovement(e);
                    tracker.computeCurrentVelocity(1000, ViewConfiguration.get(activity).getScaledMaximumFlingVelocity());
                    boolean released = e.getActionMasked() == MotionEvent.ACTION_UP;
                    float vy = released ? tracker.getYVelocity() : 0;
                    settle(released && DetailMotion.dismiss(y, vy, photo.getHeight(), d),
                            released ? tracker.getXVelocity() : 0, vy);
                }
                stopTracking();
            }
        }
        return false;
    }

    private void settle(boolean dismiss, float vx, float vy) {
        stopClock();
        closing = dismiss;
        if (!ValueAnimator.areAnimatorsEnabled() || origin.isEmpty()) {
            if (dismiss) finish();
            else { open = 1; x = y = pull = 0; update(); }
            return;
        }
        float start = open, sx = x, sy = y, sp = pull;
        photo.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH);
        clock = ValueAnimator.ofFloat(0, .38f);
        clock.setDuration(380);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            float t = (float)a.getAnimatedValue();
            float p = Math.min(1, PlatterMotion.settle(t, .38f, 370, .86f));
            open = mix(start, dismiss ? 0 : 1, p);
            x = DetailMotion.travel(sx, vx, t);
            y = DetailMotion.travel(sy, vy, t);
            pull = dismiss ? sp : sp*(1-p);
            update();
        });
        clock.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                clock = null;
                photo.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
                if (dismiss) finish();
            }
        });
        clock.start();
    }

    private void stopClock() {
        if (clock == null) return;
        clock.removeAllListeners();
        clock.cancel();
        clock = null;
        photo.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
    }

    private void stopTracking() {
        dragging = false;
        if (tracker != null) { tracker.recycle(); tracker = null; }
    }

    @Override public void onBackStarted(BackEvent event) {
        if (closing || origin.isEmpty() || !ValueAnimator.areAnimatorsEnabled()) return;
        stopClock();
        stopTracking();
        photo.cancelZoom();
        systemBack = true;
        backStart = open;
    }

    @Override public void onBackProgressed(BackEvent event) {
        if (!systemBack) return;
        open = backStart*(1-.84f*event.getProgress());
        update();
    }

    @Override public void onBackCancelled() {
        if (!systemBack) return;
        systemBack = false;
        settle(false, 0, 0);
    }

    @Override public void onBackInvoked() {
        if (closing) return;
        systemBack = false;
        stopTracking();
        photo.cancelZoom();
        settle(true, 0, 0);
    }

    private void finish() {
        source.showSource(true);
        activity.finish();
    }

    void destroy() {
        stopTracking();
        stopClock();
        source.showSource(true);
        activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(this);
    }
}
