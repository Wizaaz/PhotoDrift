package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.io.File;
import java.io.FileOutputStream;

/** Regressions for a single pointer moving out, across diagonals, and back without lifting. */
final class SwipeCardChecks {
    private final Instrumentation test;
    private Activity activity;
    private SwipeCard card;
    private View originalRoot;
    private long downTime;
    private int clicks, swipes, passed;
    private boolean blockRight;

    private SwipeCardChecks(Instrumentation test) { this.test = test; }
    static void run(Instrumentation test) { new SwipeCardChecks(test).run(); }

    private void run() {
        Bundle result = new Bundle(); int code = Activity.RESULT_CANCELED;
        try {
            activity = test.startActivitySync(new Intent(test.getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            test.runOnMainSync(() -> {
                originalRoot = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
                card = new SwipeCard(activity);
                card.setBackgroundColor(ThemeTokens.SURFACE);
                card.setOnClickListener(v -> clicks++);
                card.setListener(new SwipeCard.Listener() {
                    @Override public boolean canSwipe(String direction) { return !blockRight || !"right".equals(direction); }
                    @Override public String caption(String direction) { return direction; }
                    @Override public int color(String direction) { return ThemeTokens.TEXT; }
                    @Override public int icon(String direction) { return R.drawable.ic_next; }
                    @Override public void onDrag(String direction, float progress) { }
                    @Override public void onSwipe(String direction) { swipes++; }
                });
                activity.setContentView(card);
            });
            test.waitForIdleSync();
            begin(); move(240,250); float[] a = pose(); move(250,240); float[] b = pose();
            require(Math.hypot(b[0]-a[0], b[1]-a[1]) <= 18,
                    "diagonal boundary is continuous: ("+a[0]+","+a[1]+") -> ("+b[0]+","+b[1]+")");
            cancel();
            reset(); blockRight = true;
            begin(); move(250,240); a=pose(); move(240,250); b=pose();
            require(Math.hypot(b[0]-a[0], b[1]-a[1]) <= 18, "blocked direction does not change the other axis gain");
            cancel(); blockRight = false;
            reset(); begin(); move(180,220); move(4,3); move(0,0); b=pose();
            require(Math.hypot(b[0], b[1]) < .5, "pointer return reaches center before lifting");
            up(0,0); test.waitForIdleSync();
            require(clicks == 0 && swipes == 0, "return-and-release neither clicks nor commits");
            reset();
            test.runOnMainSync(() -> { card.setTranslationX(120); card.setTranslationY(90); card.setRotation(2); card.setScaleX(.985f); card.setScaleY(.985f); });
            begin(); move(40,30); b=pose();
            require(Math.abs(b[0]-160)<.5 && Math.abs(b[1]-120)<.5 && Math.abs(b[2]-2)<1,
                    "catching a returning card preserves its pose and follows only new finger movement");
            cancel();
            liveReturn();
            result.putString("stream", passed+" swipe checks passed\n"); code=Activity.RESULT_OK;
        } catch (Throwable error) { result.putString("stream", android.util.Log.getStackTraceString(error)); }
        finally { if (activity != null) test.runOnMainSync(() -> activity.finish()); }
        test.finish(code,result);
    }

    private void reset() { test.runOnMainSync(() -> { card.reveal(); clicks=0; swipes=0; }); }
    private void begin() { downTime=SystemClock.uptimeMillis(); event(MotionEvent.ACTION_DOWN,0,0); }
    private void move(float x,float y) { event(MotionEvent.ACTION_MOVE,x,y); }
    private void up(float x,float y) { event(MotionEvent.ACTION_UP,x,y); }
    private void cancel() { event(MotionEvent.ACTION_CANCEL,0,0); }
    private void event(int action,float x,float y) {
        test.runOnMainSync(() -> {
            MotionEvent e=MotionEvent.obtain(downTime,SystemClock.uptimeMillis(),action,450+x,600+y,0);
            card.onTouchEvent(e); e.recycle();
        });
    }
    private float[] pose() {
        float[] result=new float[3];
        test.runOnMainSync(() -> { result[0]=card.getTranslationX(); result[1]=card.getTranslationY(); result[2]=card.getRotation(); });
        return result;
    }
    private void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); passed++; }

    private void liveReturn() throws Exception {
        test.runOnMainSync(() -> activity.setContentView(originalRoot)); test.waitForIdleSync(); SystemClock.sleep(600);
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("canvas"); field.setAccessible(true);
        SwipeCard actual=(SwipeCard)field.get(activity);
        Instrumentation.ActivityMonitor monitor=test.addMonitor(PhotoViewerActivity.class.getName(),null,false);
        int[] position=new int[2]; test.runOnMainSync(() -> actual.getLocationOnScreen(position));
        float x=position[0]+actual.getWidth()/2f, y=position[1]+actual.getHeight()/2f;
        long start=SystemClock.uptimeMillis();
        inject(start,MotionEvent.ACTION_DOWN,x,y);
        float[][] path={{120,130},{220,230},{240,250},{250,240},{180,170},{60,50},{4,3},{0,0}};
        float previousX=0,previousY=0,oldX=0,oldY=0;
        for(float[] point:path) {
            inject(start,MotionEvent.ACTION_MOVE,x+point[0],y+point[1]);
            float[] current=new float[2]; test.runOnMainSync(() -> { current[0]=actual.getTranslationX(); current[1]=actual.getTranslationY(); });
            if(Math.hypot(current[0]-previousX,current[1]-previousY)>Math.hypot(point[0]-oldX,point[1]-oldY)*1.2+2)
                throw new AssertionError("live card jumps farther than the pointer");
            previousX=current[0]; previousY=current[1]; oldX=point[0]; oldY=point[1]; SystemClock.sleep(40);
            if(point[0]==240 && point[1]==250) screenshot("return-dragged.png");
        }
        if(Math.hypot(previousX,previousY)>.5) throw new AssertionError("live card did not follow pointer to center");
        screenshot("return-centered.png");
        inject(start,MotionEvent.ACTION_UP,x,y); test.waitForIdleSync(); SystemClock.sleep(250);
        require(monitor.getHits()==0,"live out-and-back stays continuous and never opens details"); test.removeMonitor(monitor);
    }
    private void inject(long start,int action,float x,float y) {
        MotionEvent event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x,y,0);
        test.sendPointerSync(event); event.recycle();
    }
    private void screenshot(String name) throws Exception {
        Bitmap bitmap=test.getUiAutomation().takeScreenshot();
        try(FileOutputStream output=new FileOutputStream(new File(test.getTargetContext().getExternalFilesDir(null),name))) {
            bitmap.compress(Bitmap.CompressFormat.PNG,100,output);
        } finally { bitmap.recycle(); }
    }
}
