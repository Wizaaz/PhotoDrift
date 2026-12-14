package com.wizaaa.photodrift;

import static com.wizaaa.photodrift.PlatterMotion.*;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** One window for the popup and its destination. Only the drawn surface moves. */
final class PhotoSheet {
    private static final WeakHashMap<Activity, WeakReference<SurfaceDialog>> active = new WeakHashMap<>();

    private PhotoSheet() {}

    static Dialog create(Activity activity) {
        SurfaceDialog dialog = current(activity);
        return dialog != null && dialog.isShowing() ? dialog : new SurfaceDialog(activity);
    }

    private static SurfaceDialog current(Activity activity) {
        WeakReference<SurfaceDialog> ref = active.get(activity);
        return ref == null ? null : ref.get();
    }

    static void destroy(Activity activity) {
        SurfaceDialog dialog = current(activity);
        active.remove(activity);
        if (dialog != null) dialog.finish();
    }

    static void show(Activity activity, Dialog dialog, View content, int height) {
        show(activity, dialog, content, height, null, 0);
    }

    static void show(Activity activity, Dialog dialog, View content, int height, View anchor, int width) {
        SurfaceDialog surface = (SurfaceDialog) dialog;
        if (!dialog.isShowing()) {
            active.put(activity, new WeakReference<>(surface));
            dialog.show();
        }
        surface.host.present(content, height, anchor, width);
        if (activity instanceof MainActivity main) main.setSheetVisible(anchor == null);
    }

    private static final class SurfaceDialog extends Dialog {
        final Activity activity;
        final Host host;

        SurfaceDialog(Activity activity) {
            super(activity, android.R.style.Theme_Translucent_NoTitleBar);
            this.activity = activity;
            host = new Host(activity, this);
            Window window = getWindow();
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setWindowAnimations(0);
            window.setLayout(-1, -1);
            boolean dark = (activity.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            setContentView(host);
            WindowAppearance.edgeToEdge(window, dark);
        }

        @Override public void dismiss() {
            if (!isShowing() || activity.isFinishing() || activity.isDestroyed()) finish();
            else host.close();
        }

        void finish() {
            host.stop();
            if (current(activity) == this) {
                active.remove(activity);
                if (activity instanceof MainActivity main && !main.isDestroyed()) main.setSheetVisible(false);
            }
            super.dismiss();
        }
    }

    private static final class Host extends FrameLayout {
        final SurfaceDialog dialog;
        final float d;
        final Paint grip = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF body = new RectF();
        final RectF source = new RectF();
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path clip = new Path();
        final ArgbEvaluator colors = new ArgbEvaluator();
        float radius, dim, opacity = 1;
        MenuGlyph menuGlyph;
        View current;
        boolean closing;
        ValueAnimator motion;

        Host(Activity activity, SurfaceDialog dialog) {
            super(activity);
            this.dialog = dialog;
            d = getResources().getDisplayMetrics().density;
            setWillNotDraw(false);
            grip.setColor(activity.getColor(R.color.secondary_ink));
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline out) {
                    if (clip.isEmpty()) { out.setEmpty(); return; }
                    out.setPath(clip);
                    out.setAlpha(.52f * opacity);
                }
            });
            setElevation(10*d);
            setClickable(true);
        }

        void present(View next, int desiredHeight, View anchor, int width) {
            if (closing) return;
            stop();
            WindowMetrics metrics = dialog.activity.getWindowManager().getCurrentWindowMetrics();
            Rect screen = metrics.getBounds();
            Insets insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int margin = Math.round(12 * d);
            int left = insets.left + margin, right = screen.width() - insets.right - margin;
            int top = insets.top + Math.round(8*d), bottom = screen.height() - insets.bottom - margin;
            int w = Math.max(1, Math.min(anchor == null ? Math.round(420*d) : width, right - left));
            int h = Math.max(1, desiredHeight < 0 ? bottom - top : Math.min(desiredHeight, bottom - top));
            int x = (left + right - w) / 2, y = bottom - h;
            if (anchor != null) {
                int[] xy = new int[2];
                anchor.getLocationInWindow(xy);
                source.set(xy[0], xy[1], xy[0]+anchor.getWidth(), xy[1]+anchor.getHeight());
                x = Math.max(left, Math.min(right - w, Math.round(source.right) - w));
                int below = Math.round(source.bottom + 8*d);
                // Keep the trigger visible. In very short multi-window layouts use all available height.
                if (bottom - below >= 144*d) {
                    y = below;
                    h = Math.min(h, bottom - y);
                } else y = top;
                if (anchor instanceof android.widget.ImageView button && button.getDrawable() instanceof MenuGlyph glyph)
                    menuGlyph = glyph;
            } else source.setEmpty();

            View old = current;
            current = next;
            next.setPivotX(0);
            next.setPivotY(0);
            LayoutParams lp = new LayoutParams(w, h, Gravity.TOP | (getLayoutDirection() == LAYOUT_DIRECTION_RTL ? Gravity.END : Gravity.START));
            lp.leftMargin = x;
            lp.topMargin = y;
            addView(next, lp);
            RectF dest = new RectF(x, y, x + w, y + h);
            if (old != null) expand(old, dest);
            else if (anchor != null) openPopup(dest);
            else openSheet(dest, screen.height());
        }

        // Prism popup.dart _openingOf. The shell rounds independently of the content.
        private void openPopup(RectF dest) {
            paint.setColor(getContext().getColor(R.color.header_controls));
            float w = dest.width(), dy = dest.centerY() - source.centerY();
            float lift = Math.signum(dy) * Math.min(14*d, .08f*Math.abs(dy));
            animate(450, t -> {
                float p = settle(t, .45f, 400, .754f);
                float corners = Math.min(1, settle(t-.025f, .425f, 365, .79f));
                if (menuGlyph != null) menuGlyph.setLevel(Math.round(10000*ease((t-.04f)/.16f)));
                opacity = ease(t/.065f);
                float scale = mix(source.width()/w, 1, p);
                float height = mix(w, dest.height(), p);
                place(mix(source.centerX(), dest.centerX(), p),
                        source.centerY() + dy*p + lift*pulse(t,.098f,3.3f), w*scale, height*scale,
                        mix(w/2, ContinuousCorner.CARD*d, corners)*scale);
                dim = .14f * Math.min(1,p);
                // Keep the tile icons inside the curved shoulders, including on short screens.
                align(current, dest, contentScale(dest, ContinuousCorner.CARD*d), Math.min(1,p));
                if (current instanceof PhotoMenu menu) menu.reveal(t);
            }, null);
        }

        private void openSheet(RectF dest, int screenHeight) {
            paint.setColor(getContext().getColor(R.color.sheet_surface));
            animate(420, t -> {
                float p = settle(t, .42f, 340, .86f);
                float scale = mix(.91f, 1, p);
                place(dest.centerX(), mix(screenHeight + dest.height()/2, dest.centerY(), p),
                        dest.width()*scale, dest.height()*scale, 34*d*scale);
                dim = .24f * ease(t/.24f);
                align(current, dest, scale, 1);
            }, null);
        }

        // Keep one surface when moving from the top menu to a bottom sheet.
        private void expand(View old, RectF dest) {
            RectF from = new RectF(body);
            float r = radius, shade = dim, alpha = old.getAlpha(), s = old.getScaleX();
            int color = paint.getColor(), target = getContext().getColor(R.color.sheet_surface);
            int level = menuGlyph == null ? 0 : menuGlyph.getLevel();
            old.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            float dx = old.getX()-from.centerX(), dy = old.getY()-from.centerY();
            animate(340, t -> {
                float p = settle(t,.34f,385,.86f);
                place(mix(from.centerX(),dest.centerX(),p), mix(from.centerY(),dest.centerY(),p),
                        mix(from.width(),dest.width(),p), mix(from.height(),dest.height(),p), mix(r,34*d,p));
                float fade = ease(t/.14f);
                if (menuGlyph != null) menuGlyph.setLevel(Math.round(level*(1-fade)));
                dim = mix(shade,.24f,p);
                paint.setColor((Integer)colors.evaluate(fade,color,target));
                if (fade >= 1) {
                    if (old.getParent() == this) removeView(old);
                } else transform(old, body.centerX()+dx, body.centerY()+dy, s, alpha*(1-fade));
                align(current, dest, mix(.9f,1,p), ease((t-.055f)/.19f));
            }, null);
        }

        void close() {
            if (closing) return;
            closing = true;
            stop();
            if (current == null || body.isEmpty()) { dialog.finish(); return; }
            if (dialog.activity instanceof MainActivity main) main.setSheetVisible(false);
            RectF from = new RectF(body);
            float shade = dim, r = radius, startOpacity = opacity;
            boolean popup = !source.isEmpty();
            int level = menuGlyph == null ? 0 : menuGlyph.getLevel();
            int n = getChildCount();
            float[] x = new float[n], y = new float[n], a = new float[n], s = new float[n];
            for (int i=0; i<n; i++) {
                View child = getChildAt(i);
                x[i] = child.getX()-from.centerX();
                y[i] = child.getY()-from.centerY();
                a[i] = child.getAlpha();
                s[i] = child.getScaleX();
            }
            float distance = Math.abs(source.centerY()-from.centerY());
            float end = source.width()/from.width();
            animate(popup ? 350 : 260, t -> {
                float scale, alpha;
                if (menuGlyph != null) menuGlyph.setLevel(Math.round(level*(1-ease((t-.04f)/.19f))));
                if (popup) {
                    float p = settle(t,.35f,255,.84f);
                    scale = mix(1,end,p);
                    float arc = Math.min(.21f*distance,22*d)*pulse(t,.072f,2.4f);
                    place(mix(from.centerX(),source.centerX(),p), mix(from.centerY(),source.centerY(),p)+arc,
                            from.width()*scale, mix(from.height(),from.width(),p)*scale,
                            mix(r,from.width()/2,p)*scale);
                    scale = contentScale(from, r);
                    alpha = 1-ease((t-.025f)/.16f);
                    opacity = startOpacity * (1-ease((t-.10f)/.15f));
                } else {
                    float p = ease(t/.26f);
                    scale = mix(1,.93f,p);
                    place(from.centerX(),mix(from.centerY(),getHeight()+from.height()/2,p),
                            from.width()*scale,from.height()*scale,r*scale);
                    alpha = 1;
                }
                dim = shade*(1-ease(t/.22f));
                for (int i=0; i<n; i++) transform(getChildAt(i), body.centerX()+x[i]*scale,
                        body.centerY()+y[i]*scale,s[i]*scale,a[i]*alpha);
            }, dialog::finish);
        }

        // The corner cuts into the bounding box by (1 - cos(45°)) of its radius.
        // Account only for the extra curvature relative to the captured content.
        private float contentScale(RectF bounds, float baseRadius) {
            float fit = Math.min(body.width()/bounds.width(), body.height()/bounds.height());
            float inset = .32f * Math.max(0, radius - baseRadius*fit);
            return Math.max(0, Math.min((body.width()-2*inset)/bounds.width(),
                    (body.height()-2*inset)/bounds.height()));
        }

        private void place(float x, float y, float w, float h, float r) {
            body.set(x-w/2,y-h/2,x+w/2,y+h/2);
            radius = r;
            ContinuousCorner.set(clip,body,r);
            invalidateOutline();
        }

        private void align(View view, RectF dest, float scale, float alpha) {
            transform(view, body.centerX()-dest.width()*scale/2,body.centerY()-dest.height()*scale/2,
                    scale,alpha);
        }

        private void transform(View view, float x, float y, float scale, float alpha) {
            LayoutParams lp = (LayoutParams)view.getLayoutParams();
            view.setTranslationX(x-lp.leftMargin);
            view.setTranslationY(y-lp.topMargin);
            view.setScaleX(scale);
            view.setScaleY(scale);
            view.setAlpha(alpha);
        }

        interface Frame { void draw(float seconds); }

        void animate(int ms, Frame frame, Runnable after) {
            if (!ValueAnimator.areAnimatorsEnabled()) {
                frame.draw(ms/1000f);
                invalidate();
                if (after != null) after.run();
                return;
            }
            setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_HIGH);
            frame.draw(0);
            motion = ValueAnimator.ofFloat(0,ms/1000f);
            motion.setDuration(ms);
            motion.setInterpolator(new LinearInterpolator());
            motion.addUpdateListener(anim -> {
                frame.draw((float)anim.getAnimatedValue());
                invalidate();
            });
            motion.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    motion = null;
                    setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
                    if (after != null) after.run();
                }
            });
            // Start the clock after the window has submitted its first frame.
            // Slow window creation should not consume the opening spring.
            ValueAnimator pending = motion;
            if (!isLaidOut()) {
                getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        getViewTreeObserver().removeOnPreDrawListener(this);
                        postOnAnimation(() -> { if (pending == motion) pending.start(); });
                        return true;
                    }
                });
            } else pending.start();
        }

        void stop() {
            if (motion == null) return;
            motion.removeAllListeners();
            motion.cancel();
            motion = null;
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawColor(Color.argb(Math.round(255*dim),0,0,0));
            paint.setAlpha(Math.round(255*opacity));
            canvas.drawPath(clip,paint);
            if (source.isEmpty() && current != null) {
                grip.setAlpha(Math.round(85*current.getAlpha()));
                float x = body.centerX(), y = body.top + 11*d;
                canvas.drawRoundRect(x-16*d,y-2*d,x+16*d,y+2*d,2*d,2*d,grip);
            }
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            int save = canvas.save();
            canvas.clipPath(clip);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        }

        // The upper rim of a settled sheet is a pull target. Keep scroll gestures
        // on album rows, date pickers and the colour grid with their own views.
        private final RectF rest = new RectF();
        private float downX, downY;
        private boolean tracking, dragging;
        private long downTime;

        private void pull(float dy) {
            float amount = Math.max(0, Math.min(1, dy / Math.min(rest.height(), 280*d)));
            float scale = 1 - .052f*amount;
            place(rest.centerX(),rest.centerY()+dy,rest.width()*scale,rest.height()*scale,
                    (34+8*amount)*d);
            align(current, rest, scale, 1);
            dim = .24f - .14f*amount;
            invalidate();
        }

        private void track(MotionEvent event) {
            float dx = event.getX()-downX, dy = event.getY()-downY;
            int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (!dragging && (Math.abs(dx)>slop || Math.abs(dy)>slop)) {
                dragging = dy>Math.abs(dx);
                if (!dragging) tracking = false;
            }
            if (!dragging) return;
            float offset = Math.max(0,dy-slop)*.87f;
            pull(offset);
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) return;
            tracking = dragging = false;
            float speed = dy/Math.max(1,event.getEventTime()-downTime);
            if (event.getActionMasked() == MotionEvent.ACTION_UP &&
                    (offset>Math.min(108*d,rest.height()*.28f) || (offset>24*d && speed>.72f*d))) {
                close();
            } else {
                animate(360,t -> pull(offset*(1-settle(t,.36f,390,.72f))),null);
            }
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            return dragging || super.onInterceptTouchEvent(event);
        }

        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            if (closing) return true;
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                tracking = dragging = false;
                if (!body.contains(event.getX(),event.getY())) { close(); return true; }
                if (current == null || current.getAlpha() < .65f || getChildCount() > 1) return true;
                if (current instanceof PhotoMenu && motion != null && motion.getCurrentPlayTime() < 160) return true;
                if (source.isEmpty() && motion == null && event.getY() < body.top + 60*d) {
                    tracking = true;
                    downX = event.getX();
                    downY = event.getY();
                    downTime = event.getEventTime();
                    rest.set(body);
                }
            } else if (tracking) {
                if (event.getPointerCount() > 1) {
                    tracking = dragging = false;
                    pull(0);
                } else track(event);
            }
            return super.dispatchTouchEvent(event);
        }

        @Override protected void onDetachedFromWindow() {
            if (menuGlyph != null) menuGlyph.setLevel(0);
            stop();
            super.onDetachedFromWindow();
        }
    }
}
