package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.widget.LinearLayout;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Four stable targets share a single spring-driven, softly stretching selection surface. */
final class ActionDock extends LinearLayout {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF selection=new RectF();
    private final float density;
    private float center,energy,targetCenter;
    private int tint;
    private boolean compactActions;
    private String caption="";
    private ValueAnimator colorMotion;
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
        super(context);density=getResources().getDisplayMetrics().density;tint=AppAppearance.onSurface(context);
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
            targetCenter=next;int color=target.actionTint();
            if(color!=tint&&(colorMotion==null||!colorMotion.isRunning()||color!=targetTint)){
                if(colorMotion!=null)colorMotion.cancel();targetTint=color;
                if(!ValueAnimator.areAnimatorsEnabled())tint=color;
                else{colorMotion=ValueAnimator.ofArgb(tint,color);colorMotion.setDuration(140);colorMotion.addUpdateListener(a->{tint=(int)a.getAnimatedValue();invalidate();});colorMotion.start();}
            }
            if(ValueAnimator.areAnimatorsEnabled())slide.animateToFinalPosition(next);else{slide.cancel();center=next;}
        }
        float amount=Math.max(0,Math.min(1,progress));
        if(ValueAnimator.areAnimatorsEnabled())breathe.animateToFinalPosition(amount);else{breathe.cancel();energy=amount;invalidate();}
    }
    private int targetTint;
    void confirm(){if(ValueAnimator.areAnimatorsEnabled()){breathe.cancel();energy=1.13f;breathe.setStartVelocity(0).animateToFinalPosition(1);}}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);float amount=Math.max(0,Math.min(1.12f,energy));if(amount<.002f)return;
        float stretch=Math.min(dp(14),Math.abs(targetCenter-center)*.22f);
        float half=dp(compactActions?31:25)+stretch,cy=(getHeight()+getPaddingTop()-getPaddingBottom())/2f,h=dp(compactActions?31:22)*(1+(amount-1)*.06f);
        selection.set(center-half,cy-h,center+half,cy+h);
        paint.setStyle(Paint.Style.FILL);paint.setColor(tint);paint.setAlpha(Math.round(Math.min(1,amount)*35));
        canvas.drawRoundRect(selection,dp(23),dp(23),paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(density*.65f);paint.setAlpha(Math.round(Math.min(1,amount)*72));
        canvas.drawRoundRect(selection,dp(23),dp(23),paint);
        if(compactActions){
            paint.setStyle(Paint.Style.FILL);paint.setColor(getContext().getColor(R.color.ink));
            paint.setAlpha(Math.round(Math.min(1,amount)*255));paint.setTextSize(dp(12));paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(caption,Math.max(dp(26),Math.min(getWidth()-dp(26),center)),dp(13),paint);
        }
    }
    @Override protected void onDetachedFromWindow(){slide.cancel();breathe.cancel();if(colorMotion!=null)colorMotion.cancel();super.onDetachedFromWindow();}
    private int dp(float value){return Math.round(value*density);}
}
