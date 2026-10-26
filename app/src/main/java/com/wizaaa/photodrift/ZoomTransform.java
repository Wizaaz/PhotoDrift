package com.wizaaa.photodrift;

/** Image geometry in view pixels. Independent of Android for focused regression tests. */
final class ZoomTransform {
    static final float MAX_ZOOM = 8f;
    float viewWidth, viewHeight, imageWidth, imageHeight;
    float fit = 1, zoom = 1, x, y;

    void configure(float vw, float vh, float iw, float ih) {
        float cx = centerX(), cy = centerY();
        viewWidth = vw; viewHeight = vh; imageWidth = iw; imageHeight = ih;
        if (vw <= 0 || vh <= 0 || iw <= 0 || ih <= 0) return;
        fit = Math.min(vw / iw, vh / ih);
        restore(zoom, cx, cy);
    }

    void scaleTo(float requested, float focusX, float focusY) {
        float next = Math.max(1, Math.min(MAX_ZOOM, requested));
        float ratio = next / zoom;
        x = focusX - (focusX - x) * ratio;
        y = focusY - (focusY - y) * ratio;
        zoom = next;
        constrain();
    }

    void pan(float dx, float dy) { x += dx; y += dy; constrain(); }
    float width() { return imageWidth * fit * zoom; }
    float height() { return imageHeight * fit * zoom; }
    float centerX() { return width() > 0 ? (viewWidth / 2 - x) / width() : .5f; }
    float centerY() { return height() > 0 ? (viewHeight / 2 - y) / height() : .5f; }

    void restore(float scale, float centerX, float centerY) {
        zoom = Math.max(1, Math.min(MAX_ZOOM, scale));
        x = viewWidth / 2 - centerX * width();
        y = viewHeight / 2 - centerY * height();
        constrain();
    }

    private void constrain() {
        x = width() <= viewWidth ? (viewWidth - width()) / 2 : Math.max(viewWidth - width(), Math.min(0, x));
        y = height() <= viewHeight ? (viewHeight - height()) / 2 : Math.max(viewHeight - height(), Math.min(0, y));
    }
}
