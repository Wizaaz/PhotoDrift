package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** The same real out-and-back touch path; tracks layout traversal and full frame timing. */
final class MotionChecks {
    static void run(Instrumentation test,String variant) {
        Activity activity=null; Bundle result=new Bundle(); int code=Activity.RESULT_CANCELED;
        HandlerThread collector=new HandlerThread("motion-metrics"); collector.start();
        List<Long> frames=Collections.synchronizedList(new ArrayList<>());
        List<Long> layouts=Collections.synchronizedList(new ArrayList<>());
        List<Long> draws=Collections.synchronizedList(new ArrayList<>());
        AtomicInteger traversals=new AtomicInteger();
        Window.OnFrameMetricsAvailableListener metrics=(window, frame, dropped) -> {
            frames.add(frame.getMetric(FrameMetrics.TOTAL_DURATION));
            layouts.add(frame.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION));
            draws.add(frame.getMetric(FrameMetrics.DRAW_DURATION));
        };
        try {
            activity=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity target=activity; SystemClock.sleep(1000); test.waitForIdleSync();
            test.runOnMainSync(() -> {
                try { Field index=field("current"); index.setInt(target,1); Method render=MainActivity.class.getDeclaredMethod("render");render.setAccessible(true);render.invoke(target); }
                catch(Exception error) {throw new RuntimeException(error);}
            });
            SystemClock.sleep(1000); test.waitForIdleSync();
            test.runOnMainSync(() -> {
                try {
                    if("motion_z0".equals(variant))clearZ(target.getWindow().getDecorView());
                    if("motion_tools_hidden".equals(variant)){
                        ((View)field("actions").get(target)).setVisibility(View.INVISIBLE);
                        ((View)field("counter").get(target)).setVisibility(View.INVISIBLE);
                        ((View)((View)field("favoritesButton").get(target)).getParent()).setVisibility(View.INVISIBLE);
                        ((View)field("metadata").get(target)).setVisibility(View.INVISIBLE);
                    }
                    if("motion_single".equals(variant)){
                        View back=(View)field("backCard").get(target);((android.view.ViewGroup)back.getParent()).removeView(back);
                    }
                }catch(Exception error){throw new RuntimeException(error);}
            });
            SystemClock.sleep(250);test.waitForIdleSync();
            View card=(View)field("canvas").get(target); int[] position=new int[2];
            test.runOnMainSync(() -> {card.getLocationOnScreen(position);target.getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(traversals::incrementAndGet);});
            target.getWindow().addOnFrameMetricsAvailableListener(metrics,new Handler(collector.getLooper()));
            float x=position[0]+card.getWidth()/2f,y=position[1]+card.getHeight()/2f;
            int events=0;
            for(int loop=0;loop<3;loop++) {
                long start=SystemClock.uptimeMillis(); inject(test,start,MotionEvent.ACTION_DOWN,x,y);
                float[] requested={0};test.runOnMainSync(() -> requested[0]=card.getRequestedFrameRate());
                if(requested[0]!=View.REQUESTED_FRAME_RATE_CATEGORY_HIGH)throw new AssertionError("touch did not request high frame rate");
                for(int i=1;i<=40;i++) {
                    float amount=i<=20?i/20f:(40-i)/20f;
                    inject(test,start,MotionEvent.ACTION_MOVE,x-190*amount,y+65*amount);events++;SystemClock.sleep(16);
                }
                inject(test,start,MotionEvent.ACTION_UP,x,y);SystemClock.sleep(350);
            }
            test.waitForIdleSync();SystemClock.sleep(200);
            float[] idleRate={0};test.runOnMainSync(() -> idleRate[0]=card.getRequestedFrameRate());
            if(!Float.isNaN(idleRate[0]))throw new AssertionError("idle retained frame rate request "+idleRate[0]);
            if(traversals.get()>4)throw new AssertionError("dragging caused "+traversals.get()+" layout traversals");
            if(frames.size()<20)throw new AssertionError("insufficient rendered frames");
            result.putString("stream",variant+" passed; moves="+events+"; layoutTraversals="+traversals.get()
                    +"; frame p50/p95="+p(frames,.5)+"/"+p(frames,.95)+"ms; layout p95="+p(layouts,.95)
                    +"ms; draw p95="+p(draws,.95)+"ms; samples="+frames.size()+"\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally {if(activity!=null){Activity target=activity;test.runOnMainSync(() -> {target.getWindow().removeOnFrameMetricsAvailableListener(metrics);target.finish();});}collector.quitSafely();}
        test.finish(code,result);
    }
    private static Field field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
    private static void clearZ(View view){view.setElevation(0);view.setTranslationZ(0);if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++)clearZ(group.getChildAt(i));}}
    private static void inject(Instrumentation test,long start,int action,float x,float y){MotionEvent e=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x,y,0);test.sendPointerSync(e);e.recycle();}
    private static double p(List<Long> values,double q){List<Long> copy; synchronized(values){copy=new ArrayList<>(values);}if(copy.isEmpty())return 0;Collections.sort(copy);return Math.round(copy.get(Math.min(copy.size()-1,(int)Math.ceil(copy.size()*q)-1))/10000.0)/100.0;}
}
