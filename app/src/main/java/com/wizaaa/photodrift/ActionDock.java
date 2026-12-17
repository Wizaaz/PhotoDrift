package com.wizaaa.photodrift;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.LinearLayout;

/** Actions specific to collections and photo access. */
final class ActionDock extends LinearLayout {
    static final int PADDING_DP = 4;
    static final int EDGE_MARGIN_DP = 21;
    static final int MAX_WIDTH_DP = 360;
    static final int HEIGHT_DP = 62;

    ActionDock(Context context) {
        super(context);
        int inset = Math.round(PADDING_DP * getResources().getDisplayMetrics().density);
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
