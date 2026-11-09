package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.IntConsumer;

/** Content-neutral sheet; the selected theme is reserved for actionable accents. */
final class PhotoMenu {
    static void show(Context context, View anchor, boolean mediaAccess, IntConsumer selected) {
        Activity activity=(Activity)context;Dialog dialog=PhotoSheet.create(activity);
        java.util.function.IntUnaryOperator dp=value->Math.round(value*context.getResources().getDisplayMetrics().density);
        LinearLayout rows=new LinearLayout(context);rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp.applyAsInt(20),dp.applyAsInt(24),dp.applyAsInt(20),dp.applyAsInt(16));
        TextView title=new TextView(context);title.setText("整理照片");title.setTextSize(22);title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));
        title.setTextColor(context.getColor(R.color.ink));title.setPadding(dp.applyAsInt(12),0,0,dp.applyAsInt(16));rows.addView(title);
        String[] labels={"选择照片","按相册整理","按时间整理","刷新相册","外观","免确认回收"};
        int[] actions={2,6,5,1,4,3};int[] icons={R.drawable.ic_photo,R.drawable.ic_album,R.drawable.ic_calendar,R.drawable.ic_refresh,R.drawable.ic_appearance,R.drawable.ic_trash};
        LinearLayout group=null;
        for(int i=0;i<labels.length;i++){
            if(i==0||i==4){group=new LinearLayout(context);group.setOrientation(LinearLayout.VERTICAL);group.setPadding(dp.applyAsInt(8),dp.applyAsInt(8),dp.applyAsInt(8),dp.applyAsInt(8));group.setBackground(new ContinuousCornerDrawable(context.getColor(R.color.sheet_group),dp.applyAsInt(32)));LinearLayout.LayoutParams groupLp=new LinearLayout.LayoutParams(-1,-2);if(i==4)groupLp.topMargin=dp.applyAsInt(10);rows.addView(group,groupLp);}
            int action=actions[i];Button row=new Button(context);row.setAllCaps(false);row.setText(labels[i]);row.setTextSize(16);
            row.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);row.setPadding(dp.applyAsInt(14),dp.applyAsInt(10),dp.applyAsInt(14),dp.applyAsInt(10));row.setMinHeight(dp.applyAsInt(52));
            row.setTextColor(context.getColor(R.color.ink));row.setCompoundDrawablePadding(dp.applyAsInt(16));
            android.graphics.drawable.Drawable icon=context.getDrawable(icons[i]).mutate();icon.setTint(context.getColor(R.color.ink));icon.setBounds(0,0,dp.applyAsInt(20),dp.applyAsInt(20));row.setCompoundDrawablesRelative(icon,null,null,null);
            if(action==3&&mediaAccess){android.graphics.drawable.Drawable check=context.getDrawable(R.drawable.ic_check).mutate();check.setTint(AppAppearance.accent(context));check.setBounds(0,0,dp.applyAsInt(20),dp.applyAsInt(20));row.setCompoundDrawablesRelative(icon,null,check,null);row.setSelected(true);row.setStateDescription("已开启");}
            ContinuousCornerDrawable mask=new ContinuousCornerDrawable(Color.WHITE,dp.applyAsInt(24));
            row.setBackground(new RippleDrawable(ColorStateList.valueOf((AppAppearance.accent(context)&0xFFFFFF)|0x16000000),null,mask));
            row.setOnClickListener(v->{if(action!=4&&action!=5&&action!=6)dialog.dismiss();selected.accept(action);});group.addView(row,new LinearLayout.LayoutParams(-1,-2));
        }
        ScrollView scroll=new ScrollView(context);scroll.setVerticalScrollBarEnabled(false);scroll.addView(rows);
        int width=Math.min(dp.applyAsInt(420),activity.getWindowManager().getCurrentWindowMetrics().getBounds().width()-dp.applyAsInt(24));
        rows.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        PhotoSheet.show(activity,dialog,scroll,rows.getMeasuredHeight());
    }
}
