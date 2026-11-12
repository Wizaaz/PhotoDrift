package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ImageView;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Four permanent slots. Only paint and glyphs move; navigation never squeezes the header. */
final class ToolCapsule extends LinearLayout {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path indicator=new Path();
    private final RectF indicatorBounds=new RectF();
    private final FloatingSurface tray;
    private final int toolInk, activeFill, activeInk;
    private final float density;
    private final SpringAnimation edge,slide,fade,lift;
    private float reveal,selection,selectionAlpha;
    private float pressAmount, pressX, pressY, pullX, pullY;
    private int pressPointer = -1;
    private int mode=-1;
    private static final FloatPropertyCompat<ToolCapsule> PRESS = new FloatPropertyCompat<>("press") {
        @Override public float getValue(ToolCapsule capsule) { return capsule.pressAmount; }
        @Override public void setValue(ToolCapsule capsule, float value) {
            capsule.pressAmount = value;
            capsule.invalidate();
        }
    };
    private static FloatPropertyCompat<ToolCapsule> property(String name,int field){return new FloatPropertyCompat<>(name){
        @Override public float getValue(ToolCapsule view){return field==0?view.reveal:field==1?view.selection:view.selectionAlpha;}
        @Override public void setValue(ToolCapsule view,float value){if(field==0)view.reveal=value;else if(field==1)view.selection=value;else view.selectionAlpha=value;view.paintState();}
    };}
    ToolCapsule(Context context){
        super(context);density=getResources().getDisplayMetrics().density;setGravity(Gravity.CENTER);setWillNotDraw(false);
        reveal=dp(46);
        int themeFill=AppAppearance.surface(context);
        int fill=context.getColor(R.color.header_controls);
        if (fill==Color.BLACK) fill=context.getColor(R.color.raised_surface);
        toolInk=context.getColor(R.color.ink);
        activeFill=fill==themeFill ? 0xFF242424 : themeFill;
        activeInk=fill==themeFill ? Color.WHITE : AppAppearance.onSurface(context);
        tray=new FloatingSurface(context,100,fill);
        tray.setLeftInset(reveal);
        setBackground(tray);
        edge=spring(property("overviewReveal",0),400,.66f);slide=spring(property("toolSelection",1),400,.73f);fade=spring(property("toolSelectionAlpha",2),520,1);
        // Prism TonalButtonGroup presses its shared surface as a unit.
        lift=spring(PRESS,311,.593f);
        lift.setMinimumVisibleChange(.002f);
    }
    private SpringAnimation spring(FloatPropertyCompat<ToolCapsule> property,float stiffness,float damping){return new SpringAnimation(this,property).setSpring(new SpringForce().setStiffness(stiffness).setDampingRatio(damping));}
    void setMode(int next){
        if(mode==next)return;boolean initial=mode<0;mode=next;
        View overview=getChildAt(0);overview.setEnabled(next!=0);overview.setImportantForAccessibility(next==0?IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS:IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        overview.setVisibility(VISIBLE);
        float target=next==0?dp(46):0,center=dp(next==2?115:69);
        getChildAt(1).setSelected(next==1);getChildAt(2).setSelected(next==2);
        updateIconTints();
        if(initial||!ValueAnimator.areAnimatorsEnabled()){
            edge.cancel();slide.cancel();fade.cancel();reveal=target;selection=center;selectionAlpha=next==0?0:1;paintState();return;
        }
        if(selectionAlpha<.01f)selection=center;
        edge.animateToFinalPosition(target);slide.animateToFinalPosition(center);fade.animateToFinalPosition(next==0?0:1);
    }
    private void paintState(){
        tray.setLeftInset(visualLeft());
        if(getChildCount()>0){
            View overview=getChildAt(0);
            float amount=Math.max(0,Math.min(1,1-reveal/dp(46)));
            overview.setAlpha(amount);
            overview.setTranslationX(dp(10)*(1-amount));
            overview.setScaleX(.82f+.18f*amount);
            overview.setScaleY(.82f+.18f*amount);
            overview.setVisibility(mode==0&&amount<.002f?INVISIBLE:VISIBLE);
        }
        invalidate();
    }

    private void updateIconTints() {
        for(int i=0;i<getChildCount();i++){
            boolean active=(mode==1&&i==1)||(mode==2&&i==2);
            View child=getChildAt(i);ImageView icon=child instanceof ImageView?(ImageView)child:child instanceof android.view.ViewGroup&&((android.view.ViewGroup)child).getChildCount()>0&&((android.view.ViewGroup)child).getChildAt(0) instanceof ImageView?(ImageView)((android.view.ViewGroup)child).getChildAt(0):null;
            if(icon!=null)icon.setImageTintList(ColorStateList.valueOf(active?activeInk:toolInk));
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && ValueAnimator.areAnimatorsEnabled()
                && event.getX() >= visualLeft()) {
            pressPointer = event.getPointerId(0);
            pressX = event.getX();
            pressY = event.getY();
            pullX = pullY = 0;
            lift.animateToFinalPosition(1);
        } else if (action == MotionEvent.ACTION_MOVE && pressPointer != -1) {
            int index = event.findPointerIndex(pressPointer);
            if (index >= 0) {
                pullX = dp(3) * (float) Math.tanh((event.getX(index) - pressX) / dp(30));
                pullY = dp(2) * (float) Math.tanh((event.getY(index) - pressY) / dp(24));
                invalidate();
            }
        }
        boolean handled = super.dispatchTouchEvent(event);
        if (pressPointer != -1 && (!handled || action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_POINTER_UP
                && event.getPointerId(event.getActionIndex()) == pressPointer)) {
            pressPointer = -1;
            lift.animateToFinalPosition(0);
        }
        return handled;
    }

    @Override public void draw(Canvas canvas) {
        if (Math.abs(pressAmount) < .002f) {
            super.draw(canvas);
            return;
        }
        int save = canvas.save();
        canvas.translate(pullX * pressAmount, (pullY - dp(1)) * pressAmount);
        canvas.scale(1 + .044f * pressAmount, 1 + .073f * pressAmount,
                (visualLeft() + getWidth()) / 2f, getHeight() / 2f);
        super.draw(canvas);
        canvas.restoreToCount(save);
    }
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float amount=Math.max(0,Math.min(1,selectionAlpha));if(amount<.002f)return;
        paint.setColor(activeFill);paint.setAlpha(Math.round(amount*255));float r=dp(19),cy=getHeight()/2f;
        indicatorBounds.set(selection-r,cy-r,selection+r,cy+r);
        ContinuousCorner.set(indicator,indicatorBounds,r);
        canvas.drawPath(indicator,paint);
    }
    float visualLeft(){return Math.max(-dp(1),Math.min(dp(49),reveal));}
    @Override protected void onDetachedFromWindow(){edge.cancel();slide.cancel();fade.cancel();lift.cancel();pressPointer=-1;pressAmount=0;reveal=mode<=0?dp(46):0;selection=dp(mode==2?115:69);selectionAlpha=mode<=0?0:1;paintState();super.onDetachedFromWindow();}
    private float dp(float value){return value*density;}
}
