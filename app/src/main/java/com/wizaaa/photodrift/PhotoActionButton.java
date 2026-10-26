package com.wizaaa.photodrift;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.LinearGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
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
    private final GradientDrawable fill=new GradientDrawable();
    private final ImageView icon;
    private final int base,tint;
    private final boolean compact,primary;
    private final float density;
    private final SpringAnimation springX,springY;
    private float lastProgress=-1;
    private ActionHalo halo;
    final String direction;

    PhotoActionButton(Context context){this(context,R.drawable.ic_next,"下一张",context.getColor(R.color.ink),"left",true);}

    PhotoActionButton(Context context,int drawable,String caption,int tint,String direction,boolean compact){
        super(context);this.tint=tint;this.direction=direction;this.compact=compact;
        primary=!compact&&(caption.equals("收藏")||caption.equals("选择照片"));
        density=getResources().getDisplayMetrics().density;
        base=compact?Color.TRANSPARENT:primary?tint:context.getColor(R.color.raised_surface);
        int content=primary?context.getColor(R.color.on_favorite):tint;
        setOrientation(HORIZONTAL);setGravity(Gravity.CENTER);setClickable(true);setFocusable(true);setPadding(dp(10),0,dp(10),0);
        setContentDescription(caption);setTooltipText(caption);
        float radius=dp(compact?24:18);fill.setColor(base);fill.setCornerRadius(radius);
        if(!compact&&!primary)fill.setStroke(Math.max(1,Math.round(density*.65f)),context.getColor(R.color.control_outline));
        GradientDrawable mask=new GradientDrawable();mask.setColor(Color.WHITE);mask.setCornerRadius(radius);
        if(compact){halo=new ActionHalo(tint,false);setBackground(new RippleDrawable(ColorStateList.valueOf((content&0xFFFFFF)|0x18000000),halo,new ActionHalo(Color.WHITE,true)));}
        else setBackground(new RippleDrawable(ColorStateList.valueOf((content&0xFFFFFF)|0x18000000),fill,mask));
        icon=new ImageView(context);icon.setImageResource(drawable);icon.setImageTintList(ColorStateList.valueOf(content));
        int iconSize=dp(compact&&("up".equals(direction)||"down".equals(direction))?26:24);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);addView(icon,new LayoutParams(iconSize,iconSize));
        TextView label=new TextView(context);label.setText(caption.equals("返回整理")?"返回":caption.equals("撤回这张")?"撤回":caption);
        label.setTextColor(content);label.setTextSize(14);label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        label.setSingleLine(true);label.setEllipsize(android.text.TextUtils.TruncateAt.END);label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if(!compact&&getResources().getConfiguration().fontScale>1.6f){icon.setVisibility(GONE);if(caption.contains("回收"))label.setText("回收");else if(caption.equals("取消收藏"))label.setText("取消");}
        if(!compact){LayoutParams lp=new LayoutParams(-2,-2);lp.setMarginStart(dp(7));addView(label,lp);}
        springX=iconSpring(DynamicAnimation.SCALE_X);springY=iconSpring(DynamicAnimation.SCALE_Y);
        setMinimumHeight(dp(52));setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(context,R.animator.button_press));
    }

    void feedback(float progress){
        if(!isEnabled())progress=0;
        progress=Math.max(0,Math.min(1,progress));if(Math.abs(progress-lastProgress)<.002f)return;lastProgress=progress;
        if(compact){halo.progress=progress;halo.invalidateSelf();}
        else{
            float amount=progress*.10f;int target=primary?Color.WHITE:tint;
            fill.setColor(Color.rgb(Math.round(Color.red(base)*(1-amount)+Color.red(target)*amount),Math.round(Color.green(base)*(1-amount)+Color.green(target)*amount),Math.round(Color.blue(base)*(1-amount)+Color.blue(target)*amount)));
        }
        // The touch target and halo stay inside the padded row. Only the glyph moves.
        icon.setTranslationY(-dp(2)*progress);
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

    /** Fixed circular feedback inside an invisible touch target; never stretches into a pill. */
    private final class ActionHalo extends Drawable {
        final int color;final boolean mask;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF ring=new RectF();
        LinearGradient surface;
        float progress;
        ActionHalo(int color,boolean mask){this.color=color;this.mask=mask;}
        private float radius(){return Math.max(0,Math.min(dp(24),Math.min(getBounds().width(),getBounds().height())/2f-dp(3)));}
        @Override protected void onBoundsChange(Rect bounds){
            if(!mask){float y=bounds.exactCenterY(),r=radius();if(r>0)surface=new LinearGradient(0,y-r,0,y+r,
                    (color&0xFFFFFF)|0x1C000000,(color&0xFFFFFF)|0x0A000000,Shader.TileMode.CLAMP);}
        }
        @Override public void draw(Canvas canvas){
            float x=getBounds().exactCenterX(),y=getBounds().exactCenterY(),radius=radius();
            paint.setStyle(Paint.Style.FILL);paint.setColor(color);paint.setShader(mask?null:surface);paint.setAlpha(mask?255:Math.round(progress*255));
            canvas.drawCircle(x,y,radius,paint);
            paint.setShader(null);
            if(!mask&&progress>0){
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(density*1.5f);paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setAlpha(Math.round(progress*26));canvas.drawCircle(x,y,radius,paint);
                paint.setAlpha(Math.round(progress*230));ring.set(x-radius,y-radius,x+radius,y+radius);
                if(progress>=.999f)canvas.drawCircle(x,y,radius,paint);else canvas.drawArc(ring,-90,360*progress,false,paint);
            }
        }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { }
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
