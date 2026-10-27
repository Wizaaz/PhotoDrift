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
        android.graphics.Rect bounds=activity.getWindowManager().getCurrentWindowMetrics().getBounds();
        boolean landscape=bounds.width()>bounds.height();int columns=landscape?5:3;
        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp.applyAsInt(24),dp.applyAsInt(24),dp.applyAsInt(24),dp.applyAsInt(8));
        TextView title=text(activity,"外观",20);title.setPadding(0,0,0,dp.applyAsInt(12));content.addView(title);
        RadioGroup modes=new RadioGroup(activity);String[] labels={"跟随系统","浅色","深色"};
        modes.setOrientation(landscape?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        for(int i=0;i<labels.length;i++){
            RadioButton option=new RadioButton(activity);option.setId(View.generateViewId());option.setText(labels[i]);
            option.setTextSize(16);option.setTextColor(activity.getColor(R.color.ink));
            option.setButtonTintList(ColorStateList.valueOf(AppAppearance.accent(activity)));option.setMinHeight(dp.applyAsInt(50));
            RadioGroup.LayoutParams optionLp=new RadioGroup.LayoutParams(landscape?0:-1,-2);if(landscape)optionLp.weight=1;
            modes.addView(option,optionLp);if(i==AppAppearance.preferences(activity).getInt("mode",0))modes.check(option.getId());
        }
        content.addView(modes);
        TextView subtitle=text(activity,"主题色",14);subtitle.setPadding(0,dp.applyAsInt(20),0,dp.applyAsInt(12));content.addView(subtitle);
        TextView done=text(activity,"完成",16);done.setGravity(Gravity.CENTER);done.setMinHeight(dp.applyAsInt(52));
        done.setTextColor(AppAppearance.onSurface(activity));done.setClickable(true);done.setFocusable(true);
        GradientDrawable doneFill=new GradientDrawable();doneFill.setColor(AppAppearance.surface(activity));doneFill.setCornerRadius(dp.applyAsInt(26));
        doneFill.setStroke(dp.applyAsInt(1),(AppAppearance.onSurface(activity)&0xFFFFFF)|0x24000000);
        done.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x26FFFFFF),doneFill,null));
        int count=AppAppearance.themeCount();int[] selected={AppAppearance.selection(activity)};
        TextView[] swatches=new TextView[count];LinearLayout[] tiles=new LinearLayout[count];
        for(int row=0;row<(count+columns-1)/columns;row++){
            LinearLayout colors=new LinearLayout(activity);colors.setBaselineAligned(false);
            for(int column=0;column<columns;column++){
                int index=row*columns+column;if(index>=count){colors.addView(new View(activity),new LinearLayout.LayoutParams(0,1,1));continue;}
                LinearLayout tile=new LinearLayout(activity);tiles[index]=tile;tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(Gravity.CENTER);
                tile.setMinimumHeight(dp.applyAsInt(76));tile.setPadding(0,dp.applyAsInt(4),0,dp.applyAsInt(4));
                TextView swatch=new TextView(activity);swatches[index]=swatch;swatch.setTextColor(AppAppearance.onSurface(activity,index));
                swatch.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,20);swatch.setGravity(Gravity.CENTER);
                swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                GradientDrawable sample=new GradientDrawable();sample.setCornerRadius(dp.applyAsInt(20));sample.setColor(AppAppearance.surface(activity,index));
                sample.setStroke(dp.applyAsInt(1),(AppAppearance.onSurface(activity,index)&0xFFFFFF)|0x24000000);swatch.setBackground(sample);
                tile.addView(swatch,new LinearLayout.LayoutParams(dp.applyAsInt(64),dp.applyAsInt(40)));
                TextView name=text(activity,AppAppearance.themeName(index),14);name.setGravity(Gravity.CENTER);name.setPadding(0,dp.applyAsInt(6),0,0);
                name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);tile.addView(name);
                tile.setContentDescription(AppAppearance.themeName(index));tile.setClickable(true);tile.setFocusable(true);
                tile.setOnClickListener(v->{
                    selected[0]=index;
                    for(int n=0;n<count;n++){swatches[n].setText(n==index?"✓":"");tiles[n].setSelected(n==index);}
                    doneFill.setColor(AppAppearance.surface(activity,index));done.setTextColor(AppAppearance.onSurface(activity,index));
                    doneFill.setStroke(dp.applyAsInt(1),(AppAppearance.onSurface(activity,index)&0xFFFFFF)|0x24000000);
                    for(int n=0;n<3;n++)((RadioButton)modes.getChildAt(n)).setButtonTintList(ColorStateList.valueOf(AppAppearance.accent(activity,index)));
                });
                colors.addView(tile,new LinearLayout.LayoutParams(0,-2,1));
            }
            content.addView(colors);
        }
        tiles[selected[0]].performClick();
        done.setOnClickListener(v->{int mode=0;for(int i=0;i<3;i++)if(modes.getChildAt(i).getId()==modes.getCheckedRadioButtonId())mode=i;
            AppAppearance.save(activity,mode,selected[0]);dialog.dismiss();activity.recreate();});
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(false);scroll.addView(content);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=new LinearLayout(activity);footer.setPadding(dp.applyAsInt(24),dp.applyAsInt(8),dp.applyAsInt(24),dp.applyAsInt(20));
        footer.addView(done,new LinearLayout.LayoutParams(-1,-2));panel.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        RoundedFrame surface=new RoundedFrame(activity,28);surface.setBackgroundColor(activity.getColor(R.color.raised_surface));surface.setClipToOutline(true);surface.addView(panel);
        dialog.setContentView(surface);dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));dialog.show();
        android.graphics.Insets bars=activity.getWindowManager().getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
        int available=Math.max(dp.applyAsInt(180),bounds.height()-bars.top-bars.bottom-dp.applyAsInt(32));
        float fontScale=activity.getResources().getConfiguration().fontScale;
        int extraRows=Math.max(0,(count+columns-1)/columns-(9+columns-1)/columns);
        dialog.getWindow().setLayout(Math.min(dp.applyAsInt(landscape?640:380),bounds.width()-bars.left-bars.right-dp.applyAsInt(40)),Math.min(available,dp.applyAsInt(Math.round(610+extraRows*80+Math.max(0,fontScale-1)*160))));
    }
    private static TextView text(Activity activity,String value,int size){TextView view=new TextView(activity);view.setText(value);view.setTextSize(size);view.setTextColor(activity.getColor(R.color.ink));return view;}
}
