package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.widget.LinearLayout;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Stable actions own their feedback surfaces; only the transient caption travels between them. */
final class ActionDock extends LinearLayout {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private float center,energy;
    private boolean compactActions;
    private String caption="";
    private final SpringAnimation slide,breathe;
    private static final FloatPropertyCompat<ActionDock> CENTER=new FloatPropertyCompat<>("selectionCenter"){
        @Override public float getValue(ActionDock dock){return dock.center;}
        @Override public void setValue(ActionDock dock,float value){dock.center=value;dock.invalidate();}
    };
    private static final FloatPropertyCompat<ActionDock> ENERGY=new FloatPropertyCompat<>("selectionEnergy"){
        @Override public float getValue(ActionDock dock){return dock.energy;}
        @Override public void setValue(ActionDock dock,float value){dock.energy=value;dock.invalidate();}
    };
    ActionDock(Context context){
        super(context);density=getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);setGravity(Gravity.CENTER);setPadding(dp(4),dp(20),dp(4),dp(4));
        setClipChildren(false);setClipToPadding(false);setWillNotDraw(false);
        slide=new SpringAnimation(this,CENTER).setSpring(new SpringForce().setStiffness(520).setDampingRatio(.82f));
        breathe=new SpringAnimation(this,ENERGY).setSpring(new SpringForce().setStiffness(560).setDampingRatio(.88f));
    }
    void setCompactActions(boolean value){compactActions=value;invalidate();}
    void feedback(String direction,float progress){
        PhotoActionButton target=null;
        for(int i=0;i<getChildCount();i++){PhotoActionButton item=(PhotoActionButton)getChildAt(i);if(item.direction.equals(direction)&&item.isEnabled())target=item;}
        if(target==null)progress=0;
        if(target!=null&&progress>0){
            caption=target.getContentDescription().toString();
            float next=target.getLeft()+target.getWidth()/2f;
            if(energy<.015f){slide.cancel();center=next;}
            if(ValueAnimator.areAnimatorsEnabled())slide.animateToFinalPosition(next);else{slide.cancel();center=next;}
        }
        float amount=Math.max(0,Math.min(1,progress));
        for(int i=0;i<getChildCount();i++){PhotoActionButton item=(PhotoActionButton)getChildAt(i);item.feedback(item==target?amount:0);}
        if(ValueAnimator.areAnimatorsEnabled())breathe.animateToFinalPosition(amount);else{breathe.cancel();energy=amount;invalidate();}
    }
    void confirm(){if(ValueAnimator.areAnimatorsEnabled()){breathe.cancel();energy=1.13f;breathe.setStartVelocity(0).animateToFinalPosition(1);}}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);float amount=Math.max(0,Math.min(1.12f,energy));if(amount<.002f)return;
        if(compactActions){
            paint.setStyle(Paint.Style.FILL);paint.setColor(getContext().getColor(R.color.ink));
            paint.setAlpha(Math.round(Math.min(1,amount)*255));paint.setTextSize(dp(12));paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(caption,Math.max(dp(26),Math.min(getWidth()-dp(26),center)),dp(13),paint);
        }
    }
    @Override protected void onDetachedFromWindow(){slide.cancel();breathe.cancel();energy=0;super.onDetachedFromWindow();}
    private int dp(float value){return Math.round(value*density);}
}
