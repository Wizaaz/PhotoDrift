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
    private boolean blockRight, blockAll;

    private SwipeCardChecks(Instrumentation test) { this.test = test; }
    static void run(Instrumentation test) { new SwipeCardChecks(test).run(); }

    private void run() {
        Bundle result = new Bundle(); int code = Activity.RESULT_CANCELED;
        try {
            activity = test.startActivitySync(new Intent(test.getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForPhoto();
            test.runOnMainSync(() -> {
                originalRoot = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
                card = new SwipeCard(activity);
                card.setBackgroundColor(ThemeTokens.SURFACE);
                card.setOnClickListener(v -> clicks++);
                card.setListener(new SwipeCard.Listener() {
                    @Override public boolean canSwipe(String direction) { return !blockAll && (!blockRight || !"right".equals(direction)); }
                    @Override public String caption(String direction) { return direction; }
                    @Override public int color(String direction) { return ThemeTokens.TEXT; }
                    @Override public int icon(String direction) { return R.drawable.ic_next_photo; }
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
            test.runOnMainSync(() -> { card.setTranslationX(120); card.setTranslationY(90); card.setScaleX(.985f); card.setScaleY(.985f); });
            begin(); move(0,0); a=pose(); move(40,30); b=pose();
            require(Math.abs(a[3]-.985f)<.001f && Math.abs(b[0]-160)<.5 && Math.abs(b[1]-120)<.5,
                    "catching a returning card preserves its pose and follows only new finger movement");
            cancel();
            reset();begin();move(180,40);a=pose();blockRight=true;move(190,40);b=pose();
            require(Math.abs(b[0]-a[0]-10)<.5,"availability changes do not change an active gesture's gain");
            cancel();blockRight=false;
            reset();blockAll=true;begin();move(180,40);blockAll=false;move(190,40);b=pose();up(190,40);
            require(Math.hypot(b[0],b[1])<.5 && swipes==0,"a touch started during loading stays inactive until the next gesture");
            horizontalSwipe(-1);
            horizontalSwipe(1);
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) checkEarlyHandoff();
            liveReturn();
            result.putString("stream", passed+" swipe checks passed\n"); code=Activity.RESULT_OK;
        } catch (Throwable error) { result.putString("stream", android.util.Log.getStackTraceString(error)); }
        finally { if (activity != null) test.runOnMainSync(() -> activity.finish()); }
        test.finish(code,result);
    }

    private void checkEarlyHandoff() throws Exception {
        reset();
        java.lang.reflect.Field animator = SwipeCard.class.getDeclaredField("flight");
        animator.setAccessible(true);
        test.runOnMainSync(() -> {
            try {
                card.animateAction("up");
                android.animation.ValueAnimator flight = (android.animation.ValueAnimator) animator.get(card);
                flight.setCurrentFraction(.48f);
                float y = card.getTranslationY();
                card.handOffFlight();
                require(card.coasting() && !card.isEnabled() && swipes == 1,
                        "early pickup makes the outgoing card passive and commits exactly once");
                flight.setCurrentFraction(.77f);
                require(card.getTranslationY() < y, "the original flight keeps moving");
                flight.end();
                require(swipes == 1 && !card.coasting() && card.getVisibility() == View.INVISIBLE,
                        "finishing the old flight cannot commit a second action");
            } catch (IllegalAccessException e) {
                throw new AssertionError(e);
            }
        });
    }

    private void reset() { test.runOnMainSync(() -> { card.revealInPlace(); clicks=0; swipes=0; }); }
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
        float[] result=new float[5];
        test.runOnMainSync(() -> {
            result[0]=card.getTranslationX(); result[1]=card.getTranslationY(); result[2]=card.getRotation();
            result[3]=card.getScaleX(); result[4]=card.getScaleY();
        });
        return result;
    }
    private void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); passed++; }

    private void horizontalSwipe(int sign) {
        reset();
        float distance = sign * card.getWidth() * .32f;
        begin(); move(distance, 0);
        float[] drag = pose();
        require(Math.abs(drag[0] - distance) < .5f && drag[1] == 0 && drag[2] == 0
                && drag[3] > drag[4] && drag[3] < 1.03f && drag[4] > .94f,
                "horizontal drag follows the finger with subtle stretch and no tilt");
        SystemClock.sleep(80);
        up(distance, 0);
        long deadline = SystemClock.uptimeMillis() + 2000;
        float[] frame;
        do {
            frame = pose();
            if (frame[2] != 0 || Math.abs(frame[1]) > .5f || frame[4] < .94f) {
                throw new AssertionError("horizontal release tilted, drifted or shrank too far");
            }
            if (swipes == 0) SystemClock.sleep(8);
        } while (swipes == 0 && SystemClock.uptimeMillis() < deadline);
        require(swipes == 1 && frame[0] * sign > distance * sign, "horizontal release glides in the swipe direction");
    }

    private void liveReturn() throws Exception {
        test.runOnMainSync(() -> activity.setContentView(originalRoot)); test.waitForIdleSync(); waitForPhoto();
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("canvas"); field.setAccessible(true);
        SwipeCard actual=(SwipeCard)field.get(activity);
        float[] received=new float[4];StringBuilder trace=new StringBuilder();
        test.runOnMainSync(() -> actual.setOnTouchListener((v,event) -> {
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN){received[0]=event.getRawX();received[1]=event.getRawY();}
            received[2]=event.getRawX()-received[0];received[3]=event.getRawY()-received[1];
            trace.append(event.getActionMasked()).append(':').append(event.getRawX()).append(',').append(event.getRawY()).append(" pose=").append(actual.getTranslationX()).append(',').append(actual.getTranslationY()).append(';');
            return false;
        }));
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
            if(Math.hypot(current[0]-previousX,current[1]-previousY)>Math.hypot(received[2]-oldX,received[3]-oldY)*1.2+2)
                throw new AssertionError("live card jumps: ("+previousX+","+previousY+") -> ("+current[0]+","+current[1]+"), received pointer ("+oldX+","+oldY+") -> ("+received[2]+","+received[3]+") "+trace);
            previousX=current[0]; previousY=current[1]; oldX=received[2]; oldY=received[3]; SystemClock.sleep(40);
            if(point[0]==240 && point[1]==250) screenshot("return-dragged.png");
        }
        if(Math.hypot(previousX,previousY)>.5) throw new AssertionError("live card did not follow pointer to center");
        screenshot("return-centered.png");
        inject(start,MotionEvent.ACTION_UP,x,y); test.waitForIdleSync(); SystemClock.sleep(250);
        require(monitor.getHits()==0,"live out-and-back stays continuous and never opens details"); test.removeMonitor(monitor);
        test.runOnMainSync(() -> actual.setOnTouchListener(null));
    }
    private void waitForPhoto() throws Exception {
        java.lang.reflect.Field busy=MainActivity.class.getDeclaredField("busy"), bitmap=MainActivity.class.getDeclaredField("displayedImage"), view=MainActivity.class.getDeclaredField("canvas");
        busy.setAccessible(true);bitmap.setAccessible(true);view.setAccessible(true);
        long deadline=SystemClock.uptimeMillis()+10000;boolean[] ready={false};
        while(!ready[0] && SystemClock.uptimeMillis()<deadline) {
            test.runOnMainSync(() -> {
                    try { if(!busy.getBoolean(activity)){java.lang.reflect.Field current=MainActivity.class.getDeclaredField("current");current.setAccessible(true);if(current.getInt(activity)<0){java.lang.reflect.Method previous=MainActivity.class.getDeclaredMethod("previous");previous.setAccessible(true);previous.invoke(activity);}}SwipeCard actual=(SwipeCard)view.get(activity);ready[0]=!busy.getBoolean(activity)&&bitmap.get(activity)!=null&&actual.getWidth()>0&&!actual.isLayoutRequested()&&!actual.isTransitioning(); }
                catch(Exception error){throw new RuntimeException(error);}
            });SystemClock.sleep(20);
        }
        if(!ready[0])throw new AssertionError("photo never became ready");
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
