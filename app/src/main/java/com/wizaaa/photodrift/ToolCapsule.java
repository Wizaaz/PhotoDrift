package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ImageView;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Four permanent slots. Only paint and glyphs move; navigation never squeezes the header. */
final class ToolCapsule extends LinearLayout {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final SpringAnimation edge,slide,fade;
    private float reveal,selection,selectionAlpha;
    private int mode=-1;
    private static FloatPropertyCompat<ToolCapsule> property(String name,int field){return new FloatPropertyCompat<>(name){
        @Override public float getValue(ToolCapsule view){return field==0?view.reveal:field==1?view.selection:view.selectionAlpha;}
        @Override public void setValue(ToolCapsule view,float value){if(field==0)view.reveal=value;else if(field==1)view.selection=value;else view.selectionAlpha=value;view.paintState();}
    };}
    ToolCapsule(Context context){
        super(context);density=getResources().getDisplayMetrics().density;setGravity(Gravity.CENTER);setWillNotDraw(false);
        reveal=dp(46);
        edge=spring(property("overviewReveal",0),430,.84f);slide=spring(property("toolSelection",1),400,.78f);fade=spring(property("toolSelectionAlpha",2),520,1);
    }
    private SpringAnimation spring(FloatPropertyCompat<ToolCapsule> property,float stiffness,float damping){return new SpringAnimation(this,property).setSpring(new SpringForce().setStiffness(stiffness).setDampingRatio(damping));}
    void setMode(int next){
        if(mode==next)return;boolean initial=mode<0;mode=next;
        View overview=getChildAt(0);overview.setEnabled(next!=0);overview.setImportantForAccessibility(next==0?IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS:IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        overview.setVisibility(VISIBLE);
        float target=next==0?dp(46):0,center=dp(next==2?115:69);
        getChildAt(1).setSelected(next==1);getChildAt(2).setSelected(next==2);
        if(initial||!ValueAnimator.areAnimatorsEnabled()){
            edge.cancel();slide.cancel();fade.cancel();reveal=target;selection=center;selectionAlpha=next==0?0:1;paintState();return;
        }
        if(selectionAlpha<.01f)selection=center;
        edge.animateToFinalPosition(target);slide.animateToFinalPosition(center);fade.animateToFinalPosition(next==0?0:1);
    }
    private void paintState(){
        if(getChildCount()>0){View overview=getChildAt(0);float amount=Math.max(0,Math.min(1,1-reveal/dp(46)));overview.setAlpha(amount);overview.setTranslationX(dp(8)*(1-amount));
            overview.setVisibility(mode==0&&amount<.002f?INVISIBLE:VISIBLE);}
        for(int i=0;i<getChildCount();i++){
            boolean active=(mode==1&&i==1)||(mode==2&&i==2);
            View child=getChildAt(i);ImageView icon=child instanceof ImageView?(ImageView)child:child instanceof android.view.ViewGroup&&((android.view.ViewGroup)child).getChildCount()>0&&((android.view.ViewGroup)child).getChildAt(0) instanceof ImageView?(ImageView)((android.view.ViewGroup)child).getChildAt(0):null;
            if(icon!=null)icon.setImageTintList(ColorStateList.valueOf(active?AppAppearance.onSurface(getContext()):getContext().getColor(R.color.ink)));
        }
        invalidate();
    }
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float amount=Math.max(0,Math.min(1,selectionAlpha));if(amount<.002f)return;
        paint.setColor(AppAppearance.surface(getContext()));paint.setAlpha(Math.round(amount*255));float r=dp(19),cy=getHeight()/2f;android.graphics.RectF selected=new android.graphics.RectF(selection-r,cy-r,selection+r,cy+r);android.graphics.Path path=new android.graphics.Path();ContinuousCorner.set(path,selected,r);canvas.drawPath(path,paint);
    }
    float visualLeft(){return Math.max(-dp(1),Math.min(dp(49),reveal));}
    @Override protected void onDetachedFromWindow(){edge.cancel();slide.cancel();fade.cancel();reveal=mode<=0?dp(46):0;selection=dp(mode==2?115:69);selectionAlpha=mode<=0?0:1;paintState();super.onDetachedFromWindow();}
    private float dp(float value){return value*density;}
}
