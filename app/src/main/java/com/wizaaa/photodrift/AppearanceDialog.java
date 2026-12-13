package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class AppearanceDialog {
    static void show(Activity activity) {
        Dialog dialog=PhotoSheet.create(activity);
        java.util.function.IntUnaryOperator dp=n->Math.round(n*activity.getResources().getDisplayMetrics().density);
        android.graphics.Rect bounds=activity.getWindowManager().getCurrentWindowMetrics().getBounds();
        boolean landscape=bounds.width()>bounds.height();int columns=landscape?5:3;
        int[] selectedMode={AppAppearance.preferences(activity).getInt("mode",0)};
        int[] selectedAccent={AppAppearance.selection(activity)};

        LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp.applyAsInt(20),dp.applyAsInt(24),dp.applyAsInt(20),dp.applyAsInt(8));
        TextView title=text(activity,"外观",22,true);title.setPadding(dp.applyAsInt(4),0,0,dp.applyAsInt(18));content.addView(title);

        content.addView(section(activity,"界面"));
        SegmentedControl modes=new SegmentedControl(activity,new String[]{"跟随系统","浅色","深色"},selectedMode[0],value->selectedMode[0]=value);
        content.addView(modes,new LinearLayout.LayoutParams(-1,dp.applyAsInt(48)));

        TextView colorLabel=section(activity,"主题色");colorLabel.setPadding(dp.applyAsInt(4),dp.applyAsInt(22),0,dp.applyAsInt(10));content.addView(colorLabel);
        LinearLayout palette=new LinearLayout(activity);palette.setOrientation(LinearLayout.VERTICAL);palette.setPadding(dp.applyAsInt(8),dp.applyAsInt(10),dp.applyAsInt(8),dp.applyAsInt(10));
        palette.setBackground(new ContinuousCornerDrawable(activity.getColor(R.color.sheet_group),dp.applyAsInt(ContinuousCorner.CARD)));

        int count=AppAppearance.themeCount();TextView[] swatches=new TextView[count];LinearLayout[] tiles=new LinearLayout[count];
        TextView done=text(activity,"完成",16,true);done.setGravity(Gravity.CENTER);done.setMinHeight(dp.applyAsInt(52));done.setClickable(true);done.setFocusable(true);
        ContinuousCornerDrawable doneFill=new ContinuousCornerDrawable(AppAppearance.surface(activity),dp.applyAsInt(ContinuousCorner.FULL));
        done.setBackground(new RippleDrawable(ColorStateList.valueOf(0x26FFFFFF),doneFill,new ContinuousCornerDrawable(Color.WHITE,dp.applyAsInt(ContinuousCorner.FULL))));

        Runnable refresh=()->{
            int choice=selectedAccent[0],surface=AppAppearance.surface(activity,choice),onSurface=AppAppearance.onSurface(activity,choice);
            for(int n=0;n<count;n++){boolean active=n==choice;swatches[n].setText(active?"✓":"");tiles[n].setSelected(active);}
            modes.setAccentColors(surface,onSurface);modes.setSelection(selectedMode[0],false);
            doneFill.setColor(surface);done.setTextColor(onSurface);
        };

        for(int row=0;row<(count+columns-1)/columns;row++){
            LinearLayout colors=new LinearLayout(activity);colors.setBaselineAligned(false);
            for(int column=0;column<columns;column++){
                int index=row*columns+column;if(index>=count){colors.addView(new View(activity),new LinearLayout.LayoutParams(0,1,1));continue;}
                LinearLayout tile=new LinearLayout(activity);tiles[index]=tile;tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(Gravity.CENTER);tile.setMinimumHeight(dp.applyAsInt(76));tile.setPadding(0,dp.applyAsInt(4),0,dp.applyAsInt(4));
                TextView swatch=new TextView(activity);swatches[index]=swatch;swatch.setTextColor(AppAppearance.onSurface(activity,index));swatch.setTextSize(20);swatch.setGravity(Gravity.CENTER);swatch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                ContinuousCornerDrawable sample=new ContinuousCornerDrawable(AppAppearance.surface(activity,index),dp.applyAsInt(ContinuousCorner.FULL));sample.setStroke(dp.applyAsInt(1),(AppAppearance.onSurface(activity,index)&0xFFFFFF)|0x24000000);swatch.setBackground(sample);
                tile.addView(swatch,new LinearLayout.LayoutParams(dp.applyAsInt(44),dp.applyAsInt(44)));
                TextView name=text(activity,AppAppearance.themeName(index),13,false);name.setGravity(Gravity.CENTER);name.setPadding(0,dp.applyAsInt(6),0,0);name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);tile.addView(name);
                tile.setContentDescription(AppAppearance.themeName(index));tile.setClickable(true);tile.setFocusable(true);
                tile.setBackground(new RippleDrawable(ColorStateList.valueOf((activity.getColor(R.color.ink)&0xFFFFFF)|0x14000000),null,new ContinuousCornerDrawable(Color.WHITE,dp.applyAsInt(ContinuousCorner.LARGE))));
                tile.setOnClickListener(v->{selectedAccent[0]=index;refresh.run();});colors.addView(tile,new LinearLayout.LayoutParams(0,-2,1));
            }
            palette.addView(colors);
        }
        content.addView(palette);refresh.run();
        done.setOnClickListener(v->{AppAppearance.save(activity,selectedMode[0],selectedAccent[0]);dialog.dismiss();activity.recreate();});

        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);scroll.addView(content);panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout footer=new LinearLayout(activity);footer.setPadding(dp.applyAsInt(20),dp.applyAsInt(8),dp.applyAsInt(20),dp.applyAsInt(20));footer.addView(done,new LinearLayout.LayoutParams(-1,-2));panel.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        int width = Math.min(dp.applyAsInt(420), bounds.width() - dp.applyAsInt(24));
        int exact = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
        int wrap = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        content.measure(exact, wrap);
        footer.measure(exact, wrap);
        PhotoSheet.show(activity,dialog,panel,content.getMeasuredHeight()+footer.getMeasuredHeight());
    }

    private static TextView section(Activity activity,String value){TextView view=text(activity,value,13,false);view.setTextColor(activity.getColor(R.color.secondary_ink));view.setPadding(dp(activity,4),0,0,dp(activity,10));return view;}
    private static TextView text(Activity activity,String value,int size,boolean emphasized){TextView view=new TextView(activity);view.setText(value);view.setTextSize(size);view.setTextColor(activity.getColor(R.color.ink));if(emphasized)view.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return view;}
    private static int dp(Activity activity,float value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
}
