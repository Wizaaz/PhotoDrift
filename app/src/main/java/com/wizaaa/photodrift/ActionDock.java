package com.wizaaa.photodrift;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.LinearLayout;

/** Native actions for collections and for review until Flutter's first frame. */
final class ActionDock extends LinearLayout {
    static final int PADDING_DP = 4;
    static final int EDGE_MARGIN_DP = 21;
    static final int MAX_WIDTH_DP = 360;
    static final int REVIEW_WIDTH_DP = 320;
    static final int HEIGHT_DP = 62;
    final boolean review;

    ActionDock(Context context, boolean review) {
        super(context);
        this.review = review;
        int inset = review ? 0 : Math.round(PADDING_DP * getResources().getDisplayMetrics().density);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setPadding(inset, inset, inset, inset);
        setClipChildren(false);
        setClipToPadding(false);
        setMotionEventSplittingEnabled(false);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        return isEnabled() && super.dispatchTouchEvent(event);
    }

    void feedback(String direction, float progress) {
        for (int i = 0; i < getChildCount(); i++) {
            PhotoActionButton button = (PhotoActionButton) getChildAt(i);
            boolean active = !direction.isEmpty() && button.direction.equals(direction) && button.isEnabled();
            button.feedback(active ? progress : 0);
        }
    }
}
