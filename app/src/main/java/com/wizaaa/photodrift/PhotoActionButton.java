package com.wizaaa.photodrift;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Action hierarchy and release response use existing surfaces and transform properties only. */
final class PhotoActionButton extends LinearLayout {
    private final ImageView icon;
    private final boolean compact;
    private final boolean decision;
    private final int fill,outline,feedbackColor;
    private final Surface surface,mask;
    private final float density;
    private final SpringAnimation springX,springY,contour;
    private float emphasis;
    private float lastProgress=-1;
    final String direction;
    private static final FloatPropertyCompat<PhotoActionButton> EMPHASIS=new FloatPropertyCompat<>("contourEmphasis"){
        @Override public float getValue(PhotoActionButton view){return view.emphasis;}
        @Override public void setValue(PhotoActionButton view,float value){view.emphasis=value;view.surface.invalidateSelf();view.mask.invalidateSelf();}
    };

    PhotoActionButton(Context context){this(context,R.drawable.ic_next_photo,"下一张",AppAppearance.onSurface(context),"up",true);}

    PhotoActionButton(Context context,int drawable,String caption,int tint,String direction,boolean compact){
        super(context);this.direction=direction;this.compact=compact;
        density=getResources().getDisplayMetrics().density;
        boolean secondary=caption.equals("返回整理"),destructive=!compact&&caption.contains("回收");
        decision=compact&&("left".equals(direction)||"right".equals(direction));
        int content=compact&&!decision?context.getColor(R.color.ink):destructive?context.getColor(R.color.recycle):secondary?context.getColor(R.color.ink):tint;
        feedbackColor=content;
        fill=compact?(decision?AppAppearance.surface(context):Color.TRANSPARENT):secondary?Color.TRANSPARENT:destructive?context.getColor(R.color.control_surface):AppAppearance.surface(context);
        outline=compact?(decision?AppAppearance.edge(context):Color.TRANSPARENT):secondary?Color.TRANSPARENT:destructive?(content&0xFFFFFF)|0x55000000:AppAppearance.edge(context);
        setOrientation(HORIZONTAL);setGravity(Gravity.CENTER);setClickable(true);setFocusable(true);setPadding(dp(10),0,dp(10),0);
        setContentDescription(caption);setTooltipText(caption);
        surface=new Surface(false);mask=new Surface(true);
        setBackground(new RippleDrawable(ColorStateList.valueOf((content&0xFFFFFF)|0x22000000),surface,mask));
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
        contour=new SpringAnimation(this,EMPHASIS).setSpring(new SpringForce(0).setStiffness(560).setDampingRatio(.84f));
        setMinimumHeight(dp(52));setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(context,R.animator.button_press));
    }

    void feedback(float progress){
        if(!isEnabled())progress=0;
        progress=Math.max(0,Math.min(1,progress));if(Math.abs(progress-lastProgress)<.002f)return;lastProgress=progress;
        if(android.animation.ValueAnimator.areAnimatorsEnabled())contour.animateToFinalPosition(progress);
        else{contour.cancel();emphasis=progress;surface.invalidateSelf();mask.invalidateSelf();}
        // Keep the measured touch target fixed while its own contour and glyph respond.
        icon.setTranslationX(("left".equals(direction)?-1:"right".equals(direction)?1:0)*dp(2)*progress);
        icon.setTranslationY(("up".equals(direction)?-1:"down".equals(direction)?1:0)*dp(2)*progress);
        float scale=1+progress*.06f;
        if(springX.isRunning())springX.animateToFinalPosition(scale);else icon.setScaleX(scale);
        if(springY.isRunning())springY.animateToFinalPosition(scale);else icon.setScaleY(scale);
    }

    void confirm(){
        if(!android.animation.ValueAnimator.areAnimatorsEnabled()||icon.getVisibility()!=VISIBLE)return;
        contour.cancel();emphasis=Math.max(0,lastProgress)+.12f;contour.setStartVelocity(0).animateToFinalPosition(Math.max(0,lastProgress));
        float target=1+Math.max(0,lastProgress)*.06f;
        springX.cancel();springY.cancel();springX.getSpring().setFinalPosition(target);springY.getSpring().setFinalPosition(target);
        icon.setScaleX(.78f*target);icon.setScaleY(.78f*target);
        springX.setStartVelocity(2.6f).start();springY.setStartVelocity(2.6f).start();
    }

    private SpringAnimation iconSpring(DynamicAnimation.ViewProperty property){
        SpringAnimation animation=new SpringAnimation(icon,property,1);
        animation.setSpring(new SpringForce(1).setStiffness(750).setDampingRatio(.62f));return animation;
    }

    @Override protected void onDetachedFromWindow(){springX.cancel();springY.cancel();contour.cancel();emphasis=0;lastProgress=-1;icon.setScaleX(1);icon.setScaleY(1);icon.setTranslationX(0);icon.setTranslationY(0);super.onDetachedFromWindow();}
    @Override public CharSequence getAccessibilityClassName(){return "android.widget.Button";}
    private int dp(float value){return Math.round(value*density);}

    /** The surface and ripple mask share this exact geometry, including during motion. */
    private final class Surface extends Drawable {
        private final boolean isMask;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds=new RectF();
        private int opacity=255;
        Surface(boolean isMask){this.isMask=isMask;}
        @Override public void draw(Canvas canvas){
            float amount=Math.max(0,Math.min(1.12f,emphasis));
            android.graphics.Rect area=getBounds();
            if(compact){float side=Math.min(((decision?56:44)+4*amount)*density,Math.min(area.width(),area.height())-density*2);float cx=area.exactCenterX(),cy=area.exactCenterY();bounds.set(cx-side/2,cy-side/2,cx+side/2,cy+side/2);}
            else{float edge=density*.5f;bounds.set(area.left+edge,area.top+edge,area.right-edge,area.bottom-edge);}
            paint.setStyle(Paint.Style.FILL);
            if(isMask){color(Color.WHITE,255);drawShape(canvas);return;}
            if(compact&&!decision)color(feedbackColor,Math.round(Math.min(1,amount)*14));else color(fill,Color.alpha(fill));
            drawShape(canvas);
            int stroke=compact?decision?Math.max(Color.alpha(outline),Math.round(36+Math.min(1,amount)*112)):Math.round(Math.min(1,amount)*58):Color.alpha(outline);
            if(stroke>0){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(density);color(compact?feedbackColor:outline,stroke);drawShape(canvas);}
        }
        private void color(int color,int alpha){paint.setColor(color);paint.setAlpha(Math.round(alpha*opacity/255f));}
        private void drawShape(Canvas canvas){if(compact)canvas.drawCircle(bounds.centerX(),bounds.centerY(),bounds.width()/2,paint);else canvas.drawRoundRect(bounds,bounds.height()/2,bounds.height()/2,paint);}
        @Override public void setAlpha(int alpha){opacity=alpha;invalidateSelf();}
        @Override public int getAlpha(){return opacity;}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
