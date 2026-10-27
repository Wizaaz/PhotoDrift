package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** One stable window/scrim per flow. Internal transitions animate paint, never window geometry. */
final class PhotoSheet {
    private static final WeakHashMap<Activity,WeakReference<Host>> active=new WeakHashMap<>();
    private PhotoSheet() { }
    static Dialog create(Activity activity){Host host=host(activity);return host!=null&&host.dialog.isShowing()?host.dialog:new Dialog(activity);}
    private static Host host(Activity activity){WeakReference<Host> reference=active.get(activity);return reference==null?null:reference.get();}
    static void show(Activity activity,Dialog dialog,View content,int desiredHeight){
        float density=activity.getResources().getDisplayMetrics().density;
        android.graphics.Rect bounds=activity.getWindowManager().getCurrentWindowMetrics().getBounds();
        android.graphics.Insets bars=activity.getWindowManager().getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        int maxHeight=Math.max(1,bounds.height()-bars.top-bars.bottom-Math.round(32*density));
        int height=desiredHeight<0?maxHeight:Math.min(desiredHeight,maxHeight);
        Host existing=host(activity);
        if(existing!=null&&existing.dialog==dialog&&dialog.isShowing()){existing.replace(content,height,true);return;}
        Host surface=new Host(activity,dialog);surface.replace(content,height,false);dialog.setContentView(surface);active.put(activity,new WeakReference<>(surface));
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));dialog.getWindow().setDimAmount(.24f);
        dialog.getWindow().setLayout(Math.min(Math.round(420*density),bounds.width()-bars.left-bars.right-Math.round(24*density)),maxHeight);
        WindowManager.LayoutParams params=dialog.getWindow().getAttributes();params.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;params.y=Math.round(12*density);dialog.getWindow().setAttributes(params);
        dialog.getWindow().setWindowAnimations(ValueAnimator.areAnimatorsEnabled()?R.style.PhotoMenuMotion:0);
        dialog.setOnDismissListener(d->{surface.stop();if(host(activity)==surface)active.remove(activity);});dialog.show();
        boolean dark=(activity.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int lightBars=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        dialog.getWindow().getInsetsController().setSystemBarsAppearance(dark?0:lightBars,lightBars);
    }
    private static final class Host extends FrameLayout {
        final Dialog dialog;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);final RectF body=new RectF();final Path clip=new Path();final float radius;
        float visualHeight;View current;ValueAnimator motion;
        Host(Activity activity,Dialog dialog){super(activity);this.dialog=dialog;radius=28*getResources().getDisplayMetrics().density;paint.setColor(activity.getColor(R.color.raised_surface));setWillNotDraw(false);}
        void replace(View next,int height,boolean animate){
            stop();View previous=current;current=next;addView(next,new FrameLayout.LayoutParams(-1,height,Gravity.BOTTOM));
            if(!animate||!ValueAnimator.areAnimatorsEnabled()){if(previous!=null)removeView(previous);visualHeight=height;invalidate();return;}
            float from=visualHeight;next.setAlpha(0);motion=ValueAnimator.ofFloat(0,1);motion.setDuration(220);motion.setInterpolator(new android.view.animation.PathInterpolator(.2f,0,0,1));
            motion.addUpdateListener(a->{float t=(float)a.getAnimatedValue();visualHeight=from+(height-from)*t;next.setAlpha(t);next.setTranslationX(16*getResources().getDisplayMetrics().density*(1-t));if(previous!=null){previous.setAlpha(1-t);previous.setTranslationX(-8*getResources().getDisplayMetrics().density*t);}invalidate();});
            motion.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator animation){if(animation==motion){if(previous!=null)removeView(previous);motion=null;next.setAlpha(1);next.setTranslationX(0);visualHeight=height;invalidate();}}});motion.start();
        }
        void stop(){if(motion!=null){motion.end();motion=null;}}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);body.set(0,Math.max(0,getHeight()-visualHeight),getWidth(),getHeight());clip.reset();clip.addRoundRect(body,radius,radius,Path.Direction.CW);canvas.drawRoundRect(body,radius,radius,paint);}
        @Override protected void dispatchDraw(Canvas canvas){int save=canvas.save();canvas.clipPath(clip);super.dispatchDraw(canvas);canvas.restoreToCount(save);}
        @Override public boolean dispatchTouchEvent(MotionEvent event){if(event.getActionMasked()==MotionEvent.ACTION_DOWN){stop();if(event.getY()<getHeight()-visualHeight){dialog.dismiss();return true;}}return super.dispatchTouchEvent(event);}
        @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
    }
}
