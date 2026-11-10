package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.widget.ImageView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Checks the actual visible preview-to-foreground handoff, including delayed persistence. */
final class HandoffChecks {
    private final Instrumentation test;
    private Activity activity;
    private int checks;
    private PhotoDatabase failingDatabase;
    private ExecutorService worker;
    private final CountDownLatch release = new CountDownLatch(1);
    private HandoffChecks(Instrumentation test) { this.test=test; }
    static void run(Instrumentation test) { new HandoffChecks(test).run(); }

    private void run() {
        Bundle result=new Bundle(); int code=Activity.RESULT_CANCELED;
        try {
            activity=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(() -> !bool("busy") && ((java.util.List<?>)get("photos")).size()>=5, "loaded photos");
            test.runOnMainSync(() -> {
                try {
                    // Other UI suites can finish the shared synthetic library. This suite needs
                    // an in-memory pending lane to exercise handoff, not the completed-state path.
                    @SuppressWarnings("unchecked") java.util.List<Photo> library=(java.util.List<Photo>)get("photos");
                    for(Photo photo:library)if(photo.status!=3&&!SwipeDecision.queued(photo.status))photo.pending=true;
                    Method invalidate=MainActivity.class.getDeclaredMethod("invalidatePhotoSummary");invalidate.setAccessible(true);invalidate.invoke(activity);
                    Field index=MainActivity.class.getDeclaredField("current"); index.setAccessible(true); index.setInt(activity,0);
                    Method render=MainActivity.class.getDeclaredMethod("render"); render.setAccessible(true); render.invoke(activity);
                } catch(Exception error) { throw new RuntimeException(error); }
            });
            await(() -> {
                Photo next=(Photo)get("nextPreview");
                return next!=null && ((android.util.LruCache<?,?>)get("thumbnails"))
                        .snapshot().containsKey(next.id);
            }, "next photo decoded");
            SwipeCard old=(SwipeCard)get("canvas"); View preview=(View)get("backCard");
            Photo outgoing=current(); int previousStatus=outgoing.status;
            Method viewport=MainActivity.class.getDeclaredMethod("photoViewport"); viewport.setAccessible(true);
            worker=(ExecutorService)get("worker"); CountDownLatch blocked=new CountDownLatch(1);
            worker.execute(() -> {
                blocked.countDown();
                try { release.await(25,TimeUnit.SECONDS); }
                catch(InterruptedException error) { Thread.currentThread().interrupt(); }
            });
            if(!blocked.await(3,TimeUnit.SECONDS)) throw new AssertionError("worker gate did not start");
            float[] peak={0};
            Choreographer.FrameCallback recordScale=new Choreographer.FrameCallback() {
                @Override public void doFrame(long frameTimeNanos) {
                    if(preview.getVisibility()==View.VISIBLE) peak[0]=Math.max(peak[0],preview.getScaleX());
                    if(peak[0]<=1.004f) Choreographer.getInstance().postFrameCallback(this);
                }
            };
            test.runOnMainSync(() -> {
                old.animateAction("up");
                // A hardware-only scale change need not trigger a view-tree pre-draw.
                Choreographer.getInstance().postFrameCallback(recordScale);
            });
            try {
                await(() -> old.getTop() + old.getTranslationY()
                        + old.getHeight() * (1 + old.getScaleY()) / 2
                        <= ((android.graphics.RectF)viewport.invoke(activity)).top,
                        "outgoing moved above the viewport");
                await(() -> peak[0]>1.004f,"incoming photo gently overshoots its resting scale");
                checks++;
            } finally {
                test.runOnMainSync(() -> Choreographer.getInstance().removeFrameCallback(recordScale));
            }
            SystemClock.sleep(100);
            float[] before=pose(preview); Bitmap bitmap=bitmap((ImageView)get("backImage"));
            require(bitmap!=null && preview.getVisibility()==View.VISIBLE && preview.getAlpha()>.99f,
                    "next photo remains visible while storage is delayed");
            require(outgoing.status==previousStatus,"in-memory status waits for confirmed storage");
            test.runOnMainSync(() -> old.animateAction("left"));
            release.countDown();
            await(() -> !bool("busy") && !((SwipeCard)get("canvas")).isTransitioning(),"handoff completed");
            View promoted=(View)get("canvas");
            require(promoted==preview && promoted.isEnabled() && !old.isEnabled(),
                    "already-visible preview becomes the interactive foreground; retired card ignores input");
            float[] after=pose(promoted);
            for(int i=0;i<before.length;i++) if(Math.abs(before[i]-after[i])>.5f) throw new AssertionError("handoff changes visible pose at property "+i);
            require(bitmap((ImageView)get("image"))==bitmap,"handoff keeps the same decoded image");
            require(outgoing.status==(previousStatus==2?2:1),"blocked duplicate action does not change the persisted decision");
            Photo beforeFailure=current(); int beforeFailureStatus=beforeFailure.status;
            failingDatabase=(PhotoDatabase)get("database");
            worker.submit(() -> failingDatabase.getWritableDatabase().execSQL("PRAGMA query_only=ON")).get(3,TimeUnit.SECONDS);
            SwipeCard failedCard=(SwipeCard)get("canvas");
            test.runOnMainSync(() -> failedCard.animateAction("up"));
            await(() -> !bool("busy") && !((SwipeCard)get("canvas")).isTransitioning(),"failed save restored photo");
            require(current()==beforeFailure && beforeFailure.status==beforeFailureStatus && get("canvas")==failedCard,
                    "a failed save restores the same photo without advancing");
            worker.submit(() -> failingDatabase.getWritableDatabase().execSQL("PRAGMA query_only=OFF")).get(3,TimeUnit.SECONDS);
            failingDatabase=null;
            for(String direction:new String[]{"left","down","up"}) {
                await(() -> !bool("busy") && get("nextPreview")!=null,"next preview prepared");
                SystemClock.sleep(450);
                SwipeCard from=(SwipeCard)get("canvas"); View next=(View)get("backCard");
                test.runOnMainSync(() -> from.animateAction(direction));
                await(() -> get("canvas")!=from && !bool("busy"),"consecutive handoff");
                require(get("canvas")==next,"consecutive "+direction+" promotes the existing preview");
            }
            SwipeCard coldFrom=(SwipeCard)get("canvas"); View coldTarget=(View)get("backCard");
            test.runOnMainSync(() -> {
                try {
                    ((android.util.LruCache<?,?>)get("thumbnails")).evictAll();
                    ((ImageView)get("backImage")).setImageDrawable(null);
                    coldTarget.setVisibility(View.INVISIBLE);
                    coldFrom.animateAction("up");
                } catch(Exception error) { throw new RuntimeException(error); }
            });
            await(() -> get("canvas")!=coldFrom && !bool("busy"),"uncached incoming photo");
            Bitmap loaded=bitmap((ImageView)get("image")); View current=(View)get("canvas");
            require(current==coldTarget && loaded!=null && Math.abs(current.getWidth()/(float)current.getHeight()-loaded.getWidth()/(float)loaded.getHeight())<.025f,
                    "a cold incoming image is laid out before its surface becomes interactive");
            result.putString("stream",checks+" handoff checks passed\n"); code=Activity.RESULT_OK;
        } catch(Throwable error) { result.putString("stream",android.util.Log.getStackTraceString(error)); }
        finally {
            release.countDown();
            if(failingDatabase!=null && worker!=null) {
                try { worker.submit(() -> failingDatabase.getWritableDatabase().execSQL("PRAGMA query_only=OFF")).get(3,TimeUnit.SECONDS); }
                catch(Exception ignored) { }
            }
            if(activity!=null) test.runOnMainSync(() -> activity.finish());
        }
        test.finish(code,result);
    }
    private Object get(String name) throws Exception { Field field=MainActivity.class.getDeclaredField(name); field.setAccessible(true); return field.get(activity); }
    private boolean bool(String name) throws Exception { return (Boolean)get(name); }
    private Photo current() throws Exception { Method method=MainActivity.class.getDeclaredMethod("currentPhoto"); method.setAccessible(true); return (Photo)method.invoke(activity); }
    private Bitmap bitmap(ImageView image) { return image.getDrawable() instanceof BitmapDrawable ? ((BitmapDrawable)image.getDrawable()).getBitmap():null; }
    private float[] pose(View view) {
        float[] result=new float[6]; test.runOnMainSync(() -> {
            result[0]=view.getLeft();result[1]=view.getTop();result[2]=view.getTranslationX();result[3]=view.getTranslationY();
            result[4]=view.getScaleX();result[5]=view.getRotation();
        });return result;
    }
    private interface Condition { boolean ready() throws Exception; }
    private void await(Condition condition,String message) throws Exception {
        long deadline=SystemClock.uptimeMillis()+10000; boolean[] ready={false}; Throwable[] failure={null};
        while(!ready[0] && SystemClock.uptimeMillis()<deadline) {
            test.runOnMainSync(() -> { try { ready[0]=condition.ready(); } catch(Throwable error) { failure[0]=error; } });
            if(failure[0]!=null) throw new RuntimeException(failure[0]); SystemClock.sleep(12);
        }
        if(!ready[0]) throw new AssertionError(message);
    }
    private void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); checks++; }
}
