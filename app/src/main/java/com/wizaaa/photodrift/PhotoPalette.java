package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Arrays;
import java.util.Locale;

/** A small contact print of the photo's colours. Only the colour values survive decoding. */
final class PhotoPalette extends View {
    private final Activity host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int[] colors;
    private ValueAnimator arrival;
    private float elapsed = 1;

    PhotoPalette(android.content.Context context) {
        super(context);
        host = (Activity) context;
        setContentDescription("查看照片配色");
        setOnClickListener(v -> showColors());
        setVisibility(INVISIBLE);
    }

    // Sample the local software decode on its worker. Weight separation by pixel frequency
    // so a small highlight can survive without letting isolated noise take over.
    static int[] sample(Bitmap bitmap) {
        try {
            return samplePixels(bitmap);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            // The review card and filmstrip can both display a photo without its palette.
            return null;
        }
    }

    private static int[] samplePixels(Bitmap bitmap) {
        if (bitmap.getConfig() == Bitmap.Config.HARDWARE) return null;
        int[] count = new int[512], rgb = new int[512];
        for (int y = 1; y < 40; y += 2) {
            for (int x = 1; x < 40; x += 2) {
                int c = bitmap.getPixel(bitmap.getWidth() * x / 40, bitmap.getHeight() * y / 40);
                if (Color.alpha(c) < 128) continue;
                int bin = (Color.red(c) >> 5) * 64 + (Color.green(c) >> 5) * 8 + (Color.blue(c) >> 5);
                if (count[bin]++ == 0) rgb[bin] = c | Color.BLACK;
            }
        }
        int[] result = new int[5];
        int n = 0;
        for (; n < result.length; n++) {
            double best = 0;
            int winner = -1;
            for (int i = 0; i < count.length; i++) {
                if (count[i] == 0) continue;
                int distance = 3 * 255 * 255;
                for (int k = 0; k < n; k++) {
                    int r = Color.red(rgb[i]) - Color.red(result[k]);
                    int g = Color.green(rgb[i]) - Color.green(result[k]);
                    int b = Color.blue(rgb[i]) - Color.blue(result[k]);
                    distance = Math.min(distance, r*r + g*g + b*b);
                }
                double score = distance * Math.sqrt(count[i]);
                if (score > best) { best = score; winner = i; }
            }
            if (winner < 0) break;
            int color = rgb[winner];
            int pos = n;
            while (pos > 0 && Color.luminance(color) < Color.luminance(result[pos - 1])) {
                result[pos] = result[pos - 1];
                pos--;
            }
            result[pos] = color;
        }
        return n == 0 ? null : Arrays.copyOf(result, n);
    }

    void bind(int[] palette) {
        stopArrival();
        colors = palette;
        setVisibility(colors == null ? INVISIBLE : VISIBLE);
        invalidate();
    }

    void arrive() {
        if (colors == null || !ValueAnimator.areAnimatorsEnabled()) return;
        stopArrival();
        arrival = ValueAnimator.ofFloat(0, .42f);
        arrival.setDuration(420);
        arrival.setInterpolator(new android.view.animation.LinearInterpolator());
        arrival.addUpdateListener(a -> {
            elapsed = (float)a.getAnimatedValue();
            invalidate();
        });
        arrival.start();
    }

    private void stopArrival() {
        if (arrival != null) { arrival.cancel(); arrival = null; }
        elapsed = 1;
    }

    @Override protected void onDetachedFromWindow() { stopArrival(); super.onDetachedFromWindow(); }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    @Override public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        float scale = pressed ? .92f : 1;
        animate().scaleX(scale).scaleY(scale).setDuration(pressed ? 85 : 180).start();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (colors == null) return;
        float x = getWidth() - dp(10) - (colors.length - 1) * dp(15);
        int index = 0;
        for (int color : colors) {
            float t = elapsed - .023f * index++;
            float p = t >= .32f ? 1 : PlatterMotion.settle(t, .32f, 510, .63f);
            int save = canvas.save();
            canvas.translate(dp(10)*(1-p), dp(6)*(1-p));
            canvas.scale(p, p, x, getHeight()/2f);
            paint.setColor(host.getColor(R.color.canvas));
            canvas.drawCircle(x, getHeight() / 2f, dp(11), paint);
            paint.setColor(color);
            canvas.drawCircle(x, getHeight() / 2f, dp(9), paint);
            paint.setColor(host.getColor(R.color.ink));
            paint.setAlpha(32);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1);
            canvas.drawCircle(x, getHeight() / 2f, dp(9), paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.restoreToCount(save);
            x += dp(15);
        }
    }

    private void showColors() {
        if (colors == null || !isEnabled()) return;
        LinearLayout list = new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(20), dp(22), dp(20), dp(20));
        TextView title = new TextView(host);
        title.setText("照片配色");
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(host.getColor(R.color.ink));
        title.setTextSize(22);
        title.setPadding(dp(12), 0, 0, dp(10));
        list.addView(title);
        for (int color : colors) {
            String hex = String.format(Locale.ROOT, "#%06X", color & 0xffffff);
            TextView row = new TextView(host);
            row.setText(hex);
            row.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            row.setTextSize(16);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(20), dp(12), dp(20), dp(12));
            row.setMinHeight(dp(56));
            int ink = Color.luminance(color) > .179 ? Color.BLACK : Color.WHITE;
            row.setTextColor(ink);
            row.setContentDescription("复制色值 " + hex);
            android.graphics.drawable.Drawable copy = host.getDrawable(R.drawable.ic_copy).mutate();
            copy.setTint(ink);
            copy.setBounds(0, 0, dp(20), dp(20));
            row.setCompoundDrawablesRelative(null, null, copy, null);
            row.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf((ink & 0xFFFFFF) | 0x23000000),
                    new ContinuousCornerDrawable(color, dp(ContinuousCorner.LARGE)), null));
            row.setOnClickListener(v -> host.getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("照片配色", hex)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            list.addView(row, lp);
        }
        ScrollView scroll = new ScrollView(host);
        scroll.addView(list);
        int width = Math.min(dp(420), host.getWindowManager().getCurrentWindowMetrics().getBounds().width() - dp(24));
        list.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED);
        PhotoSheet.show(host, PhotoSheet.create(host), scroll, list.getMeasuredHeight());
    }
}
