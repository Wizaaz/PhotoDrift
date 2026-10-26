package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

final class AppearanceDialog {
    static void show(Activity activity) {
        Dialog dialog=new Dialog(activity);
        java.util.function.IntUnaryOperator dp=n->Math.round(n*activity.getResources().getDisplayMetrics().density);
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp.applyAsInt(24),dp.applyAsInt(24),dp.applyAsInt(24),dp.applyAsInt(16));
        TextView title=text(activity,"外观",20);title.setPadding(0,0,0,dp.applyAsInt(12));content.addView(title);
        RadioGroup modes=new RadioGroup(activity);String[] labels={"跟随系统","浅色","深色"};
        for(int i=0;i<labels.length;i++){
            RadioButton option=new RadioButton(activity);option.setId(View.generateViewId());option.setText(labels[i]);option.setTextSize(16);option.setTextColor(activity.getColor(R.color.ink));
            option.setButtonTintList(ColorStateList.valueOf(AppAppearance.accent(activity)));option.setMinHeight(dp.applyAsInt(50));modes.addView(option);
            if(i==AppAppearance.preferences(activity).getInt("mode",0))modes.check(option.getId());
        }
        content.addView(modes);TextView subtitle=text(activity,"主题色",14);subtitle.setPadding(0,dp.applyAsInt(20),0,dp.applyAsInt(12));content.addView(subtitle);
        LinearLayout colors=new LinearLayout(activity);int[] selected={AppAppearance.preferences(activity).getInt("accent",0)};String[] names={"蓝色","薄荷","紫色"};TextView[] swatches=new TextView[3];
        for(int i=0;i<3;i++){
            int index=i;LinearLayout column=new LinearLayout(activity);column.setOrientation(LinearLayout.VERTICAL);column.setGravity(Gravity.CENTER);column.setMinimumHeight(dp.applyAsInt(76));
            TextView swatch=new TextView(activity);swatch.setTextColor(AppAppearance.accent(activity,i));swatch.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,20);swatch.setGravity(Gravity.CENTER);swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            GradientDrawable sample=new GradientDrawable();sample.setCornerRadius(dp.applyAsInt(20));sample.setColor(AppAppearance.surface(activity,i));sample.setStroke(dp.applyAsInt(1),(AppAppearance.accent(activity,i)&0xFFFFFF)|0x38000000);swatch.setBackground(sample);
            column.addView(swatch,new LinearLayout.LayoutParams(dp.applyAsInt(64),dp.applyAsInt(40)));swatches[i]=swatch;
            TextView name=text(activity,names[i],14);name.setGravity(Gravity.CENTER);name.setPadding(0,dp.applyAsInt(6),0,0);column.addView(name);
            column.setContentDescription(names[i]);column.setClickable(true);column.setFocusable(true);
            column.setOnClickListener(v->{selected[0]=index;for(int n=0;n<3;n++){swatches[n].setText(n==index?"✓":"");((View)swatches[n].getParent()).setSelected(n==index);}});
            colors.addView(column,new LinearLayout.LayoutParams(0,-2,1));
        }
        colors.getChildAt(selected[0]).performClick();content.addView(colors);
        TextView done=text(activity,"完成",16);int accent=AppAppearance.accent(activity);done.setTextColor(Color.luminance(accent)>.4?Color.BLACK:Color.WHITE);done.setGravity(Gravity.CENTER);done.setMinHeight(dp.applyAsInt(52));done.setClickable(true);done.setFocusable(true);
        GradientDrawable doneFill=new GradientDrawable();doneFill.setColor(accent);doneFill.setCornerRadius(dp.applyAsInt(26));
        done.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x26FFFFFF),doneFill,null));
        done.setOnClickListener(v->{int mode=0;for(int i=0;i<3;i++)if(modes.getChildAt(i).getId()==modes.getCheckedRadioButtonId())mode=i;AppAppearance.save(activity,mode,selected[0]);dialog.dismiss();activity.recreate();});
        LinearLayout.LayoutParams doneLp=new LinearLayout.LayoutParams(-1,-2);doneLp.topMargin=dp.applyAsInt(14);content.addView(done,doneLp);
        ScrollView scroll=new ScrollView(activity);scroll.addView(content);RoundedFrame surface=new RoundedFrame(activity,28);surface.setBackgroundColor(activity.getColor(R.color.raised_surface));surface.setClipToOutline(true);surface.addView(scroll);
        dialog.setContentView(surface);dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));dialog.show();
        dialog.getWindow().setLayout(Math.min(dp.applyAsInt(380),activity.getWindowManager().getCurrentWindowMetrics().getBounds().width()-dp.applyAsInt(40)),-2);
    }
    private static TextView text(Activity activity,String value,int size){TextView view=new TextView(activity);view.setText(value);view.setTextSize(size);view.setTextColor(activity.getColor(R.color.ink));return view;}
}
