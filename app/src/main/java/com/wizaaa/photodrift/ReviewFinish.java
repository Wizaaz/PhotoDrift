package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import static com.wizaaa.photodrift.PlatterMotion.*;

/** A non-interactive end card. Empty space still belongs to PhotoStage's down swipe. */
final class ReviewFinish extends LinearLayout {
    private final Fan fan;
    private final TextView title, counts;
    private ValueAnimator motion;

    ReviewFinish(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setClipChildren(false);
        fan = new Fan(context);
        addView(fan, new LayoutParams(-1, 0, 1));
        title = new TextView(context);
        title.setText(R.string.review_complete);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, 700, false));
        title.setTextSize(23);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(context.getColor(R.color.ink));
        addView(title);
        counts = new TextView(context);
        counts.setTextSize(14);
        counts.setTextColor(context.getColor(R.color.secondary_ink));
        counts.setGravity(Gravity.CENTER);
        counts.setPadding(0, dp(6), 0, 0);
        addView(counts);
        setVisibility(GONE);
    }

    private int dp(int value) { return Math.round(value*getResources().getDisplayMetrics().density); }

    void show(List<Bitmap> recent, int favorites, int queued) {
        hide();
        counts.setText(getContext().getString(R.string.review_counts, favorites, queued));
        fan.photos = recent;
        setVisibility(VISIBLE);
        if (!ValueAnimator.areAnimatorsEnabled()) { pose(.72f); return; }
        pose(0);
        motion = ValueAnimator.ofFloat(0,.72f);
        motion.setDuration(720);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(a -> pose((float)a.getAnimatedValue()));
        motion.start();
    }

    void hide() {
        if (motion != null) { motion.cancel(); motion = null; }
        setVisibility(GONE);
        fan.photos = List.of();
    }

    private void pose(float t) {
        fan.time = t;
        fan.invalidate();
        title.setAlpha(ease((t-.10f)/.22f));
        title.setTranslationY(dp(10)*(1-settle(t-.1f,.42f,310,.85f)));
        counts.setAlpha(ease((t-.18f)/.24f));
        counts.setTranslationY(dp(10)*(1-settle(t-.18f,.42f,310,.85f)));
    }

    @Override protected void onDetachedFromWindow() {
        if (motion != null) motion.end();
        super.onDetachedFromWindow();
    }

    private static final class Fan extends View {
        private final Paint paper = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint print = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint seal = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final RectF crop = new RectF();
        private final Drawable check;
        private List<Bitmap> photos = List.of();
        private float time;

        Fan(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            paper.setColor(context.getColor(R.color.header_controls));
            paper.setShadowLayer(9, 0, 4, 0x30000000);
            seal.setColor(AppAppearance.accent(context));
            check = context.getDrawable(R.drawable.ic_check).mutate();
            check.setTint(Color.luminance(seal.getColor()) > .179 ? Color.BLACK : Color.WHITE);
            check.setBounds(-12,-12,12,12);
        }

        @Override protected void onDraw(Canvas canvas) {
            float scale = Math.min(getResources().getDisplayMetrics().density,
                    Math.min(getHeight()/208f, getWidth()/274f));
            if (scale <= 0) return;
            int save = canvas.save();
            canvas.translate(getWidth()/2f, getHeight()/2f-8*scale);
            canvas.scale(scale,scale);
            int count = photos.size();
            for (int i=count-1; i>=0; i--) {
                Bitmap image = photos.get(i);
                float side = count == 2 ? (i == 0 ? .43f : -.53f) : (i == 0 ? 0 : i == 1 ? 1 : -1);
                float p = settle(time-.05f*i,.48f,285,.77f);
                if (p <= 0 || image.isRecycled()) continue;
                int layer = canvas.save();
                canvas.translate(58*side*p, 12*Math.abs(side)*p + 14*(1-p));
                canvas.rotate(side*15*p);
                canvas.scale(p,p);
                crop.set(-54,-68,54,68);
                ContinuousCorner.set(clip,crop,18);
                canvas.drawPath(clip,paper);
                crop.inset(4,4);
                ContinuousCorner.set(clip,crop,14);
                canvas.clipPath(clip);
                float fill = Math.max(crop.width()/image.getWidth(),crop.height()/image.getHeight());
                float hw = image.getWidth()*fill/2, hh = image.getHeight()*fill/2;
                crop.set(-hw,-hh,hw,hh);
                canvas.drawBitmap(image,null,crop,print);
                canvas.restoreToCount(layer);
            }
            float appear = settle(time-(count==0 ? 0 : .21f),.46f,420,.68f);
            if (appear > 0) {
                canvas.translate(0,count==0 ? 15 : 62);
                float size = appear*(count==0 ? 1.65f : 1);
                canvas.scale(size,size);
                canvas.drawCircle(0,0,22,paper);
                canvas.drawCircle(0,0,19,seal);
                check.draw(canvas);
            }
            canvas.restoreToCount(save);
        }
    }
}
