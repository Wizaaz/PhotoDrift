package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import java.util.function.IntConsumer;

final class PhotoMenu {
    static void show(Context context, View anchor, boolean mediaAccess, IntConsumer selected) {
        float density = context.getResources().getDisplayMetrics().density;
        java.util.function.IntUnaryOperator dp = value -> Math.round(value * density);
        RoundedFrame surface = new RoundedFrame(context, 20);
        surface.setBackground(shape(AppAppearance.surface(context), dp.applyAsInt(20)));
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp.applyAsInt(8), dp.applyAsInt(8), dp.applyAsInt(8), dp.applyAsInt(8));
        android.widget.ScrollView scroll=new android.widget.ScrollView(context);scroll.addView(rows);surface.addView(scroll);
        PopupWindow window = new PopupWindow(surface, dp.applyAsInt(232), -2, true);
        window.setBackgroundDrawable(shape(AppAppearance.surface(context), dp.applyAsInt(20)));
        window.setElevation(dp.applyAsInt(12));
        window.setOutsideTouchable(true);
        if (ValueAnimator.areAnimatorsEnabled()) window.setAnimationStyle(R.style.PhotoMenuMotion);
        String[] labels = {"刷新相册", "选择照片", "免确认回收", "外观", "按时间整理"};
        for (int index = 0; index < labels.length; index++) {
            int action = index + 1;
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp.applyAsInt(16), 0, dp.applyAsInt(8), 0);
            row.setBackground(new RippleDrawable(ColorStateList.valueOf((AppAppearance.onSurface(context)&0xFFFFFF)|0x22000000), null, shape(Color.WHITE, dp.applyAsInt(12))));
            TextView text = new TextView(context);
            text.setText(labels[index]); text.setTextSize(15); text.setTextColor(AppAppearance.onSurface(context));
            row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
            if (action == 3) {
                CheckBox check = new CheckBox(context);
                check.setChecked(mediaAccess); check.setClickable(false); check.setFocusable(false);
                check.setButtonTintList(ColorStateList.valueOf(AppAppearance.onSurface(context)));
                row.addView(check, new LinearLayout.LayoutParams(dp.applyAsInt(40), dp.applyAsInt(48)));
            }
            row.setOnClickListener(view -> { window.dismiss(); selected.accept(action); });
            rows.addView(row, new LinearLayout.LayoutParams(-1, dp.applyAsInt(48)));
        }
        window.setHeight(Math.min(dp.applyAsInt(256),window.getMaxAvailableHeight(anchor,dp.applyAsInt(8))));
        window.showAsDropDown(anchor, 0, dp.applyAsInt(8), Gravity.END);
    }

    private static GradientDrawable shape(int color, int radius) {
        GradientDrawable shape = new GradientDrawable(); shape.setColor(color); shape.setCornerRadius(radius); return shape;
    }
}
