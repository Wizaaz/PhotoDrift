package com.wizaaa.photodrift;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** A row of film perforations showing how much of the current library has been reviewed. */
final class ReviewProgressStrip extends View {
    private static final int MARK_COUNT = 12;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int ink;
    private final int accent;
    private float fraction;

    ReviewProgressStrip(Context context) {
        super(context);
        ink = context.getColor(R.color.ink);
        accent = AppAppearance.accent(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(GONE);
    }

    void setProgress(int reviewed, int total) {
        setVisibility(total > 0 ? VISIBLE : GONE);
        float next = total > 0 ? Math.max(0f, Math.min(1f, reviewed / (float) total)) : 0f;
        if (next == fraction) return;
        fraction = next;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float pitch = getWidth() / (float) MARK_COUNT;
        float height = getHeight();
        float markWidth = pitch * .65f;
        for (int mark = 0; mark < MARK_COUNT; mark++) {
            float left = mark * pitch;
            paint.setColor(ink);
            paint.setAlpha(42);
            canvas.drawRoundRect(left, 0, left + markWidth, height, height / 3, height / 3, paint);
            float fill = Math.max(0f, Math.min(1f, fraction * MARK_COUNT - mark));
            if (fill <= 0) continue;
            int save = canvas.save();
            canvas.clipRect(left, 0, left + markWidth * fill, height);
            paint.setColor(accent);
            canvas.drawRoundRect(left, 0, left + markWidth, height, height / 3, height / 3, paint);
            canvas.restoreToCount(save);
        }
    }
}
