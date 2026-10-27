package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.widget.ImageButton;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** The glyph yields to touch; the native button, ripple and 48dp hit area stay fixed. */
final class HeaderIconButton extends ImageButton {
    private float glyphScale=1,blend=1;
    private int resource,previousResource;
    private Drawable previous;
    private ValueAnimator swap;
    private final SpringAnimation press;
    private static final FloatPropertyCompat<HeaderIconButton> GLYPH=new FloatPropertyCompat<>("glyphScale"){
        @Override public float getValue(HeaderIconButton view){return view.glyphScale;}
        @Override public void setValue(HeaderIconButton view,float value){view.glyphScale=value;view.invalidate();}
    };
    HeaderIconButton(Context context){super(context);press=new SpringAnimation(this,GLYPH).setSpring(new SpringForce(1).setStiffness(650).setDampingRatio(.66f));}
    void setIcon(int icon){
        if(resource==icon)return;
        float from=previous!=null&&previousResource==icon?1-blend:0;
        if(swap!=null){swap.removeAllListeners();swap.cancel();}
        Drawable old=getDrawable();previous=old==null||old.getConstantState()==null?null:old.getConstantState().newDrawable().mutate();
        previousResource=resource;resource=icon;setImageResource(icon);
        if(previous==null||!isLaidOut()||!isAttachedToWindow()||!ValueAnimator.areAnimatorsEnabled()){previous=null;blend=1;return;}
        previous.setTintList(getImageTintList());blend=from;swap=ValueAnimator.ofFloat(from,1);swap.setDuration(Math.max(1,Math.round(160*(1-from))));
        swap.addUpdateListener(a->{blend=(float)a.getAnimatedValue();invalidate();});
        swap.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator animation){if(animation==swap){previous=null;blend=1;invalidate();}}});swap.start();
    }
    @Override public void setPressed(boolean pressed){
        super.setPressed(pressed);if(press==null)return;
        float target=pressed?.88f:1;
        if(ValueAnimator.areAnimatorsEnabled())press.animateToFinalPosition(target);else{press.cancel();glyphScale=target;invalidate();}
    }
    void pulse(){if(ValueAnimator.areAnimatorsEnabled()){press.cancel();glyphScale=.8f;press.setStartVelocity(2.2f).animateToFinalPosition(1);}}
    @Override protected void onDraw(Canvas canvas){
        int save=canvas.save();canvas.scale(glyphScale,glyphScale,getWidth()/2f,getHeight()/2f);
        Drawable current=getDrawable();
        if(previous!=null&&current!=null){int old=canvas.save();canvas.translate(getPaddingLeft(),getPaddingTop());canvas.concat(getImageMatrix());previous.setBounds(current.getBounds());previous.setAlpha(Math.round((1-blend)*255));previous.draw(canvas);canvas.restoreToCount(old);current.setAlpha(Math.round(blend*255));}
        super.onDraw(canvas);if(current!=null)current.setAlpha(255);canvas.restoreToCount(save);
    }
    @Override protected void onDetachedFromWindow(){press.cancel();if(swap!=null)swap.cancel();previous=null;blend=1;glyphScale=1;super.onDetachedFromWindow();}
}
