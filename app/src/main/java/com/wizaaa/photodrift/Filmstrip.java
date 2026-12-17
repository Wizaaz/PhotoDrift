package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.CancellationSignal;
import android.util.LruCache;
import android.util.Size;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.LinearInterpolator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static com.wizaaa.photodrift.PlatterMotion.*;

/** Pinch between a single photo and a filmstrip and a virtualized photo wall. */
final class Filmstrip extends View {
    private final float d = getResources().getDisplayMetrics().density;
    private final int ink, muted, background, accent, slop;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF(), crop = new RectF(), full = new RectF();
    private final int[] location = new int[2];
    private final SimpleDateFormat date = new SimpleDateFormat("yyyy年M月d日", Locale.CHINA);
    private final List<Photo> items = new ArrayList<>();
    private final HashSet<Long> requested = new HashSet<>();
    private final LruCache<Integer, RadialGradient> lights = new LruCache<>(16);
    private LruCache<Long, int[]> palettes;
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint haze = new Paint(Paint.DITHER_FLAG);
    private final Paint textLight = new Paint(Paint.DITHER_FLAG);
    private final FilmPinch gesture = new FilmPinch();
    private final boolean dark;
    private float gripX, gripY, driftX, driftY, pinchPosition, releaseSpeed, priorX, priorY;
    private ValueAnimator zoomMotion;
    private int zoomTarget;
    private final LruCache<Long, Bitmap> small = new LruCache<>(8 * 1024 * 1024) {
        @Override protected int sizeOf(Long id, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private LruCache<Long, Bitmap> cache;
    private Executor loader;
    private Consumer<Photo> choose;
    private CancellationSignal request;
    private SwipeCard front, back;
    private Bitmap source;
    private int original, centered;
    private float open, position, downX, startPosition;
    private FilmGrid grid;
    private float wall, scroll, startScroll, startLevel, downY;
    private boolean zooming, dragging, ruler, choosing, closing;
    private VelocityTracker velocity;
    private ValueAnimator motion;
    private String label, number;

    Filmstrip(Context context) {
        super(context);
        ink = context.getColor(R.color.ink);
        muted = context.getColor(R.color.secondary_ink);
        accent = AppAppearance.accent(context);
        background = context.getColor(R.color.canvas);
        dark = Color.luminance(background) < .5f;
        int tint = dark ? 0 : 0xffffff;
        haze.setShader(new RadialGradient(0, 0, 1,
                new int[]{tint, tint, tint | 0x47000000, tint | 0xa1000000, tint | 0xc2000000},
                new float[]{0, .24f, .5f, .83f, 1}, Shader.TileMode.CLAMP));
        textLight.setShader(new RadialGradient(0, 0, 1,
                new int[]{tint | 0xb3000000, tint | 0x84000000, tint},
                new float[]{0, .36f, 1}, Shader.TileMode.CLAMP));
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setVisibility(INVISIBLE);
    }

    boolean active() { return getVisibility() == VISIBLE; }
    boolean waitingFor(Photo photo) { return active() && choosing && items.get(centered) == photo; }

    void start(MotionEvent event, List<Photo> photos, int index, SwipeCard card, SwipeCard preview,
               Bitmap bitmap, LruCache<Long, Bitmap> cached, LruCache<Long, int[]> colors,
               Executor executor, Consumer<Photo> selected) {
        items.addAll(photos);
        original = index;
        centered = -1;
        source = bitmap;
        cache = cached;
        palettes = colors;
        loader = executor;
        choose = selected;
        front = card;
        back = preview;
        grid = new FilmGrid(items.size(), getWidth(), getHeight(), d);
        scroll = grid.focus(index);
        open = wall = startLevel = 0;
        setVisibility(VISIBLE);
        locate();
        front.setTransitionAlpha(0);
        back.setTransitionAlpha(0);
        move(index);
        pinch(event);
    }

    private void locate() {
        getLocationOnScreen(location);
        int x = location[0], y = location[1];
        front.getLocationOnScreen(location);
        full.set(location[0] - x, location[1] - y, location[0] - x + front.getWidth(),
                location[1] - y + front.getHeight());
        getLocationOnScreen(location);
    }

    private float tileWidth() {
        return Math.min(205 * d, Math.min(getWidth() * .49f, getHeight() * .37f));
    }
    private float pitch() { return tileWidth() + 11 * d; }
    private int visibleRadius() { return (int) Math.ceil(getWidth() / (2 * pitch())) + 1; }
    private float midY() { return getHeight() * .49f; }
    private float railY() { return getHeight() - Math.min(124 * d, getHeight() * .215f); }
    private int clamp(int i) { return Math.max(0, Math.min(items.size() - 1, i)); }

    private static float span(MotionEvent event) {
        return Math.max(1, (float) Math.hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1)));
    }

    private void level(float value) {
        open = Math.min(1, value);
        wall = Math.max(0, value - 1);
        invalidate();
    }

    private void scrollToRow(float offset) {
        if (grid.maxScroll == 0) return;
        scroll = grid.scroll(offset);
        int index = grid.hit(getWidth() * .5f, getHeight() * .5f, scroll);
        move(index < 0 ? items.size() - 1 : index);
    }

    private void pinch(MotionEvent event) {
        stop();
        stopZoom();
        priorX = driftX;
        priorY = driftY;
        recycleVelocity();
        zooming = true;
        dragging = false;
        startLevel = open + wall;
        releaseSpeed = 0;
        gesture.begin(startLevel, span(event), event.getEventTime());
        gripX = (event.getRawX(0) + event.getRawX(1)) * .5f - location[0];
        gripY = (event.getRawY(0) + event.getRawY(1)) * .5f - location[1];
        if (wall >= .999f) {
            int hit = grid.hit(gripX, gripY, scroll);
            if (hit >= 0) move(hit);
        } else if (wall == 0) {
            scroll = grid.focus(centered);
        }
        pinchPosition = position;
        setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_HIGH);
    }

    private void followPinch(MotionEvent event) {
        float value = gesture.update(span(event), event.getEventTime());
        float x = (event.getRawX(0) + event.getRawX(1)) * .5f - location[0];
        float y = (event.getRawY(0) + event.getRawY(1)) * .5f - location[1];
        float travel = Math.min(1, Math.abs(value - startLevel));
        // Keep the grabbed photo under the gesture as the contact point moves.
        // Release that offset gently before reaching the regular grid.
        float follow = Math.min(1, Math.min(value, 2 - value) * 2);
        driftX = Math.max(-54*d, Math.min(54*d, (x - gripX) * .8f)) * follow + priorX * (1 - travel);
        driftY = Math.max(-72*d, Math.min(72*d, (y - gripY) * .8f)) * follow + priorY * (1 - travel);
        position = mix(pinchPosition, centered, travel);
        level(Math.max(startLevel > 0 && centered != original ? .21f : 0, value));
    }

    // The activity routes the entire pointer stream here after cancelling the card gesture.
    void touch(MotionEvent event) {
        if (choosing || closing) return;
        float x = event.getRawX() - location[0], y = event.getRawY() - location[1];
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = x;
                downY = y;
                stop();
                startPosition = position;
                startScroll = scroll;
                ruler = !gridMode() && Math.abs(y - railY()) < 23 * d;
                dragging = false;
                recycleVelocity();
                velocity = VelocityTracker.obtain();
                velocity.addMovement(event);
            }
            case MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.getPointerCount() == 2) pinch(event);
                else {
                    zooming = false;
                    settleOpen();
                }
            }
            case MotionEvent.ACTION_MOVE -> {
                if (zooming && event.getPointerCount() == 2) {
                    followPinch(event);
                } else if (velocity != null) {
                    velocity.addMovement(event);
                    dragging |= Math.hypot(x - downX, y - downY) > slop;
                    if (!dragging) return;
                    if (gridMode()) scrollToRow(startScroll + downY - y);
                    else move(startPosition + (downX - x) / (ruler ? 12 * d : pitch()));
                }
            }
            case MotionEvent.ACTION_POINTER_UP -> {
                if (!zooming || event.getPointerCount() != 2) return;
                zooming = false;
                releaseSpeed = gesture.velocity(event.getEventTime());
                int target = FilmPinch.target(startLevel, open + wall, releaseSpeed);
                if (target > 0) settleZoom(target, null);
                else if (startLevel == 0) dismiss();
                else select(centered);
            }
            case MotionEvent.ACTION_UP -> {
                if (velocity == null) return;
                velocity.addMovement(event);
                velocity.computeCurrentVelocity(1000);
                float vx = velocity.getXVelocity(), vy = velocity.getYVelocity();
                recycleVelocity();
                if (gridMode()) {
                    if (dragging) {
                        float from = scroll, to = grid.scroll(scroll - vy * .16f);
                        animateTo(310, t -> scrollToRow(mix(from, to, 1 - (1-t)*(1-t))), null);
                    } else {
                        int index = grid.hit(x, y, scroll);
                        if (index >= 0) {
                            move(index);
                            select(index);
                        } else settleOpen();
                    }
                } else if (dragging) {
                    float fling = Math.max(-4, Math.min(4, -vx * .14f / pitch()));
                    snap(clamp(Math.round(position + fling)), null);
                } else if (ruler) {
                    snap(clamp(Math.round(position + (x - getWidth() / 2f) / (12 * d))), null);
                } else {
                    int column = Math.round((x - getWidth() / 2f) / pitch());
                    int row = Math.round((y - midY()) / (tileWidth() * 1.28f + 11 * d));
                    int index = Math.round(position) + column + row * grid.columns;
                    if (index < 0 || index >= items.size()) dismiss();
                    else if (row == 0) select(index);
                    else snap(index, null);
                }
            }
            case MotionEvent.ACTION_CANCEL -> dismiss();
        }
    }

    private void move(float next) {
        position = Math.max(0, Math.min(items.size() - 1, next));
        int index = Math.round(position);
        if (index != centered) {
            if (centered >= 0 && dragging && velocity != null)
                performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK);
            centered = index;
            Photo photo = items.get(index);
            label = photo.takenAt > 0 ? date.format(new Date(photo.takenAt)) : "未知日期";
            number = (index + 1) + "  /  " + items.size();
            setContentDescription(label + "，" + number);
            if (wall == 0) scroll = grid.focus(centered);
            requested.clear();
            loadNearby();
        }
        invalidate();
    }

    private Bitmap image(int index) {
        if (index == original) return source;
        long id = items.get(index).id;
        Bitmap b = cache.get(id);
        return b != null ? b : small.get(id);
    }

    // One outstanding small decode. Re-evaluate the visible window after every result,
    // so scrubbing through thousands of items cannot build an obsolete work queue.
    private int firstVisible() { return Math.min(grid.first(scroll), Math.max(0, centered - visibleRadius())); }
    private int lastVisible() { return Math.max(grid.end(scroll), Math.min(items.size(), centered + visibleRadius() + 1)); }

    private void loadNearby() {
        if (request != null || !active()) return;
        int first = firstVisible(), end = lastVisible();
        int range = Math.max(centered - first, end - centered - 1);
        for (int n = 0; n <= range * 2; n++) {
            int i = centered + (n % 2 == 1 ? 1 : -1) * ((n + 1) / 2);
            if (i < first || i >= end || image(i) != null) continue;
            Photo photo = items.get(i);
            if (!requested.add(photo.id)) continue;
            CancellationSignal signal = new CancellationSignal();
            request = signal;
            // Leave room for the larger strip previews in the same bounded cache.
            int budget = (int) Math.sqrt(5 * 1024 * 1024 / (4f * (end - first)));
            int size = Math.abs(i - centered) <= 1 && wall < .5f
                    ? Math.min(440, Math.round(tileWidth() * 1.25f))
                    : Math.min(budget, Math.min(224, Math.round(grid.side)));
            loader.execute(() -> {
                Bitmap result = null;
                try {
                    result = getContext().getContentResolver().loadThumbnail(photo.uri(), new Size(size, size), signal);
                } catch (Exception ignored) { /* Full preview may still be available on selection. */ }
                Bitmap loaded = result;
                int[] colors = result == null ? null : PhotoPalette.sample(result);
                post(() -> {
                    if (request != signal) return;
                    request = null;
                    if (loaded != null) small.put(photo.id, loaded);
                    if (colors != null && palettes.get(photo.id) == null) palettes.put(photo.id, colors);
                    invalidate();
                    loadNearby();
                });
            });
            break;
        }
    }

    private void select(int index) {
        choosing = true;
        snap(index, () -> {
            if (index == original) expand();
            else choose.accept(items.get(index));
        });
    }

    void selected(Bitmap bitmap) {
        source = bitmap;
        original = centered;
        expand();
    }

    void unavailable() {
        choosing = false;
        settleOpen();
    }

    void dismiss() {
        if (closing) return;
        choosing = false;
        closing = true;
        recycleVelocity();
        stopZoom();
        if (wall > 0) scroll = grid.focus(original);
        if (Math.abs(position - original) > 2 || wall > 0) move(original);
        snap(original, this::expand);
    }

    private void expand() {
        closing = true;
        locate();
        settleZoom(0, this::finish);
    }

    private boolean gridMode() { return zoomMotion == null ? wall >= .5f : zoomTarget == 2; }

    private void settleOpen() { settleZoom(wall >= .5f ? 2 : 1, null); }

    private void stopZoom() {
        if (zoomMotion != null) zoomMotion.cancel();
        zoomMotion = null;
    }

    // Let a new pan start immediately, even while a pinch finishes settling.
    private void settleZoom(int target, Runnable end) {
        stopZoom();
        zoomTarget = target;
        float from = open + wall, dx = driftX, dy = driftY, oldPosition = position;
        float speed = releaseSpeed;
        releaseSpeed = 0;
        float distance = Math.abs(target - from);
        if (!ValueAnimator.areAnimatorsEnabled() ||
                (distance < .001f && dx == 0 && dy == 0 && position == centered)) {
            driftX = driftY = 0;
            position = centered;
            level(target);
            setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
            if (end != null) end.run();
            return;
        }
        int duration = Math.round(115 + distance * 175);
        zoomMotion = ValueAnimator.ofFloat(0, 1);
        zoomMotion.setDuration(duration);
        zoomMotion.setInterpolator(new LinearInterpolator());
        zoomMotion.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            driftX = dx * (1 - ease(t));
            driftY = dy * (1 - ease(t));
            if (!dragging && motion == null) position = mix(oldPosition, centered, ease(t));
            level(FilmPinch.settle(from, target, speed, t, duration));
            if (t == 1 && a == zoomMotion) {
                zoomMotion = null;
                setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
                if (end != null) end.run();
            }
        });
        zoomMotion.start();
    }

    private void snap(int target, Runnable end) {
        float from = position;
        int duration = Math.abs(target - from) < .001f ? 0 : Math.min(340, 160 + (int)(85 * Math.abs(target - from)));
        animateTo(duration, t -> move(mix(from, target, t)), end);
    }

    private interface Frame { void draw(float t); }

    private void animateTo(int ms, Frame frame, Runnable end) {
        stop();
        if (ms == 0 || !ValueAnimator.areAnimatorsEnabled()) {
            frame.draw(1);
            invalidate();
            if (end != null) end.run();
            return;
        }
        motion = ValueAnimator.ofFloat(0, 1);
        motion.setDuration(ms);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            frame.draw(ease(p));
            invalidate();
            if (p >= 1 && a == motion) {
                motion = null;
                if (end != null) end.run();
            }
        });
        motion.start();
    }

    private void stop() {
        if (motion != null) motion.cancel();
        motion = null;
    }

    private void recycleVelocity() {
        if (velocity != null) velocity.recycle();
        velocity = null;
    }

    void finish() {
        stop();
        stopZoom();
        recycleVelocity();
        if (request != null) request.cancel();
        request = null;
        if (front != null) front.setTransitionAlpha(1);
        if (back != null) back.setTransitionAlpha(1);
        front = back = null;
        source = null;
        choose = null;
        zooming = dragging = choosing = closing = false;
        driftX = driftY = releaseSpeed = 0;
        setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
        grid = null;
        small.evictAll();
        requested.clear();
        lights.evictAll();
        light.setShader(null);
        items.clear();
        setVisibility(INVISIBLE);
    }

    @Override protected void onDetachedFromWindow() { finish(); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas canvas) {
        if (!active() || items.isEmpty()) return;
        float appear = ease((open - .2f) / .8f);
        canvas.drawColor((background & 0xffffff) | (Math.round(255 * ease(open / .77f)) << 24));
        int left = (int) position;
        light(canvas, left, appear * (1 - (position - left)));
        if (left + 1 < items.size()) light(canvas, left + 1, appear * (position - left));
        float spread = FilmGrid.travel(wall);
        float shrink = FilmGrid.travel(open);
        // Adjacent rows travel with the source photo from the first pinch.
        // Even a panorama leaves enough room for the other thumbnails.
        float width = tileWidth(), height = width * 1.28f;
        float expansion = 1 - shrink;
        float extraX = Math.max(width * .35f, (full.width() - width) * .5f + width * .16f);
        float extraY = Math.max(height * .35f, (full.height() - height) * .5f + height * .16f);
        float stepX = mix(pitch(), grid.pitch, spread) + extraX * expansion;
        float stepY = mix(height + 11 * d, grid.pitch, spread) + extraY * expansion;
        float anchorX = mix(getWidth() * .5f, grid.x(centered), spread) + driftX;
        float anchorY = mix(midY(), grid.y(centered, scroll), spread) + driftY;

        // Rows share one continuous coordinate system. Neighbors that wrap at
        // the end of a row slide past the glass instead of changing rows on screen.
        int firstRow = (int) Math.floor(-anchorY / stepY);
        int lastRow = (int) Math.ceil((getHeight() - anchorY) / stepY);
        for (int row = firstRow; row <= lastRow; row++) {
            float middle = position + row * grid.columns;
            int first = Math.max(0, (int) Math.ceil(middle - anchorX / stepX - .5f));
            int last = Math.min(items.size() - 1, (int) Math.floor(middle + (getWidth() - anchorX) / stepX + .5f));
            for (int i = first; i <= last; i++) {
                if (i == centered) continue;
                float cx = anchorX + (i - middle) * stepX;
                float cy = anchorY + row * stepY;
                drawTile(canvas, i, appear, shrink, spread, cx, cy);
            }
        }
        drawTile(canvas, centered, appear, shrink, spread, anchorX + (centered - position) * stepX, anchorY);
        // A broad elliptical wash keeps real images visible right up to every
        // screen edge. Its maximum opacity is deliberately below one.
        int save = canvas.save();
        canvas.translate(getWidth() * .5f, midY());
        canvas.scale(getWidth() * mix(.72f, .92f, spread), getHeight() * .51f);
        haze.setAlpha(Math.round(255 * appear));
        canvas.drawRect(-1, -1, 1, 1, haze);
        canvas.restoreToCount(save);
        if (appear == 0) return;
        float x = getWidth() / 2f;
        float y = Math.min(102 * d, getHeight() * .16f);
        float countY = getHeight() - Math.min(76 * d, getHeight() * .125f);
        float ticks = appear * (1 - ease(wall / .27f));
        liftText(canvas, y - 8 * d, 170 * d, 54 * d, appear);
        liftText(canvas, countY - 5 * d, 125 * d, 43 * d, appear);
        if (ticks > 0) liftText(canvas, railY(), getWidth() * .64f, 50 * d, ticks);
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(21 * d);
        paint.setColor(ink);
        paint.setAlpha(Math.round(255 * appear));
        canvas.drawText(label, x, y, paint);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(13 * d);
        paint.setColor(muted);
        paint.setAlpha(Math.round(255 * appear));
        canvas.drawText(number, x, countY, paint);
        if (ticks == 0) return;
        for (int i = -20; i <= 20; i++) {
            int index = centered + i;
            if (index < 0 || index >= items.size()) continue;
            float offset = (index - position) * 12 * d;
            float weight = Math.max(0, 1 - Math.abs(index - position));
            float tickHeight = ((index % 5 == 0 ? 6 : 3) + weight * 6) * d;
            paint.setColor(weight > .5f ? accent : ink);
            paint.setAlpha(Math.round(ticks * (60 + 195 * weight)));
            paint.setStrokeWidth((1.5f + weight * 1.5f) * d);
            canvas.drawLine(x + offset, railY() - tickHeight, x + offset, railY() + tickHeight, paint);
        }
    }

    private void liftText(Canvas canvas, float y, float rx, float ry, float alpha) {
        int save = canvas.save();
        canvas.translate(getWidth() * .5f, y);
        canvas.scale(rx, ry);
        textLight.setAlpha(Math.round(255 * alpha));
        canvas.drawRect(-1, -1, 1, 1, textLight);
        canvas.restoreToCount(save);
    }

    private void light(Canvas canvas, int index, float weight) {
        if (weight <= 0) return;
        int[] colors = palettes.get(items.get(index).id);
        if (colors == null || colors.length == 0) return;
        int tint = colors[colors.length / 2];
        RadialGradient pool = lights.get(tint);
        if (pool == null) {
            pool = new RadialGradient(0, 0, 1, new int[]{tint, tint, tint & 0xffffff},
                    new float[]{0, .42f, 1}, Shader.TileMode.CLAMP);
            lights.put(tint, pool);
        }
        int save = canvas.save();
        canvas.translate(getWidth() / 2f, midY());
        canvas.scale(tileWidth() * 1.23f, tileWidth() * 1.18f);
        light.setShader(pool);
        light.setAlpha(Math.round((dark ? 73 : 52) * weight));
        canvas.drawRect(-1, -1, 1, 1, light);
        canvas.restoreToCount(save);
    }

    private void drawTile(Canvas canvas, int index, float appear, float shrink, float spread, float cx, float cy) {
        boolean center = index == centered;
        if (!center && appear == 0) return;
        float nx = (cx - getWidth() * .5f) / pitch();
        float ny = (cy - midY()) / (tileWidth() * 1.28f + 11 * d);
        float distance = Math.min(1, nx * nx + ny * ny);
        float depth = ease(distance) * (1 - spread);
        float tileScale = 1 - .092f * depth - .036f * spread * distance;
        if (!center) tileScale *= 1 + .30f * (1 - shrink);
        float width = mix(tileWidth(), grid.side, spread) * tileScale;
        float height = mix(tileWidth() * 1.28f, grid.side, spread) * tileScale;
        rect.set(cx - width / 2, cy - height / 2, cx + width / 2, cy + height / 2);
        float radius = mix(23 * d, Math.min(13 * d, grid.side * .15f), spread);
        if (center) {
            rect.set(mix(full.left, rect.left, shrink), mix(full.top, rect.top, shrink),
                    mix(full.right, rect.right, shrink), mix(full.bottom, rect.bottom, shrink));
            radius = mix(ContinuousCorner.photoRadius(full.width(), full.height(), d), radius, shrink);
        }
        if (rect.right <= 0 || rect.left >= getWidth() || rect.bottom <= 0 || rect.top >= getHeight()) return;
        ContinuousCorner.set(clip, rect, radius);
        Bitmap bitmap = image(index);
        float alpha = (center ? 1 : appear) * (1 - .23f * depth);
        int save = canvas.save();
        canvas.clipPath(clip);
        paint.setColor(ink);
        paint.setStyle(Paint.Style.FILL);
        if (bitmap != null) {
            float scale = Math.max(rect.width() / bitmap.getWidth(), rect.height() / bitmap.getHeight());
            float dx = bitmap.getWidth() * scale / 2, dy = bitmap.getHeight() * scale / 2;
            crop.set(rect.centerX() - dx, rect.centerY() - dy, rect.centerX() + dx, rect.centerY() + dy);
            paint.setAlpha(Math.round(255 * alpha));
            canvas.drawBitmap(bitmap, null, crop, paint);
        } else {
            paint.setAlpha(Math.round(28 * alpha));
            canvas.drawPath(clip, paint);
        }
        if (center && spread > 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(accent);
            paint.setAlpha(Math.round(245 * spread));
            paint.setStrokeWidth(4 * d);
            canvas.drawPath(clip, paint);
        }
        canvas.restoreToCount(save);
    }
}
