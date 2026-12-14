package com.wizaaa.photodrift;

import android.graphics.Bitmap;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;
import java.lang.ref.WeakReference;

/** A one-shot handoff on the main thread. Neither the bitmap nor its activity is retained. */
final class ViewerPreview {
    private static ViewerPreview pending;
    private final Uri uri;
    private final WeakReference<Bitmap> bitmap;
    private final WeakReference<View> card, peek, dock;
    final int surface;

    private ViewerPreview(Uri uri, Bitmap value, View card, View peek, int surface, View dock) {
        this.uri = uri;
        this.bitmap = new WeakReference<>(value);
        this.card = new WeakReference<>(card);
        this.peek = new WeakReference<>(peek);
        this.surface = surface;
        this.dock = new WeakReference<>(dock);
    }

    static void offer(Uri uri, Bitmap value, View card, View peek, int surface, View dock) {
        pending = new ViewerPreview(uri, value, card, peek, surface, dock);
    }

    static ViewerPreview take(Uri uri) {
        ViewerPreview result = pending;
        pending = null;
        return result != null && result.uri.equals(uri) && result.image() != null ? result : null;
    }

    Bitmap image() {
        Bitmap value = bitmap.get();
        return value != null && !value.isRecycled() ? value : null;
    }

    boolean locate(View viewer, RectF rect) {
        View source = card.get();
        if (source == null || !source.isAttachedToWindow() || !source.isLaidOut()) return false;
        int[] xy = new int[2];
        source.getLocationOnScreen(xy);
        rect.set(xy[0], xy[1], xy[0]+source.getWidth()*source.getScaleX(), xy[1]+source.getHeight()*source.getScaleY());
        viewer.getLocationOnScreen(xy);
        rect.offset(-xy[0], -xy[1]);
        return !rect.isEmpty();
    }

    void foldActions(float progress) {
        View actions = dock.get();
        if (actions == null) return;
        actions.setTransitionAlpha(1 - progress);
        actions.setScaleX(1 - .28f * progress);
        actions.setScaleY(1 - .28f * progress);
        actions.setTranslationY(12 * actions.getResources().getDisplayMetrics().density * progress);
    }

    void showSource(boolean visible) {
        if (visible) foldActions(0);
        View front = card.get(), back = peek.get();
        if (front != null) front.setTransitionAlpha(visible ? 1 : 0);
        if (back != null) back.setTransitionAlpha(visible ? 1 : 0);
    }
}
