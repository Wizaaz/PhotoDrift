package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.graphics.Color;


import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.text.DateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.function.BiConsumer;

final class DateRangeDialog {
    static void show(Activity activity,BiConsumer<Long,Long> selected){
        Calendar end=Calendar.getInstance();midnight(end);Calendar start=(Calendar)end.clone();start.set(Calendar.DAY_OF_MONTH,1);
        java.util.function.IntUnaryOperator dp=n->Math.round(n*activity.getResources().getDisplayMetrics().density);
        Dialog dialog=PhotoSheet.create(activity);LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp.applyAsInt(24),dp.applyAsInt(24),dp.applyAsInt(24),dp.applyAsInt(20));
        TextView title=text(activity,"按时间整理",22);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);body.addView(title);
        DateFormat format=DateFormat.getDateInstance(DateFormat.MEDIUM,Locale.CHINA);
        for(int i=0;i<2;i++){
            Calendar date=i==0?start:end;String caption=i==0?"开始日期":"结束日期";
            TextView field=text(activity,activity.getString(R.string.date_range_field,caption,format.format(date.getTime())),16);field.setMinHeight(dp.applyAsInt(56));field.setGravity(Gravity.CENTER_VERTICAL);field.setPadding(dp.applyAsInt(16),dp.applyAsInt(12),dp.applyAsInt(16),dp.applyAsInt(12));field.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x16000000),new ContinuousCornerDrawable(activity.getColor(R.color.sheet_group),dp.applyAsInt(ContinuousCorner.LARGE)),null));field.setClickable(true);field.setFocusable(true);field.setContentDescription(caption+"，"+format.format(date.getTime()));
            field.setOnClickListener(v->{
                boolean dark=(activity.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
                ContextThemeWrapper themed=new ContextThemeWrapper(activity,dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert);
                DatePickerDialog picker=new DatePickerDialog(themed,(view,year,month,day)->{date.set(year,month,day);midnight(date);field.setText(activity.getString(R.string.date_range_field,caption,format.format(date.getTime())));field.setContentDescription(caption+"，"+format.format(date.getTime()));},date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH));picker.show();
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp.applyAsInt(16);body.addView(field,lp);
        }
        TextView add=text(activity,"加入整理",16);add.setGravity(Gravity.CENTER);add.setMinHeight(dp.applyAsInt(52));add.setTextColor(AppAppearance.onSurface(activity));add.setBackground(new FloatingSurface(activity,ContinuousCorner.FULL));add.setClickable(true);add.setFocusable(true);
        add.setOnClickListener(v->{if(start.after(end)){Toast.makeText(activity,"开始日期不能晚于结束日期",Toast.LENGTH_SHORT).show();return;}Calendar exclusive=(Calendar)end.clone();exclusive.add(Calendar.DAY_OF_MONTH,1);dialog.dismiss();selected.accept(start.getTimeInMillis(),exclusive.getTimeInMillis());});
        LinearLayout.LayoutParams addLp=new LinearLayout.LayoutParams(-1,-2);addLp.topMargin=dp.applyAsInt(24);body.addView(add,addLp);
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);scroll.addView(body);
        int width=Math.min(dp.applyAsInt(420),activity.getWindowManager().getCurrentWindowMetrics().getBounds().width()-dp.applyAsInt(24));
        body.measure(android.view.View.MeasureSpec.makeMeasureSpec(width,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));
        PhotoSheet.show(activity,dialog,scroll,body.getMeasuredHeight());
    }
    private static void midnight(Calendar date){date.set(Calendar.HOUR_OF_DAY,0);date.set(Calendar.MINUTE,0);date.set(Calendar.SECOND,0);date.set(Calendar.MILLISECOND,0);}
    private static TextView text(Activity activity,String value,int size){TextView text=new TextView(activity);text.setText(value);text.setTextSize(size);text.setTextColor(activity.getColor(R.color.ink));return text;}
}
