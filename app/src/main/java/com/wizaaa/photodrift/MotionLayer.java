package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Picture;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

/** Short-lived drawing commands, retaining image references without copying photo pixels. */
@android.annotation.SuppressLint("ViewConstructor") // Ephemeral overlay, never inflated.
final class MotionLayer extends View {
    private final Picture picture = new Picture();
    private final ViewGroup host;

    private MotionLayer(ViewGroup host, View source, int x, int y) {
        super(host.getContext());
        this.host = host;
        int w = source.getWidth(), h = source.getHeight();
        layout(x, y, x + w, y + h);
        Canvas recording = picture.beginRecording(w, h);
        source.draw(recording);
        picture.endRecording();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        host.getOverlay().add(this);
    }

    // Recording includes the previous overlay at its current opacity when retargeted.
    static MotionLayer hold(ViewGroup stage) {
        if (!stage.isLaidOut() || !ValueAnimator.areAnimatorsEnabled()) return null;
        return new MotionLayer(stage, stage, 0, 0);
    }

    void remove() {
        host.getOverlay().remove(this);
    }

    static void changeLabel(View label, float distance) {
        if (!label.isLaidOut() || !ValueAnimator.areAnimatorsEnabled()) return;
        label.animate().cancel();
        if (label.getAlpha() > .01f) {
            MotionLayer old = new MotionLayer((ViewGroup)label.getParent(), label, label.getLeft(), label.getTop());
            old.setAlpha(label.getAlpha());
            old.setTranslationY(label.getTranslationY());
            old.animate().alpha(0).translationY(-distance).setDuration(140)
                    .withEndAction(old::remove).start();
        }
        label.setAlpha(0);
        label.setTranslationY(distance);
        label.animate().alpha(1).translationY(0).setDuration(220).setStartDelay(55)
                .setInterpolator(new PathInterpolator(.23f,0,.1f,1)).start();
    }

    private final RectF from = new RectF(), to = new RectF(), frame = new RectF();
    private final RectF image = new RectF();
    private final Path corners = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float density = getResources().getDisplayMetrics().density;
    private Bitmap outgoing, incoming;
    private float blend, caption;

    void remember(View card, Bitmap bitmap) {
        if (bitmap == null || !card.isShown() || card.getWidth() == 0 || card.getAlpha() != 1) return;
        from.set(0, 0, card.getWidth(), card.getHeight());
        card.getMatrix().mapRect(from);
        from.offset(card.getLeft(), card.getTop());
        outgoing = bitmap;
    }

    boolean target(Bitmap bitmap, float centerX, float top, int width, int height) {
        if (outgoing == null || bitmap == null || width <= 0 || height <= 0) return false;
        to.set(centerX-width/2f, top, centerX+width/2f, top+height);
        incoming = bitmap;
        frame.set(from);
        return true;
    }

    // Only the window changes shape. Each bitmap keeps its own aspect ratio.
    float interpolate(float t, float position) {
        float width = PlatterMotion.mix(from.width(), to.width(), position);
        float height = PlatterMotion.mix(from.height(), to.height(), position);
        float x = PlatterMotion.mix(from.centerX(), to.centerX(), position);
        float y = PlatterMotion.mix(from.centerY(), to.centerY(), position);
        float dip = 1 - .033f * PlatterMotion.pulse(t,.105f,3.6f) * (1-PlatterMotion.ease((t-.25f)/.1f));
        width *= dip;
        height *= dip;
        frame.set(x-width/2, y-height/2, x+width/2, y+height/2);
        blend = PlatterMotion.ease((t-.035f)/.175f);
        caption = 1-PlatterMotion.ease(t/.115f);
        invalidate();
        return frame.bottom-to.bottom;
    }

    private void cover(Canvas canvas, Bitmap bitmap, float alpha) {
        float scale = Math.max(frame.width()/bitmap.getWidth(), frame.height()/bitmap.getHeight());
        float dx = bitmap.getWidth()*scale/2, dy = bitmap.getHeight()*scale/2;
        image.set(frame.centerX()-dx,frame.centerY()-dy,frame.centerX()+dx,frame.centerY()+dy);
        if (bitmap.hasAlpha()) {
            paint.setColor(getContext().getColor(R.color.control_surface));
            paint.setAlpha(Math.round(255*alpha));
            canvas.drawRect(frame,paint);
        }
        paint.setAlpha(Math.round(255*alpha));
        canvas.drawBitmap(bitmap,null,image,paint);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (incoming == null) {
            canvas.drawPicture(picture);
            return;
        }
        if (caption > 0 && from.bottom < getHeight()) {
            // The trailing edge and original caption travel with the lower edge.
            int save = canvas.save();
            canvas.translate(0,frame.bottom-from.bottom);
            canvas.clipRect(0,from.bottom,getWidth(),getHeight());
            canvas.saveLayerAlpha(0,from.bottom,getWidth(),getHeight(),Math.round(255*caption));
            canvas.drawPicture(picture);
            canvas.restoreToCount(save);
        }
        int save = canvas.save();
        ContinuousCorner.set(corners, frame, ContinuousCorner.photoRadius(frame.width(), frame.height(), density));
        canvas.clipPath(corners);
        if (blend < 1) cover(canvas,outgoing,1);
        if (blend > 0) cover(canvas,incoming,blend);
        canvas.restoreToCount(save);
    }
}
