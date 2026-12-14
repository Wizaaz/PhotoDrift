package com.wizaaa.photodrift;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** The two outer dots turn into the crossing strokes as the menu leaves its anchor. */
final class MenuGlyph extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    MenuGlyph(int ink) {
        paint.setColor(ink);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override protected boolean onLevelChange(int level) { invalidateSelf(); return true; }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        float p = getLevel()/10000f;
        int save = canvas.save();
        canvas.translate(b.exactCenterX(), b.exactCenterY());
        float unit = Math.min(b.width(), b.height()) / 24f;
        canvas.scale(unit, unit);
        float arm = 5.8f*p;
        float offset = 6.375f*(1-p);
        float r = 1.5f-.4f*p;
        paint.setStrokeWidth(2*r);
        canvas.drawCircle(0, 0, 1.5f*(1-p), paint);
        for (int side = -1; side <= 1; side+=2) {
            float x = offset*side;
            if (p == 0) canvas.drawCircle(x, 0, r, paint);
            else canvas.drawLine(x-arm, -side*arm, x+arm, side*arm, paint);
        }
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int value) { paint.setAlpha(value); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
