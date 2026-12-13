package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import java.util.function.IntConsumer;

/** Compact connected choices with one continuous-corner selection that springs between stable slots. */
final class SegmentedControl extends LinearLayout {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final RectF selectedBounds=new RectF();
    private final float density;
    private final SpringAnimation slide;
    private float selectionCenter, stretch;
    private int selection,accent,onAccent;
    private IntConsumer listener;
    private static final FloatPropertyCompat<SegmentedControl> CENTER=new FloatPropertyCompat<>("segmentCenter"){
        @Override public float getValue(SegmentedControl view){return view.selectionCenter;}
        @Override public void setValue(SegmentedControl view,float value){view.selectionCenter=value;view.updateLabels();view.invalidate();}
    };

    SegmentedControl(Context context,String[] labels,int selected,IntConsumer listener){
        super(context);density=getResources().getDisplayMetrics().density;selection=selected;this.listener=listener;
        setOrientation(HORIZONTAL);setGravity(Gravity.CENTER);setPadding(dp(4),dp(4),dp(4),dp(4));setWillNotDraw(false);
        setBackground(new ContinuousCornerDrawable(context.getColor(R.color.sheet_group),dp(ContinuousCorner.FULL)));
        slide=new SpringAnimation(this,CENTER).setSpring(new SpringForce().setStiffness(400).setDampingRatio(.78f));
        slide.setMinimumVisibleChange(.2f);
        slide.addUpdateListener((anim, position, velocity) -> {
            stretch = dp(9) * (float)Math.tanh(Math.abs(velocity)/(1600*density));
            invalidate();
        });
        slide.addEndListener((anim,canceled,value,velocity) -> { stretch = 0; invalidate(); });
        for(int i=0;i<labels.length;i++){
            int index=i;TextView option=new TextView(context);option.setText(labels[i]);option.setTextSize(14);option.setGravity(Gravity.CENTER);option.setMinHeight(dp(40));option.setClickable(true);option.setFocusable(true);
            ContinuousCornerDrawable mask=new ContinuousCornerDrawable(android.graphics.Color.WHITE,dp(ContinuousCorner.FULL));option.setBackground(new RippleDrawable(ColorStateList.valueOf((context.getColor(R.color.ink)&0xFFFFFF)|0x18000000),null,mask));
            option.setOnClickListener(v->setSelection(index,true));addView(option,new LayoutParams(0,dp(40),1));
        }
        setAccentColors(AppAppearance.surface(context),AppAppearance.onSurface(context));updateLabels();
    }

    void setAccentColors(int accent, int onAccent) {
        // A white thumb on the white tray would erase the current mode.
        this.accent = accent == getContext().getColor(R.color.sheet_group)
                ? getContext().getColor(R.color.dock_lens) : accent;
        this.onAccent = onAccent;
        updateLabels();
        invalidate();
    }
    void setSelection(int value,boolean animate){
        if(value<0||value>=getChildCount())return;boolean changed=selection!=value;selection=value;updateLabels();
        float target=centerOf(value);if(!animate||!isLaidOut()||!ValueAnimator.areAnimatorsEnabled()){slide.cancel();selectionCenter=target;updateLabels();invalidate();}else slide.animateToFinalPosition(target);
        if(changed&&listener!=null)listener.accept(value);
    }
    int selection(){return selection;}
    private void updateLabels() {
        for (int i=0; i<getChildCount(); i++) {
            TextView option = (TextView)getChildAt(i);
            option.setSelected(i==selection);
            boolean covered = option.getWidth()==0 ? i==selection :
                    Math.abs(centerOf(i)-selectionCenter) <= option.getWidth()/2f;
            int ink = covered ? onAccent : getContext().getColor(R.color.ink);
            if (option.getCurrentTextColor()!=ink) option.setTextColor(ink);
        }
    }
    private float centerOf(int index){View child=getChildAt(index);return child==null?getWidth()/2f:(child.getLeft()+child.getRight())/2f;}
    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom) {
        super.onLayout(changed,left,top,right,bottom);
        if (!slide.isRunning()) selectionCenter = centerOf(selection);
        updateLabels();
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getChildCount()==0) return;
        float half = getChildAt(selection).getWidth()/2f + stretch;
        float inset = dp(4) + stretch*.12f;
        selectedBounds.set(Math.max(dp(2),selectionCenter-half),inset,
                Math.min(getWidth()-dp(2),selectionCenter+half),getHeight()-inset);
        ContinuousCorner.set(path,selectedBounds,selectedBounds.height()/2f);
        paint.setColor(accent);
        canvas.drawPath(path,paint);
    }
    @Override protected void onDetachedFromWindow(){slide.cancel();super.onDetachedFromWindow();}
    private int dp(float value){return Math.round(value*density);}
}
