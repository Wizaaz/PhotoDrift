package com.wizaaa.photodrift;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import java.util.function.Supplier;

/** Empty photo space shares the foreground card's vertical gesture, without stealing child taps. */
final class PhotoStage extends FrameLayout {
    private Supplier<SwipeCard> foreground;
    private SwipeCard gestureCard;

    PhotoStage(Context context) { super(context); }
    void setForegroundCard(Supplier<SwipeCard> foreground) { this.foreground=foreground; }

    @SuppressLint("ClickableViewAccessibility") // Blank space has no click action; accessible navigation buttons remain available.
    @Override public boolean onTouchEvent(MotionEvent event) {
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN)gestureCard=foreground==null?null:foreground.get();
        if(gestureCard==null)return false;
        boolean handled=gestureCard.onStageTouchEvent(event);
        if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)gestureCard=null;
        return handled;
    }

    @Override protected void onDetachedFromWindow() { gestureCard=null;super.onDetachedFromWindow(); }
}
