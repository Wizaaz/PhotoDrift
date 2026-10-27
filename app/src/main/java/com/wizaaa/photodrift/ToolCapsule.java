package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Four permanent slots. Only paint and glyphs move; navigation never squeezes the header. */
final class ToolCapsule extends LinearLayout {
    private final FloatingSurface surface;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final SpringAnimation edge,press,slide,fade;
    private float reveal,compression,selection,selectionAlpha;
    private int mode=-1;
    private static FloatPropertyCompat<ToolCapsule> property(String name,int field){return new FloatPropertyCompat<>(name){
        @Override public float getValue(ToolCapsule view){return field==0?view.reveal:field==1?view.compression:field==2?view.selection:view.selectionAlpha;}
        @Override public void setValue(ToolCapsule view,float value){if(field==0)view.reveal=value;else if(field==1)view.compression=value;else if(field==2)view.selection=value;else view.selectionAlpha=value;view.paintState();}
    };}
    ToolCapsule(Context context){
        super(context);density=getResources().getDisplayMetrics().density;setGravity(Gravity.CENTER);surface=new FloatingSurface(context,24);setBackground(surface);setWillNotDraw(false);
        reveal=dp(48);surface.setLeftInset(reveal);
        edge=spring(property("capsuleEdge",0),520,.86f);press=spring(property("capsulePress",1),720,.72f);slide=spring(property("capsuleSelection",2),560,.86f);fade=spring(property("capsuleSelectionAlpha",3),650,1);
    }
    private SpringAnimation spring(FloatPropertyCompat<ToolCapsule> property,float stiffness,float damping){return new SpringAnimation(this,property).setSpring(new SpringForce().setStiffness(stiffness).setDampingRatio(damping));}
    void setMode(int next){
        if(mode==next)return;boolean initial=mode<0;mode=next;
        View overview=getChildAt(0);overview.setEnabled(next!=0);overview.setImportantForAccessibility(next==0?IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS:IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        overview.setVisibility(VISIBLE);
        float target=next==0?dp(48):0,center=dp(next==2?120:72);
        getChildAt(1).setSelected(next==1);getChildAt(2).setSelected(next==2);
        if(initial||!ValueAnimator.areAnimatorsEnabled()){
            edge.cancel();slide.cancel();fade.cancel();reveal=target;selection=center;selectionAlpha=next==0?0:1;paintState();return;
        }
        if(selectionAlpha<.01f)selection=center;
        edge.animateToFinalPosition(target);slide.animateToFinalPosition(center);fade.animateToFinalPosition(next==0?0:1);
    }
    private void paintState(){
        surface.setLeftInset(Math.max(-dp(1),Math.min(dp(49),reveal)));surface.setCompression(compression);
        if(getChildCount()>0){View overview=getChildAt(0);float amount=Math.max(0,Math.min(1,1-reveal/dp(48)));overview.setAlpha(amount);overview.setTranslationX(dp(8)*(1-amount));
            overview.setVisibility(mode==0&&amount<.002f?INVISIBLE:VISIBLE);}
        invalidate();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        boolean handled=super.dispatchTouchEvent(event);
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN&&handled)respond(1);
        else if(!handled||event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)respond(0);
        return handled;
    }
    private void respond(float target){if(ValueAnimator.areAnimatorsEnabled())press.animateToFinalPosition(target);else{press.cancel();compression=target;paintState();}}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float amount=Math.max(0,Math.min(1,selectionAlpha));if(amount<.002f)return;
        paint.setColor(AppAppearance.onSurface(getContext()));paint.setAlpha(Math.round(amount*28));float r=dp(20),cy=getHeight()/2f;canvas.drawRoundRect(selection-r,cy-r,selection+r,cy+r,r,r,paint);
    }
    float visualLeft(){return surface.leftInset();}
    @Override protected void onDetachedFromWindow(){edge.cancel();press.cancel();slide.cancel();fade.cancel();reveal=mode<=0?dp(48):0;compression=0;selection=dp(mode==2?120:72);selectionAlpha=mode<=0?0:1;paintState();super.onDetachedFromWindow();}
    private float dp(float value){return value*density;}
}
