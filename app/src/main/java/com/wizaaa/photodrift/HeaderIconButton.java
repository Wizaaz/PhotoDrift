package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;
import android.widget.ImageButton;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** The glyph yields to touch; the native button, ripple and 48dp hit area stay fixed. */
final class HeaderIconButton extends ImageButton {
    private float glyphScale=1;
    private Drawable confirmation;
    private ValueAnimator arrival;
    private float time;
    private boolean landedHeart;
    private final SpringAnimation press;
    private static final FloatPropertyCompat<HeaderIconButton> GLYPH=new FloatPropertyCompat<>("glyphScale"){
        @Override public float getValue(HeaderIconButton view){return view.glyphScale;}
        @Override public void setValue(HeaderIconButton view,float value){view.glyphScale=value;view.invalidate();}
    };
    HeaderIconButton(Context context){super(context);press=new SpringAnimation(this,GLYPH).setSpring(new SpringForce(1).setStiffness(650).setDampingRatio(.66f));}
    @Override public void setActivated(boolean activated) {
        super.setActivated(activated);
        if (!isLaidOut() || !ValueAnimator.areAnimatorsEnabled()) jumpDrawablesToCurrentState();
    }
    @Override public void setPressed(boolean pressed){
        super.setPressed(pressed);if(press==null)return;
        float target=pressed?.88f:1;
        if(ValueAnimator.areAnimatorsEnabled())press.animateToFinalPosition(target);else{press.cancel();glyphScale=target;invalidate();}
    }
    // The flying cue lands here. Only a successful save gets a confirmation.
    void confirm(int icon, int tint) {
        stopConfirmation();
        if (!isShown()) return;
        boolean favorite = icon == R.drawable.ic_favorite;
        if (hasWindowFocus()) performHapticFeedback(favorite ? android.view.HapticFeedbackConstants.CONFIRM
                : android.view.HapticFeedbackConstants.TOGGLE_ON);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        landedHeart = favorite;
        confirmation = getContext().getDrawable(icon).mutate();
        confirmation.setTint(tint);
        int r = Math.round(11 * getResources().getDisplayMetrics().density);
        confirmation.setBounds(-r, -r, r, r);
        time = 0;
        arrival = ValueAnimator.ofFloat(0, .79f);
        arrival.setDuration(790);
        arrival.setInterpolator(new LinearInterpolator());
        arrival.addUpdateListener(a -> {
            time = (float) a.getAnimatedValue();
            if (favorite) {
                float bounce = PlatterMotion.pulse(time, .095f, 4) * (1 - PlatterMotion.ease((time - .24f) / .12f));
                float scale = 1 + .105f * bounce - .04f * PlatterMotion.pulse(time, .035f, 5);
                setScaleX(scale);
                setScaleY(scale);
            }
            if (time >= .79f) confirmation = null;
            invalidate();
        });
        arrival.start();
    }

    void stopConfirmation() {
        if (arrival == null) return;
        arrival.cancel();
        arrival = null;
        confirmation = null;
        setScaleX(1);
        setScaleY(1);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float cx = getWidth()/2f, cy = getHeight()/2f;
        float exit = PlatterMotion.ease((time-.56f)/.17f);
        float dots = confirmation == null ? 1 : Math.max(landedHeart ? 0 : 1-PlatterMotion.ease(time/.09f),
                PlatterMotion.settle(time-.61f,.18f,580,.74f));
        int save = canvas.save();
        if (dots > 0) {
            canvas.scale(glyphScale*dots, glyphScale*dots, cx, cy);
            super.onDraw(canvas);
        }
        canvas.restoreToCount(save);
        if (confirmation == null) return;
        float enter = landedHeart ? 1 : PlatterMotion.settle(time-.025f,.35f,420,.62f);
        float scale = enter * (1-exit) * glyphScale;
        save = canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(scale, scale);
        confirmation.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override protected void onDetachedFromWindow() {
        stopConfirmation();
        press.cancel();
        glyphScale = 1;
        super.onDetachedFromWindow();
    }
}
