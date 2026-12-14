package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;

final class ZoomPhotoView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF destination = new RectF();
    private final ZoomTransform transform = new ZoomTransform();
    private final GestureDetector gestures;
    private final ScaleGestureDetector scaling;
    private Bitmap bitmap;
    private ValueAnimator zoomAnimator;
    private Bundle pendingRestore;
    private ViewerTransition transition;

    ZoomPhotoView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setContentDescription("照片");
        scaling = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector detector) { cancelZoom(); return bitmap != null; }
            @Override public boolean onScale(ScaleGestureDetector detector) {
                transform.scaleTo(transform.zoom * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                changed();
                return true;
            }
        });
        scaling.setQuickScaleEnabled(false);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onScroll(MotionEvent first, MotionEvent current, float dx, float dy) {
                if (transform.zoom > 1 && !scaling.isInProgress()) { transform.pan(-dx, -dy); changed(); }
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent event) {
                animateZoom(transform.zoom > 1.1f ? 1 : 3, event.getX(), event.getY());
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent event) { return performClick(); }
        });
    }

    void setTransition(ViewerTransition value) { transition = value; }

    void setBitmap(Bitmap value) {
        bitmap = value;
        configure();
        changed();
    }

    private void configure() {
        if (bitmap != null && getWidth() > 0 && getHeight() > 0)
            transform.configure(getWidth(), getHeight(), bitmap.getWidth(), bitmap.getHeight());
        if (pendingRestore != null && bitmap != null && getWidth() > 0 && getHeight() > 0) {
            Bundle saved = pendingRestore; pendingRestore = null; restore(saved);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) { configure(); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null) return;
        destination.set(transform.x, transform.y, transform.x + transform.width(), transform.y + transform.height());
        if (transition != null) transition.draw(canvas, bitmap, destination, paint);
        else canvas.drawBitmap(bitmap, null, destination, paint);
    }

    // GestureDetector's confirmed tap calls performClick; zoom also has explicit accessibility actions.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) cancelZoom();
        if (transition != null && transition.touch(event, transform.zoom == 1)) return true;
        scaling.onTouchEvent(event);
        gestures.onTouchEvent(event);
        return true;
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    private void animateZoom(float target, float focusX, float focusY) {
        if (bitmap == null) return;
        cancelZoom();
        if (!ValueAnimator.areAnimatorsEnabled()) { transform.scaleTo(target, focusX, focusY); changed(); return; }
        zoomAnimator = ValueAnimator.ofFloat(transform.zoom, target);
        zoomAnimator.setDuration(340);
        zoomAnimator.setInterpolator(t -> Math.min(1, PlatterMotion.settle(t*.34f, .34f, 455, .9f)));
        zoomAnimator.addUpdateListener(animation -> {
            transform.scaleTo((float) animation.getAnimatedValue(), focusX, focusY);
            changed();
        });
        zoomAnimator.start();
    }

    private void changed() {
        setStateDescription(Math.round(transform.zoom * 100) + "%");
        invalidate();
    }

    Bundle snapshot() {
        Bundle state = new Bundle();
        state.putFloat("zoom", transform.zoom);
        state.putFloat("centerX", transform.centerX());
        state.putFloat("centerY", transform.centerY());
        return state;
    }

    void restore(Bundle state) {
        if (state == null) return;
        if (bitmap == null || getWidth() == 0 || getHeight() == 0) { pendingRestore = state; return; }
        transform.restore(state.getFloat("zoom", 1), state.getFloat("centerX", .5f), state.getFloat("centerY", .5f));
        changed();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(ImageView.class.getName());
        if (transform.zoom < ZoomTransform.MAX_ZOOM) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, "放大"));
        if (transform.zoom > 1) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, "缩小"));
    }

    @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            float target = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? transform.zoom * 2 : transform.zoom / 2;
            animateZoom(Math.max(1, Math.min(ZoomTransform.MAX_ZOOM, target)), getWidth() / 2f, getHeight() / 2f);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }

    void cancelZoom() { if (zoomAnimator != null) { zoomAnimator.cancel(); zoomAnimator = null; } }
    @Override protected void onDetachedFromWindow() { cancelZoom(); super.onDetachedFromWindow(); }
}
