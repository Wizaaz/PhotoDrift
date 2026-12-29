package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import java.io.OutputStream;

/** Exercises genuine double-tap, two-pointer pinch, pan and Activity recreation. */
public final class ViewerTestRunner extends Instrumentation {
    private Activity activity;
    private Uri fixture;
    private View photo;
    private int checks;
    private boolean swipeSuite;
    private boolean navigationSuite;
    private boolean handoffSuite;
    private boolean motionSuite;
    private String motionVariant;
    private boolean previewSuite;
    private boolean feedbackSuite;
    private boolean layoutSuite;
    private boolean favoriteSuite;
    private boolean stageSuite;
    private boolean reviewSuite;
    private boolean reviewNavigationSuite;
    private boolean unreadableSuite;
    private boolean transitionSuite;
    private boolean systemBarsSuite;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        swipeSuite = arguments != null && "swipe".equals(arguments.getString("suite"));
        navigationSuite = arguments != null && "navigation".equals(arguments.getString("suite"));
        handoffSuite = arguments != null && "handoff".equals(arguments.getString("suite"));
        motionVariant=arguments==null?"":arguments.getString("suite","");
        motionSuite = motionVariant.startsWith("motion");
        previewSuite = arguments != null && "preview".equals(arguments.getString("suite"));
        feedbackSuite = arguments != null && "feedback".equals(arguments.getString("suite"));
        layoutSuite = arguments != null && "layout".equals(arguments.getString("suite"));
        favoriteSuite = arguments != null && "favorites".equals(arguments.getString("suite"));
        stageSuite = arguments != null && "stage".equals(arguments.getString("suite"));
        reviewSuite = arguments != null && "review".equals(arguments.getString("suite"));
        reviewNavigationSuite = arguments != null && "review_navigation".equals(arguments.getString("suite"));
        unreadableSuite = arguments != null && "unreadable".equals(arguments.getString("suite"));
        transitionSuite = arguments != null && "transitions".equals(arguments.getString("suite"));
        systemBarsSuite = arguments != null && "system_bars".equals(arguments.getString("suite"));
        start();
    }

    @Override public void onStart() {
        if(systemBarsSuite){SystemBarsChecks.run(this);return;}
        if(transitionSuite){TransitionChecks.run(this);return;}
        if (swipeSuite) { SwipeCardChecks.run(this); return; }
        if (navigationSuite) { NavigationChecks.run(this); return; }
        if (handoffSuite) { HandoffChecks.run(this); return; }
        if (motionSuite) { MotionChecks.run(this,motionVariant); return; }
        if (previewSuite) { PreviewChecks.run(this); return; }
        if (feedbackSuite) { DockChecks.run(this); return; }
        if (layoutSuite) { ActionLayoutChecks.run(this); return; }
        if (favoriteSuite) { FavoriteChecks.run(this); return; }
        if (stageSuite) { StageChecks.run(this); return; }
        if (reviewSuite) { ReviewQueueChecks.run(this); return; }
        if (reviewNavigationSuite) { ReviewNavigationChecks.run(this); return; }
        if (unreadableSuite) { UnreadablePhotoChecks.run(this); return; }
        Bundle result = new Bundle();
        int resultCode = Activity.RESULT_CANCELED;
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, "photodrift-pinch-test.jpg");
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PhotoDrift-QA");
            fixture = getTargetContext().getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            Bitmap bitmap = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap); canvas.drawColor(Color.rgb(70, 120, 180));
            Paint paint = new Paint(); paint.setColor(Color.rgb(245, 190, 80)); canvas.drawCircle(620, 300, 160, paint);
            try (OutputStream output = getTargetContext().getContentResolver().openOutputStream(fixture)) { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output); }
            bitmap.recycle();
            activity = startActivitySync(new Intent(getTargetContext(), PhotoViewerActivity.class).setData(fixture).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            loaded();
            int[] location = new int[2]; runOnMainSync(() -> photo.getLocationOnScreen(location));
            float x = location[0] + photo.getWidth()/2f, y = location[1] + photo.getHeight()/2f;
            screenshot("native-viewer-fit.png");
            doubleTap(x, y); SystemClock.sleep(450);
            require(state().getFloat("zoom") > 2.8f, "double tap zooms in");
            screenshot("native-viewer-zoom.png");
            doubleTap(x, y); SystemClock.sleep(450);
            require(Math.abs(state().getFloat("zoom") - 1) < .03f, "double tap resets zoom");
            pinch(x, y);
            require(state().getFloat("zoom") > 1.35f, "genuine two-pointer pinch zooms; actual=" + state().getFloat("zoom")
                    + ", minSpan=" + android.view.ViewConfiguration.get(getTargetContext()).getScaledMinimumScalingSpan());
            Bundle beforePan = state();
            drag(x, y, x-160, y+120);
            Bundle afterPan = state();
            require(Math.abs(afterPan.getFloat("centerX")-beforePan.getFloat("centerX")) > .02f,
                    "zoomed image pans without changing scale");
            float zoom = afterPan.getFloat("zoom"), center = afterPan.getFloat("centerX");
            ActivityMonitor monitor = addMonitor(PhotoViewerActivity.class.getName(), null, false);
            runOnMainSync(() -> activity.recreate());
            Activity recreated = waitForMonitorWithTimeout(monitor, 10000);
            if (recreated == null) throw new AssertionError("viewer did not recreate");
            activity = recreated; removeMonitor(monitor); loaded();
            Bundle restored = state();
            require(Math.abs(restored.getFloat("zoom")-zoom) < .03f && Math.abs(restored.getFloat("centerX")-center) < .03f,
                    "recreation preserves zoom and focal point");
            result.putString("stream", checks + " viewer checks passed\n");
            resultCode = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("stream", android.util.Log.getStackTraceString(error));
        } finally {
            if (activity != null) runOnMainSync(() -> activity.finish());
            if (fixture != null) getTargetContext().getContentResolver().delete(fixture, null, null);
        }
        finish(resultCode, result);
    }

    private void loaded() {
        long deadline = SystemClock.uptimeMillis()+10000;
        while (SystemClock.uptimeMillis()<deadline) {
            runOnMainSync(() -> photo = activity.findViewById(R.id.photo_zoom));
            if (photo != null && photo.getStateDescription() != null) { waitForIdleSync(); return; }
            SystemClock.sleep(100);
        }
        throw new AssertionError("viewer image did not load");
    }

    private Bundle state() {
        Bundle[] result = new Bundle[1];
        runOnMainSync(() -> {
            try { java.lang.reflect.Method method = photo.getClass().getDeclaredMethod("snapshot"); method.setAccessible(true); result[0] = (Bundle) method.invoke(photo); }
            catch (Exception error) { throw new RuntimeException(error); }
        });
        return result[0];
    }

    private void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); checks++; }
    private void screenshot(String name) throws Exception {
        Bitmap capture = getUiAutomation().takeScreenshot();
        try (OutputStream output = new java.io.FileOutputStream(new java.io.File(getTargetContext().getExternalFilesDir(null), name))) {
            capture.compress(Bitmap.CompressFormat.PNG, 100, output);
        } finally { capture.recycle(); }
    }
    private void singleTap(float x, float y) {
        long time = SystemClock.uptimeMillis();
        sendPointerSync(MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0));
        SystemClock.sleep(30);
        sendPointerSync(MotionEvent.obtain(time, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0));
    }
    private void doubleTap(float x, float y) { singleTap(x,y); SystemClock.sleep(70); singleTap(x,y); }
    private void drag(float x, float y, float endX, float endY) {
        long start = SystemClock.uptimeMillis();
        sendPointerSync(MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, x, y, 0));
        for (int step=1; step<=12; step++) {
            SystemClock.sleep(16); float progress=step/12f;
            sendPointerSync(MotionEvent.obtain(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE,
                    x+(endX-x)*progress, y+(endY-y)*progress, 0));
        }
        sendPointerSync(MotionEvent.obtain(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, endX, endY, 0));
    }
    private void pinch(float x, float y) {
        long start=SystemClock.uptimeMillis();
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] coordinates = new MotionEvent.PointerCoords[2];
        for(int index=0;index<2;index++) {
            properties[index]=new MotionEvent.PointerProperties(); properties[index].id=index; properties[index].toolType=MotionEvent.TOOL_TYPE_FINGER;
            coordinates[index]=new MotionEvent.PointerCoords(); coordinates[index].x=x; coordinates[index].pressure=1; coordinates[index].size=.1f;
        }
        float startGap=Math.max(100, android.view.ViewConfiguration.get(getTargetContext()).getScaledMinimumScalingSpan()*.65f);
        float endGap=Math.min(photo.getHeight()*.4f, startGap*2.5f);
        coordinates[0].y=y-startGap; coordinates[1].y=y+startGap;
        pointers(start, MotionEvent.ACTION_DOWN, 1, properties, coordinates);
        pointers(start, MotionEvent.ACTION_POINTER_DOWN | (1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, properties, coordinates);
        for(int step=1;step<=16;step++) {
            SystemClock.sleep(20); float gap=startGap+(endGap-startGap)*step/16;
            coordinates[0].y=y-gap; coordinates[1].y=y+gap;
            pointers(start,MotionEvent.ACTION_MOVE,2,properties,coordinates);
        }
        pointers(start, MotionEvent.ACTION_POINTER_UP | (1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, properties, coordinates);
        pointers(start, MotionEvent.ACTION_UP, 1, properties, coordinates);
        waitForIdleSync();
    }
    private void pointers(long start, int action, int count, MotionEvent.PointerProperties[] properties, MotionEvent.PointerCoords[] coordinates) {
        MotionEvent event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,count,properties,coordinates,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        sendPointerSync(event); event.recycle();
    }
}
