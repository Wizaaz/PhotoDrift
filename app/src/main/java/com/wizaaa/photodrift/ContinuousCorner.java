package com.wizaaa.photodrift;

import android.graphics.Path;
import android.graphics.RectF;

/** Native counterpart to Prism AppCorner and AppShape. Values are in dp. */
final class ContinuousCorner {
    static final int MEDIUM = 16;
    static final int LARGE = 20;
    static final int XL = 24;
    static final int CARD = 28;
    static final int SHEET = 34;
    static final int FULL = 1000;
    // Preserve the broad shoulders of the full-size photo, including the handoff snapshot.
    static final int PHOTO_RADIUS_DP = 44;

    private ContinuousCorner() {}

    // On very narrow crops, preserve straight edges instead of turning the photo into a pill.
    static float photoRadius(float width, float height, float density) {
        return Math.min(PHOTO_RADIUS_DP*density, Math.min(width, height)*.23f);
    }

    static void set(Path path, RectF rect, float requestedRadius) {
        path.rewind();
        if (rect.isEmpty()) return;
        float half = Math.min(rect.width(), rect.height()) / 2f;
        float r = Math.max(0, Math.min(requestedRadius, half));
        if (r == 0 || r == half) {
            path.addRoundRect(rect, r, r, Path.Direction.CW);
            return;
        }
        // Two mirrored cubics per corner. The diagonal stays at the same inset as
        // a circle of radius r, while the shoulder meets the straight edge flat.
        float span = Math.min(1.5f * r, half);
        float diagonal = .29289322f * r;
        float handle = Math.min(.88f * r, span * .8f);
        float l = rect.left, t = rect.top, b = rect.bottom, x = rect.right;
        path.moveTo(l + span, t);
        path.lineTo(x - span, t);
        path.cubicTo(x-handle, t, x-2*diagonal, t, x-diagonal, t+diagonal);
        path.cubicTo(x, t+2*diagonal, x, t+handle, x, t+span);
        path.lineTo(x, b-span);
        path.cubicTo(x, b-handle, x, b-2*diagonal, x-diagonal, b-diagonal);
        path.cubicTo(x-2*diagonal, b, x-handle, b, x-span, b);
        path.lineTo(l+span, b);
        path.cubicTo(l+handle, b, l+2*diagonal, b, l+diagonal, b-diagonal);
        path.cubicTo(l, b-2*diagonal, l, b-handle, l, b-span);
        path.lineTo(l, t+span);
        path.cubicTo(l, t+handle, l, t+2*diagonal, l+diagonal, t+diagonal);
        path.cubicTo(l+2*diagonal, t, l+handle, t, l+span, t);
        path.close();
    }
}
