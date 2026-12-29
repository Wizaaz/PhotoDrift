package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Real Activity and missing MediaStore entries, with an in-memory review queue. */
final class UnreadablePhotoChecks {
    private final Instrumentation test;
    private final Photo first = new Photo(Long.MAX_VALUE - 2, "first", "QA", 0);
    private final Photo missing = new Photo(Long.MAX_VALUE - 1, "missing", "QA", 0);
    private final Photo recoverable = new Photo(Long.MAX_VALUE, "recoverable", "QA", 0);
    private MainActivity activity;
    private PhotoDatabase database;
    private int checks;

    private UnreadablePhotoChecks(Instrumentation test) { this.test = test; }

    static void run(Instrumentation test) { new UnreadablePhotoChecks(test).run(); }

    private void run() {
        Bundle result = new Bundle();
        int code = Activity.RESULT_CANCELED;
        Context context = test.getTargetContext();
        SharedPreferences preferences = context.getSharedPreferences(MainActivity.class.getSimpleName(), Context.MODE_PRIVATE);
        Object saved = preferences.getAll().get("current_photo");
        try {
            activity = (MainActivity) test.startActivitySync(new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(() -> !busy(), "initial scan finished");
            database = new PhotoDatabase(context, null);
            database.merge(new ArrayList<>(List.of(first, missing, recoverable)));
            // A requeued favorite must stay both pending and favorited, even after a skip.
            missing.status = 2;
            database.setStatus(missing.id, missing.status, true);
            onMain(this::installFixtures);
            await(() -> displayed(first), "cached first photo");
            onMain(() -> card().animateAction("up"));
            await(() -> failed(missing), "failed incoming photo releases the swipe transition");
            onMain(() -> {
                for (String direction : new String[]{"left", "right"}) {
                    card().animateAction(direction);
                    require(failed(missing) && get("pendingSwipe") == null,
                            "unreadable photo rejects " + direction);
                }
            });

            int generation = (int) get("imageGeneration");
            click(R.id.retry_photo);
            await(() -> (int) get("imageGeneration") != generation && failed(missing),
                    "failed retry stays on the same photo with working controls");
            click(R.id.skip_photo);
            await(() -> failed(recoverable), "skip reaches next missing photo");
            click(R.id.skip_photo);
            await(() -> current() == null && !busy() && available(R.id.retry_photo) && !available(R.id.skip_photo),
                    "all pending photos skipped without wrapping back to the first failure");
            require(missing.pending && missing.status == 2 && recoverable.pending && recoverable.status == 0,
                    "temporary skips preserve both in-memory statuses and pending flags");
            Photo a = new Photo(missing.id, "a", "QA", 0);
            Photo b = new Photo(recoverable.id, "b", "QA", 0);
            database.merge(new ArrayList<>(List.of(a, b)));
            require(a.pending && a.status == 2 && b.pending && b.status == 0,
                    "temporary skips preserve the persisted queue");

            onMain(() -> cache(recoverable));
            click(R.id.retry_photo);
            await(() -> failed(missing), "retry reopens the skipped photos");
            onMain(() -> card().animateAction("up"));
            await(() -> displayed(recoverable), "recovered photo displays without stale error controls");
            require(missing.pending && missing.status == 2, "upward swipe skips without saving a decision");
            onMain(() -> invoke("toggleFavorites"));
            await(() -> failed(missing), "a single unreadable favorite is recoverable");
            click(R.id.skip_photo);
            await(() -> displayed(recoverable), "exit a single unreadable favorite without changing it");
            require(missing.pending && missing.status == 2, "favorite state preserved");
            result.putString("stream", checks + " unreadable photo checks passed\n");
            code = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("stream", android.util.Log.getStackTraceString(error));
        } finally {
            if (activity != null) test.runOnMainSync(activity::finish);
            SharedPreferences.Editor restore = preferences.edit();
            if (saved instanceof Long id) restore.putLong("current_photo", id);
            else restore.remove("current_photo");
            restore.commit();
        }
        test.finish(code, result);
    }

    @SuppressWarnings("unchecked")
    private void installFixtures() throws Exception {
        PhotoDatabase original = (PhotoDatabase) get("database");
        field("database").set(activity, database); // MainActivity closes this on destruction.
        original.close();
        List<Photo> photos = (List<Photo>) get("photos");
        photos.clear();
        photos.addAll(List.of(first, missing, recoverable));
        ((ReviewHistory) get("reviewHistory")).clear();
        field("reviewAlbumId").set(activity, null);
        field("favoritesMode").setBoolean(activity, false);
        field("trashMode").setBoolean(activity, false);
        field("current").setInt(activity, 0);
        cache(first);
        invoke("invalidatePhotoSummary");
        invoke("render");
    }

    @SuppressWarnings("unchecked")
    private void cache(Photo photo) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(160, 240, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(0xff508682);
        ((LruCache<Long, Bitmap>) get("thumbnails")).put(photo.id, bitmap);
    }

    private boolean displayed(Photo expected) throws Exception {
        return !busy() && current() == expected && (boolean) get("photoAvailable") && card().isShown()
                && !activity.findViewById(R.id.retry_photo).isShown() && !activity.findViewById(R.id.skip_photo).isShown();
    }

    private boolean failed(Photo expected) throws Exception {
        return !busy() && current() == expected && !(boolean) get("photoAvailable") && get("displayedImage") == null
                && available(R.id.retry_photo) && available(R.id.skip_photo);
    }

    private boolean busy() throws Exception {
        return (boolean) get("busy") || (boolean) get("pageChanging") || card().isTransitioning();
    }

    private boolean available(int id) {
        View button = activity.findViewById(id);
        return button.isShown() && button.isEnabled();
    }

    private void click(int id) throws Exception {
        onMain(() -> require(available(id) && activity.findViewById(id).performClick(), "error control clickable"));
    }

    private SwipeCard card() throws Exception { return (SwipeCard) get("canvas"); }
    private Photo current() throws Exception { return (Photo) invoke("currentPhoto"); }
    private Object get(String name) throws Exception { return field(name).get(activity); }

    private static Field field(String name) throws Exception {
        Field field = MainActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private Object invoke(String name) throws Exception {
        Method method = MainActivity.class.getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(activity);
    }

    private interface Step { void run() throws Exception; }
    private interface Condition { boolean ready() throws Exception; }

    private void onMain(Step step) throws Exception {
        Throwable[] failure = {null};
        test.runOnMainSync(() -> {
            try { step.run(); } catch (Throwable error) { failure[0] = error; }
        });
        if (failure[0] != null) throw new AssertionError(failure[0]);
    }

    private void await(Condition condition, String message) throws Exception {
        long deadline = SystemClock.uptimeMillis() + 12000;
        boolean[] ready = {false};
        while (SystemClock.uptimeMillis() < deadline) {
            onMain(() -> ready[0] = condition.ready());
            if (ready[0]) { checks++; return; }
            SystemClock.sleep(35);
        }
        throw new AssertionError(message);
    }

    private void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
