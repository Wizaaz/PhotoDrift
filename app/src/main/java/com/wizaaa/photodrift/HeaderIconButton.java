package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.widget.ImageButton;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** The glyph yields to touch; the native button, ripple and 48dp hit area stay fixed. */
final class HeaderIconButton extends ImageButton {
    private float glyphScale=1;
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
    void pulse(){if(ValueAnimator.areAnimatorsEnabled()){press.cancel();glyphScale=.8f;press.setStartVelocity(2.2f).animateToFinalPosition(1);}}
    @Override protected void onDraw(Canvas canvas){
        int save=canvas.save();canvas.scale(glyphScale,glyphScale,getWidth()/2f,getHeight()/2f);
        super.onDraw(canvas);
        canvas.restoreToCount(save);
    }
    @Override protected void onDetachedFromWindow(){press.cancel();glyphScale=1;super.onDetachedFromWindow();}
}
