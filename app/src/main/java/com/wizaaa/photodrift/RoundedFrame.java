package com.wizaaa.photodrift;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Path;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

/** Clips the complete surface and its children together, including while transformed. */
class RoundedFrame extends FrameLayout {
    private final Path clip = new Path();
    private final float radius;
    private final float density;

    RoundedFrame(Context context) { this(context, ContinuousCorner.XL); }

    RoundedFrame(Context context, float radiusDp) {
        this(context, radiusDp, true);
    }

    RoundedFrame(Context context, float radiusDp, boolean castShadow) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        radius = radiusDp;
        setWillNotDraw(false);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                if (view.getWidth() == 0 || view.getHeight() == 0) outline.setEmpty();
                else outline.setPath(clip);
                // Z still orders the deck. Keep its clipping path without a projected HWUI shadow.
                if (!castShadow) outline.setAlpha(0);
            }
        });
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float r = radius == ContinuousCorner.PHOTO_RADIUS_DP
                ? ContinuousCorner.photoRadius(w, h, density) : radius*density;
        ContinuousCorner.set(clip, new android.graphics.RectF(0,0,w,h), r);
        invalidateOutline();
    }

    @Override public void draw(Canvas canvas) {
        if (canvas.isHardwareAccelerated()) {
            super.draw(canvas);
            return;
        }
        int save = canvas.save();
        canvas.clipPath(clip);
        super.draw(canvas);
        canvas.restoreToCount(save);
    }
}
