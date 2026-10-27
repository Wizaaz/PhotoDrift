package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

/** A bounded floating sheet. Window insets remain owned by the dialog decor. */
final class PhotoSheet {
    private PhotoSheet() { }
    static void show(Activity activity, Dialog dialog, android.view.View content, int desiredHeight) {
        float density=activity.getResources().getDisplayMetrics().density;
        android.graphics.Rect bounds=activity.getWindowManager().getCurrentWindowMetrics().getBounds();
        android.graphics.Insets bars=activity.getWindowManager().getCurrentWindowMetrics().getWindowInsets()
                .getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        RoundedFrame surface=new RoundedFrame(activity,28);surface.setBackgroundColor(activity.getColor(R.color.raised_surface));
        surface.setClipToOutline(true);surface.addView(content,new FrameLayout.LayoutParams(-1,-1));dialog.setContentView(surface);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if(android.animation.ValueAnimator.areAnimatorsEnabled())dialog.getWindow().setWindowAnimations(R.style.PhotoMenuMotion);
        dialog.getWindow().setDimAmount(.24f);dialog.show();
        boolean dark=(activity.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int lightBars=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        dialog.getWindow().getInsetsController().setSystemBarsAppearance(dark?0:lightBars,lightBars);
        int maxHeight=Math.max(1,bounds.height()-bars.top-bars.bottom-Math.round(32*density));
        int height=desiredHeight<0?desiredHeight:Math.min(desiredHeight,maxHeight);
        dialog.getWindow().setLayout(Math.min(Math.round(420*density),bounds.width()-bars.left-bars.right-Math.round(24*density)),height);
        WindowManager.LayoutParams params=dialog.getWindow().getAttributes();params.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;
        params.y=Math.round(12*density);dialog.getWindow().setAttributes(params);
    }
}
