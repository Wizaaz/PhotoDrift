package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.Executor;

/** A second face for the current card. The back scrolls even on a very short display. */
final class PhotoFlip extends FrameLayout {
    private final RoundedFrame paper;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final TextView date, camera, aperture, shutter, iso, pixels, size, name, album;
    private final ImageView stamp;
    private final GestureDetector taps;
    private final int ink, muted, rule;
    private final float density;
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF edgeBounds = new RectF();
    private final float edgeThickness;
    private SwipeCard front;
    private View preview, caption, actions, header;
    private float phase, oldCamera;
    private int frontLeft, frontTop;
    private float offsetX, offsetY, backWidth, backHeight;
    private ValueAnimator motion;
    private int generation;
    private boolean closing;

    PhotoFlip(Context context) {
        super(context);
        setOutlineProvider(null);
        setWillNotDraw(false);
        density = getResources().getDisplayMetrics().density;
        boolean dark = Color.luminance(context.getColor(R.color.canvas)) < .5;
        ink = dark ? 0xfff5efe6 : 0xff292621;
        muted = dark ? 0xffbcb7ae : 0xff726d66;
        rule = dark ? 0x28ffffff : 0x242e271a;
        edge.setColor(dark ? 0xff766d63 : 0xffdfd4c1);
        edgeThickness = Math.max(1.5f, 1.5f * density);
        paper = new RoundedFrame(context, ContinuousCorner.PHOTO_RADIUS_DP, false);
        paper.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                dark ? new int[]{0xff322f2c,0xff242321} : new int[]{0xfffffdf8,0xfff4eee2}));
        addView(paper);
        scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        paper.addView(scroll, new LayoutParams(-1, -1));
        content = new LinearLayout(context);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(26), dp(24), dp(26));
        scroll.addView(content, new LayoutParams(-1, -2));

        LinearLayout head = row();
        LinearLayout info = new LinearLayout(context);
        info.setOrientation(LinearLayout.VERTICAL);
        head.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        TextView mark = text("P H O T O D R I F T", 11, muted, true);
        info.addView(mark);
        date = text("…", 17, ink, true);
        date.setPadding(0, dp(8), dp(5), 0);
        info.addView(date);
        RoundedFrame border = new RoundedFrame(context, 7, false);
        border.setBackgroundColor(Color.WHITE);
        border.setPadding(dp(3),dp(3),dp(3),dp(3));
        border.setRotation(5);
        stamp = new ImageView(context);
        stamp.setScaleType(ImageView.ScaleType.CENTER_CROP);
        border.addView(stamp, new LayoutParams(-1, -1));
        head.addView(border, new LinearLayout.LayoutParams(dp(46),dp(54)));
        divider();
        camera = value("相机");
        LinearLayout exposure = row();
        exposure.setPadding(0, dp(12), 0, 0);
        aperture = column(exposure, "光圈");
        shutter = column(exposure, "快门");
        iso = column(exposure, "ISO");
        divider();
        pixels = value("分辨率");
        size = value("大小");
        album = value("相册");
        name = text("", 12, muted, false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        name.setPadding(0, dp(14), 0, 0);
        content.addView(name);
        taps = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onDoubleTap(MotionEvent e) { close(); return true; }
        });
        setClickable(true);
        setOnClickListener(v -> close());
        setVisibility(INVISIBLE);
    }

    private int dp(float n) { return Math.round(n * density); }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView label = new TextView(getContext());
        label.setText(value);
        label.setTextColor(color);
        label.setTextSize(sp);
        if (bold) label.setTypeface(Typeface.DEFAULT_BOLD);
        return label;
    }

    private LinearLayout row() {
        LinearLayout line = new LinearLayout(getContext());
        line.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(line, new LinearLayout.LayoutParams(-1, -2));
        return line;
    }

    private void divider() {
        View line = new View(getContext());
        line.setBackgroundColor(rule);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(.6f)));
        lp.setMargins(0, dp(16), 0, dp(12));
        content.addView(line, lp);
    }

    private TextView value(String title) {
        LinearLayout line = row();
        line.setMinimumHeight(dp(32));
        line.addView(text(title, 13, muted, false), new LinearLayout.LayoutParams(dp(64), -2));
        TextView data = text("—", 15, ink, true);
        data.setGravity(Gravity.END);
        data.setMaxLines(2);
        data.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(data, new LinearLayout.LayoutParams(0,-2,1));
        return data;
    }

    private TextView column(LinearLayout row, String title) {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.addView(text(title, 12, muted, false));
        TextView data = text("—", 16, ink, true);
        data.setPadding(0, dp(3), 0, 0);
        column.addView(data);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        return data;
    }

    boolean active() { return front != null; }

    void show(Photo photo, Bitmap bitmap, SwipeCard card, View next, View metadata, View bar,
              View controls, Executor executor, int bottomInset) {
        if (active() || card.getWidth() == 0 || card.getHeight() == 0) return;
        int ticket = ++generation;
        front = card;
        preview = next;
        caption = metadata;
        actions = bar;
        header = controls;
        oldCamera = card.getCameraDistance();
        // Keep the perspective gentle, including when a photo fills a wide display.
        float distance = Math.max(dp(5200), card.getWidth() * 18f);
        card.setCameraDistance(distance);
        paper.setCameraDistance(distance);
        int[] cardLocation = new int[2];
        int[] flipLocation = new int[2];
        card.getLocationOnScreen(cardLocation);
        getLocationOnScreen(flipLocation);
        frontLeft = cardLocation[0] - flipLocation[0];
        frontTop = cardLocation[1] - flipLocation[1];
        int gutter = dp(16);
        int maxWidth = getWidth() - 2 * gutter;
        int maxHeight = getHeight() - bottomInset - 2 * gutter;
        int w = FlipMotion.backSize(card.getWidth(), dp(252), maxWidth);
        int h = FlipMotion.backSize(card.getHeight(), dp(208), maxHeight);
        float cx = frontLeft + card.getWidth() / 2f;
        float cy = frontTop + card.getHeight() / 2f;
        LayoutParams lp = new LayoutParams(w, h, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = gutter + Math.max(0, Math.min(maxWidth - w, Math.round(cx - w / 2f) - gutter));
        lp.topMargin = gutter + Math.max(0, Math.min(maxHeight - h, Math.round(cy - h / 2f) - gutter));
        backWidth = w;
        backHeight = h;
        offsetX = lp.leftMargin + w / 2f - cx;
        offsetY = lp.topMargin + h / 2f - cy;
        paper.setLayoutParams(lp);
        setVisibility(VISIBLE);
        scroll.scrollTo(0, 0);
        stamp.setImageBitmap(bitmap);
        name.setText(photo.name);
        album.setText(photo.album);
        for (TextView v : new TextView[]{camera, date, aperture, shutter, iso, pixels, size}) v.setText("—");
        executor.execute(() -> {
            PhotoFacts facts = PhotoFacts.read(getContext().getContentResolver(), photo);
            post(() -> {
                if (ticket != generation) return;
                date.setText(facts.date());
                camera.setText(facts.camera());
                aperture.setText(facts.aperture());
                shutter.setText(facts.shutter());
                iso.setText(facts.iso());
                pixels.setText(facts.resolution());
                size.setText(facts.size());
            });
        });
        animateFace(1);
    }

    void close() {
        if (!active() || closing) return;
        closing = true;
        animateFace(0);
    }

    private void animateFace(float target) {
        if (motion != null) motion.cancel();
        if (!ValueAnimator.areAnimatorsEnabled() || phase == target) {
            pose(target);
            if (closing) finish();
            return;
        }
        setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_HIGH);
        pose(phase);
        motion = ValueAnimator.ofFloat(phase, target);
        motion.setInterpolator(new android.view.animation.PathInterpolator(.40f, 0, .60f, 1));
        motion.setDuration(Math.round(480 * Math.abs(target - phase)));
        motion.addUpdateListener(a -> {
            pose((float) a.getAnimatedValue());
            if (a.getAnimatedFraction() >= 1) {
                setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
                if (closing) finish();
            }
        });
        motion.start();
    }

    private void pose(float p) {
        phase = p;
        float yaw = FlipMotion.yaw(p);
        front.setRotationY(Math.max(-90, yaw));
        front.setTransitionAlpha(p < .5f ? 1 : 0);

        float resize = FlipMotion.resize(p);
        paper.setRotationY(Math.min(90, 180 + yaw));
        paper.setTranslationX(offsetX * (resize - 1));
        paper.setTranslationY(offsetY * (resize - 1));
        paper.setScaleX(PlatterMotion.mix(front.getWidth() / backWidth, 1, resize));
        paper.setScaleY(PlatterMotion.mix(front.getHeight() / backHeight, 1, resize));
        paper.setVisibility(p > .5f ? VISIBLE : INVISIBLE);
        scroll.setAlpha(PlatterMotion.ease((p - .52f) / .22f));
        invalidate();

        float surroundings = 1 - PlatterMotion.ease(p / .5f);
        preview.setTransitionAlpha(1 - PlatterMotion.ease(p / .32f));
        caption.setTransitionAlpha(surroundings);
        actions.setTransitionAlpha(surroundings);
        header.setTransitionAlpha(surroundings);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (front == null) return;
        int alpha = Math.round(255 * FlipMotion.edgeAlpha(phase, front.getWidth(), edgeThickness));
        if (alpha == 0) return;
        // Give the paper a physical edge when a refresh lands near the silhouette.
        edgeBounds.set(0, 0, front.getWidth(), front.getHeight());
        front.getMatrix().mapRect(edgeBounds);
        float axis = frontLeft + front.getWidth() / 2f;
        float radius = edgeThickness / 2;
        edge.setAlpha(alpha);
        canvas.drawRoundRect(axis - radius, edgeBounds.top + frontTop,
                axis + radius, edgeBounds.bottom + frontTop, radius, radius, edge);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (!closing) taps.onTouchEvent(event);
        return super.dispatchTouchEvent(event);
    }

    void finish() {
        if (front == null) return;
        generation++;
        if (motion != null) motion.cancel();
        motion = null;
        setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
        pose(0);
        front.setCameraDistance(oldCamera);
        front = null;
        closing = false;
        stamp.setImageDrawable(null);
        setVisibility(INVISIBLE);
    }
}
