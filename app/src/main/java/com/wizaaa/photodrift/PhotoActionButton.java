package com.wizaaa.photodrift;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Compact, stable action surface; gesture feedback never asks the photo deck to relayout. */
final class PhotoActionButton extends LinearLayout {
    private final GradientDrawable fill = new GradientDrawable();
    private final ImageView icon;
    private final TextView label;
    private final int base, tint;
    private final float density;
    private float lastProgress=-1;
    final String direction;

    PhotoActionButton(Context context) { this(context,R.drawable.ic_next,"下一张",context.getColor(R.color.ink),"left",true); }

    PhotoActionButton(Context context, int drawable, String caption, int tint, String direction, boolean compact) {
        super(context);this.tint=tint;this.direction=direction;
        density=getResources().getDisplayMetrics().density;
        base=context.getColor(R.color.control_surface);
        setOrientation(HORIZONTAL);setGravity(Gravity.CENTER);setClickable(true);setFocusable(true);setPadding(dp(10),0,dp(10),0);
        setContentDescription(caption);setTooltipText(caption);
        fill.setColor(base);fill.setCornerRadius(dp(16));
        GradientDrawable mask=new GradientDrawable();mask.setColor(Color.WHITE);mask.setCornerRadius(dp(16));
        setBackground(new RippleDrawable(ColorStateList.valueOf((tint&0xFFFFFF)|0x20000000),fill,mask));
        icon=new ImageView(context);icon.setImageResource(drawable);icon.setImageTintList(ColorStateList.valueOf(tint));
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(icon,new LayoutParams(dp(22),dp(22)));
        label=new TextView(context);label.setText(caption.equals("返回整理")?"返回":caption.equals("撤回这张")?"撤回":caption);label.setTextColor(tint);label.setTextSize(14);
        if(!compact && getResources().getConfiguration().fontScale>1.6f) {
            icon.setVisibility(GONE);
            if(caption.contains("回收"))label.setText("回收");
            else if(caption.equals("取消收藏"))label.setText("取消");
        }
        label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if(!compact){LayoutParams lp=new LayoutParams(-2,-2);lp.setMarginStart(dp(6));addView(label,lp);}
        setMinimumHeight(dp(52));
        setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(context,R.animator.button_press));
    }
    void feedback(float progress) {
        if(!isEnabled())progress=0;
        progress=Math.max(0,Math.min(1,progress));if(Math.abs(progress-lastProgress)<.002f)return;lastProgress=progress;
        float amount=progress*.2f;
        int color=Color.rgb(Math.round(Color.red(base)*(1-amount)+Color.red(tint)*amount),
                Math.round(Color.green(base)*(1-amount)+Color.green(tint)*amount),Math.round(Color.blue(base)*(1-amount)+Color.blue(tint)*amount));
        fill.setColor(color);setTranslationY(-dp(3)*progress);setScaleX(1+progress*.025f);setScaleY(getScaleX());
    }
    @Override public CharSequence getAccessibilityClassName(){return "android.widget.Button";}
    private int dp(float value){return Math.round(value*density);}
}
