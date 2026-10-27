package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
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
        Dialog dialog=new Dialog(activity);LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp.applyAsInt(24),dp.applyAsInt(24),dp.applyAsInt(24),dp.applyAsInt(20));
        TextView title=text(activity,"按时间整理",20);body.addView(title);
        DateFormat format=DateFormat.getDateInstance(DateFormat.MEDIUM,Locale.getDefault());
        for(int i=0;i<2;i++){
            Calendar date=i==0?start:end;String caption=i==0?"开始日期":"结束日期";
            TextView field=text(activity,activity.getString(R.string.date_range_field,caption,format.format(date.getTime())),16);field.setTextColor(AppAppearance.onSurface(activity));field.setPadding(dp.applyAsInt(16),dp.applyAsInt(12),dp.applyAsInt(16),dp.applyAsInt(12));field.setBackground(new FloatingSurface(activity,18));field.setClickable(true);field.setFocusable(true);field.setContentDescription(caption+"，"+format.format(date.getTime()));
            field.setOnClickListener(v->{
                boolean dark=(activity.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
                ContextThemeWrapper themed=new ContextThemeWrapper(activity,dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert);
                DatePickerDialog picker=new DatePickerDialog(themed,(view,year,month,day)->{date.set(year,month,day);midnight(date);field.setText(activity.getString(R.string.date_range_field,caption,format.format(date.getTime())));field.setContentDescription(caption+"，"+format.format(date.getTime()));},date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH));picker.show();
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp.applyAsInt(16);body.addView(field,lp);
        }
        TextView add=text(activity,"加入整理",16);add.setGravity(Gravity.CENTER);add.setMinHeight(dp.applyAsInt(52));add.setTextColor(AppAppearance.onSurface(activity));add.setBackground(new FloatingSurface(activity,26));add.setClickable(true);add.setFocusable(true);
        add.setOnClickListener(v->{if(start.after(end)){Toast.makeText(activity,"开始日期不能晚于结束日期",Toast.LENGTH_SHORT).show();return;}Calendar exclusive=(Calendar)end.clone();exclusive.add(Calendar.DAY_OF_MONTH,1);dialog.dismiss();selected.accept(start.getTimeInMillis(),exclusive.getTimeInMillis());});
        LinearLayout.LayoutParams addLp=new LinearLayout.LayoutParams(-1,-2);addLp.topMargin=dp.applyAsInt(24);body.addView(add,addLp);
        RoundedFrame surface=new RoundedFrame(activity,28);surface.setBackgroundColor(activity.getColor(R.color.raised_surface));surface.setClipToOutline(true);android.widget.ScrollView scroll=new android.widget.ScrollView(activity);scroll.addView(body);surface.addView(scroll);dialog.setContentView(surface);dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));dialog.show();dialog.getWindow().setLayout(Math.min(dp.applyAsInt(380),activity.getWindowManager().getCurrentWindowMetrics().getBounds().width()-dp.applyAsInt(40)),-2);
    }
    private static void midnight(Calendar date){date.set(Calendar.HOUR_OF_DAY,0);date.set(Calendar.MINUTE,0);date.set(Calendar.SECOND,0);date.set(Calendar.MILLISECOND,0);}
    private static TextView text(Activity activity,String value,int size){TextView text=new TextView(activity);text.setText(value);text.setTextSize(size);text.setTextColor(activity.getColor(R.color.ink));return text;}
}
