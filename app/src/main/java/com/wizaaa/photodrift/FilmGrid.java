package com.wizaaa.photodrift;

/** The same lattice drives rendering, touch targets and the bounded thumbnail window. */
final class FilmGrid {
    final int columns, count;
    final float pitch, side, left, top, bottom, maxScroll;
    private final float height;

    FilmGrid(int count, int width, int height, float density) {
        this.count = count;
        this.height = height;
        float gap = 5 * density;
        columns = Math.min(9, Math.max(3, Math.round(width / (96 * density))));
        // The outer columns continue past the glass. Never mask a band of rows.
        float bleed = 9 * density;
        pitch = (width + 2 * bleed + gap) / columns;
        side = Math.max(1, pitch - gap);
        left = -bleed + Math.max(0, columns - count) * pitch / 2;
        float content = ((count + columns - 1) / columns) * pitch - gap;
        // Give the first and last rows enough travel to clear the floating labels.
        top = Math.max(Math.max(0, .22f * height - side / 2), (height - content) / 2);
        bottom = height - top;
        maxScroll = Math.max(0, content - (bottom - top));
    }

    float scroll(float value) { return Math.max(0, Math.min(value, maxScroll)); }
    float x(int i) { return left + i % columns * pitch + side / 2; }
    float y(int i, float offset) { return top + i / columns * pitch + side / 2 - offset; }
    float focus(int i) { return scroll(y(i, 0) - height / 2); }

    int hit(float x, float y, float offset) {
        float u = x - left, v = y - top + offset;
        if (u < 0 || u >= columns * pitch || v < 0 || y < 0 || y >= height) return -1;
        int i = (int) (v / pitch) * columns + (int) (u / pitch);
        return i < count ? i : -1;
    }

    int first(float offset) {
        return Math.max(0, (int) ((offset - top) / pitch) - 1) * columns;
    }
    int end(float offset) {
        return Math.min(count, ((int) Math.ceil((height - top + offset) / pitch) + 1) * columns);
    }

    static float level(float start, float fromSpan, float span) {
        float change = (float) (Math.log(Math.max(1, fromSpan) / Math.max(1, span)) / Math.log(2));
        return Math.max(0, Math.min(2, start + change));
    }

    // Recover actual finger separation inside an octave. A linear change of span
    // now produces linear travel, even across the strip -> wall junction.
    static float travel(float phase) {
        return (float) (2 - 2 * Math.pow(.5, phase));
    }
}
