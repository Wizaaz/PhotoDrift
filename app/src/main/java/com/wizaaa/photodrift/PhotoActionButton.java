package com.wizaaa.photodrift;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Action hierarchy and release response use existing surfaces and transform properties only. */
final class PhotoActionButton extends LinearLayout {
    private final ImageView icon;
    private final int tint;
    private final boolean compact;
    private final float density;
    private final SpringAnimation springX,springY;
    private float lastProgress=-1;
    final String direction;

    PhotoActionButton(Context context){this(context,R.drawable.ic_next_photo,"下一张",AppAppearance.onSurface(context),"up",true);}

    PhotoActionButton(Context context,int drawable,String caption,int tint,String direction,boolean compact){
        super(context);this.direction=direction;this.compact=compact;
        density=getResources().getDisplayMetrics().density;
        boolean secondary=caption.equals("返回整理"),destructive=!compact&&caption.contains("回收");
        this.tint=compact?AppAppearance.accent(context):destructive?context.getColor(R.color.recycle):secondary?context.getColor(R.color.ink):tint;
        boolean decision=compact&&("left".equals(direction)||"right".equals(direction));
        int content=compact&&!decision?context.getColor(R.color.ink):destructive?context.getColor(R.color.recycle):secondary?context.getColor(R.color.ink):tint;
        setOrientation(HORIZONTAL);setGravity(Gravity.CENTER);setClickable(true);setFocusable(true);setPadding(dp(10),0,dp(10),0);
        setContentDescription(caption);setTooltipText(caption);
        float radius=dp(compact?24:26);
        GradientDrawable mask=new GradientDrawable();mask.setColor(Color.WHITE);mask.setCornerRadius(radius);
        if(compact){
            GradientDrawable circle=new GradientDrawable();circle.setCornerRadius(dp(decision?28:24));
            circle.setColor(decision?AppAppearance.surface(context):Color.TRANSPARENT);
            if(decision)circle.setStroke(dp(1),AppAppearance.edge(context));
            android.graphics.drawable.LayerDrawable centered=new android.graphics.drawable.LayerDrawable(new Drawable[]{circle});
            centered.setLayerSize(0,dp(decision?56:44),dp(decision?56:44));centered.setLayerGravity(0,Gravity.CENTER);
            GradientDrawable hitMask=new GradientDrawable();hitMask.setColor(Color.WHITE);hitMask.setCornerRadius(dp(decision?28:24));
            android.graphics.drawable.LayerDrawable maskLayer=new android.graphics.drawable.LayerDrawable(new Drawable[]{hitMask});maskLayer.setLayerSize(0,dp(decision?56:44),dp(decision?56:44));maskLayer.setLayerGravity(0,Gravity.CENTER);
            setBackground(new RippleDrawable(ColorStateList.valueOf((content&0xFFFFFF)|0x22000000),centered,maskLayer));
        }
        else {
            GradientDrawable fill=new GradientDrawable();fill.setColor(secondary?Color.TRANSPARENT:destructive?context.getColor(R.color.control_surface):AppAppearance.surface(context));fill.setCornerRadius(dp(26));
            if(!secondary)fill.setStroke(dp(1),destructive?(content&0xFFFFFF)|0x55000000:AppAppearance.edge(context));
            setBackground(new RippleDrawable(ColorStateList.valueOf((content&0xFFFFFF)|0x22000000),fill,mask));
        }
        icon=new ImageView(context);icon.setImageResource(drawable);icon.setImageTintList(ColorStateList.valueOf(content));
        int iconSize=dp(decision?26:22);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);addView(icon,new LayoutParams(iconSize,iconSize));
        String text=caption.equals("返回整理")?"返回":caption.equals("撤回这张")?"撤回":caption;
        if(caption.matches("回收\\d+张"))text=caption.substring(0,caption.length()-1);
        float fontScale=getResources().getConfiguration().fontScale;
        if(!compact&&(text.length()>2||fontScale>1.3f))icon.setVisibility(GONE);
        TextView label=new TextView(context);label.setText(text);
        label.setTextColor(content);label.setTextSize(14);label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        label.setSingleLine(false);label.setMaxLines(2);label.setGravity(Gravity.CENTER);label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if(!compact){LayoutParams lp=new LayoutParams(0,-2,1);if(icon.getVisibility()==VISIBLE)lp.setMarginStart(dp(7));addView(label,lp);}
        springX=iconSpring(DynamicAnimation.SCALE_X);springY=iconSpring(DynamicAnimation.SCALE_Y);
        setMinimumHeight(dp(52));setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(context,R.animator.button_press));
    }

    void feedback(float progress){
        if(!isEnabled())progress=0;
        progress=Math.max(0,Math.min(1,progress));if(Math.abs(progress-lastProgress)<.002f)return;lastProgress=progress;
        // The touch target and halo stay inside the padded row. Only the glyph moves.
        icon.setTranslationX(("left".equals(direction)?-1:"right".equals(direction)?1:0)*dp(2)*progress);
        icon.setTranslationY(("up".equals(direction)?-1:"down".equals(direction)?1:0)*dp(2)*progress);
        float scale=1+progress*.06f;
        if(springX.isRunning())springX.animateToFinalPosition(scale);else icon.setScaleX(scale);
        if(springY.isRunning())springY.animateToFinalPosition(scale);else icon.setScaleY(scale);
    }

    void confirm(){
        if(!android.animation.ValueAnimator.areAnimatorsEnabled()||icon.getVisibility()!=VISIBLE)return;
        float target=1+Math.max(0,lastProgress)*.06f;
        springX.cancel();springY.cancel();springX.getSpring().setFinalPosition(target);springY.getSpring().setFinalPosition(target);
        icon.setScaleX(.78f*target);icon.setScaleY(.78f*target);
        springX.setStartVelocity(2.6f).start();springY.setStartVelocity(2.6f).start();
    }

    private SpringAnimation iconSpring(DynamicAnimation.ViewProperty property){
        SpringAnimation animation=new SpringAnimation(icon,property,1);
        animation.setSpring(new SpringForce(1).setStiffness(750).setDampingRatio(.62f));return animation;
    }

    @Override protected void onDetachedFromWindow(){springX.cancel();springY.cancel();super.onDetachedFromWindow();}
    @Override public CharSequence getAccessibilityClassName(){return "android.widget.Button";}
    private int dp(float value){return Math.round(value*density);}

    int actionTint(){return tint;}
}
