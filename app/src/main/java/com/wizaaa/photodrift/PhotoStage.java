package com.wizaaa.photodrift;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import java.util.function.Supplier;

/** Empty photo space shares the foreground card's swipes, without stealing child taps. */
final class PhotoStage extends FrameLayout {
    private Supplier<SwipeCard> foreground, incoming;
    private Runnable handoff;
    private SwipeCard gestureCard;
    private MotionEvent pickup;
    private final int slop;

    PhotoStage(Context context) {
        super(context);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    void setCards(Supplier<SwipeCard> front, Supplier<SwipeCard> next, Runnable promote) {
        foreground = front;
        incoming = next;
        handoff = promote;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            clearGesture();
            if (foreground != null && foreground.get().isTransitioning()) return true;
        }
        return super.onInterceptTouchEvent(event);
    }

    @SuppressLint("ClickableViewAccessibility") // Blank space accepts swipes only.
    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && foreground != null) {
            gestureCard = foreground.get();
            if (gestureCard.isTransitioning()) {
                // Remember exactly which card was arriving. Never replay a tap or a
                // stale swipe after a failed save, a cancellation, or a mode change.
                gestureCard = incoming.get();
                pickup = MotionEvent.obtain(event);
                return true;
            }
        }
        if (pickup != null) {
            if (action == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(event.getRawX() - pickup.getRawX(), event.getRawY() - pickup.getRawY()) <= slop)
                    return true;
                if (foreground.get() != gestureCard) handoff.run();
                if (foreground.get() != gestureCard || !gestureCard.isEnabled()) return true;
                gestureCard.onStageTouchEvent(pickup);
                pickup.recycle();
                pickup = null;
            } else {
                clearGesture();
                return true;
            }
        }
        if (gestureCard == null) return false;
        boolean handled = gestureCard.onStageTouchEvent(event);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) clearGesture();
        return handled;
    }

    private void clearGesture() {
        if (pickup != null) pickup.recycle();
        pickup = null;
        gestureCard = null;
    }

    @Override protected void onDetachedFromWindow() { clearGesture(); super.onDetachedFromWindow(); }
}
