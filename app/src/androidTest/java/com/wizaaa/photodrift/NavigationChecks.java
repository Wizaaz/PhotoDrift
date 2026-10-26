package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Measures real navigation with 10,000 in-memory entries and the emulator's synthetic photos. */
final class NavigationChecks {
    static void run(Instrumentation test) {
        Activity activity = null;
        Bundle result = new Bundle();
        int resultCode = Activity.RESULT_CANCELED;
        final List<Long> frames = Collections.synchronizedList(new ArrayList<>());
        final List<Long> layout = Collections.synchronizedList(new ArrayList<>());
        Window.OnFrameMetricsAvailableListener metrics = (window, frame, dropped) -> {
            frames.add(frame.getMetric(FrameMetrics.TOTAL_DURATION));
            layout.add(frame.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION));
        };
        try {
            activity = test.startActivitySync(new Intent(test.getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            final Activity target = activity;
            Field photosField = field("photos"), currentField = field("current"), busyField = field("busy");
            @SuppressWarnings("unchecked") List<Photo> photos = (List<Photo>) photosField.get(target);
            waitReady(test, target, busyField);
            if (photos.size() < 5) throw new AssertionError("requires at least five synthetic emulator photos");
            Method render = MainActivity.class.getDeclaredMethod("render"); render.setAccessible(true);
            test.runOnMainSync(() -> {
                try {
                    int count = photos.size();
                    for (int i = count; i < 10000; i++) {
                        Photo photo = new Photo(1000000L+i, "synthetic-entry-"+i, "PhotoDrift-QA", 1);
                        photo.status = i%3 == 0 ? 2 : i%3 == 1 ? 4 : 0;
                        photo.pending = photo.status == 0;
                        photos.add(photo);
                    }
                    try {
                        Method invalidate = MainActivity.class.getDeclaredMethod("invalidatePhotoSummary");
                        invalidate.setAccessible(true); invalidate.invoke(target);
                    } catch (NoSuchMethodException baseline) { /* Allows measuring the previous implementation. */ }
                    currentField.setInt(target, 1); render.invoke(target);
                } catch (Exception error) { throw new RuntimeException(error); }
            });
            test.waitForIdleSync(); SystemClock.sleep(700);
            LinearLayout actions = (LinearLayout) field("actions").get(target);
            SwipeCard card = (SwipeCard) field("canvas").get(target);
            View original = actions.getChildAt(0);
            List<Long> times = new ArrayList<>();
            target.getWindow().addOnFrameMetricsAvailableListener(metrics, new android.os.Handler(android.os.Looper.getMainLooper()));
            for (int i = 0; i < 12; i++) {
                long[] elapsed = new long[1];
                test.runOnMainSync(() -> {
                    try {
                        long start = SystemClock.elapsedRealtimeNanos(); render.invoke(target);
                        elapsed[0] = SystemClock.elapsedRealtimeNanos()-start;
                    } catch (Exception error) { throw new RuntimeException(error); }
                });
                times.add(elapsed[0]); test.waitForIdleSync();
            }
            boolean controlsReused = actions.getChildAt(0) == original;
            for (int i = 0; i < 3; i++) {
                int before = currentField.getInt(target);
                SwipeCard activeCard = (SwipeCard) field("canvas").get(target);
                test.runOnMainSync(() -> activeCard.animateAction("up"));
                long deadline = SystemClock.uptimeMillis()+8000;
                boolean[] done = {false};
                while (!done[0] && SystemClock.uptimeMillis()<deadline) {
                    test.runOnMainSync(() -> {
                        try { done[0] = !busyField.getBoolean(target) && !((SwipeCard)field("canvas").get(target)).isTransitioning() && currentField.getInt(target)!=before; }
                        catch (Exception error) { throw new RuntimeException(error); }
                    });
                    SystemClock.sleep(16);
                }
                if (!done[0]) throw new AssertionError("navigation did not finish");
                test.waitForIdleSync(); SystemClock.sleep(400);
                if (actions.getChildAt(0) != original) controlsReused = false;
            }
            result.putString("stream", "navigation passed; entries=10000; controlsReused="+controlsReused
                    +"; render p50/p95="+percentile(times,.5)+"/"+percentile(times,.95)+"ms"
                    +"; frame p50/p95="+percentile(frames,.5)+"/"+percentile(frames,.95)+"ms"
                    +"; layout p95="+percentile(layout,.95)+"ms; samples="+frames.size()+"\n");
            if (!controlsReused) throw new AssertionError("navigation recreated unchanged action controls");
            resultCode = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("stream", android.util.Log.getStackTraceString(error));
        } finally {
            if (activity != null) {
                Activity target = activity;
                test.runOnMainSync(() -> { target.getWindow().removeOnFrameMetricsAvailableListener(metrics); target.finish(); });
            }
        }
        test.finish(resultCode, result);
    }

    private static Field field(String name) throws Exception {
        Field value = MainActivity.class.getDeclaredField(name); value.setAccessible(true); return value;
    }
    private static void waitReady(Instrumentation test, Activity target, Field busy) throws Exception {
        long deadline = SystemClock.uptimeMillis()+10000; boolean[] ready = {false};
        while (!ready[0] && SystemClock.uptimeMillis()<deadline) {
            test.runOnMainSync(() -> {
                try { ready[0] = !busy.getBoolean(target); } catch (Exception error) { throw new RuntimeException(error); }
            });
            SystemClock.sleep(25);
        }
        if (!ready[0]) throw new AssertionError("scan did not finish");
    }
    private static double percentile(List<Long> values, double quantile) {
        List<Long> sorted;
        synchronized(values) { sorted = new ArrayList<>(values); }
        if(sorted.isEmpty()) return 0;
        Collections.sort(sorted);
        return Math.round(sorted.get(Math.min(sorted.size()-1, (int)Math.ceil(sorted.size()*quantile)-1))/10000.0)/100.0;
    }
}
