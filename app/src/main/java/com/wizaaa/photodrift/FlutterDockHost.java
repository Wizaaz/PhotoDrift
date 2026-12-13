package com.wizaaa.photodrift;

import android.content.Context;
import android.content.res.Configuration;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.WindowInsets;

import io.flutter.embedding.android.FlutterTextureView;
import io.flutter.embedding.android.FlutterView;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.embedding.engine.dart.DartExecutor;
import io.flutter.embedding.engine.renderer.FlutterUiDisplayListener;
import io.flutter.plugin.common.MethodChannel;

import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/** Embeds prism_ui's NavigationDock; the native host owns the photo commands. */
final class FlutterDockHost extends FlutterView {
    private final FlutterEngine engine;
    private final MethodChannel channel;
    private boolean ready, initialized;
    private int enabled;
    private int previewIndex = -1;
    private float previewProgress;
    private boolean previewScheduled;
    private final Runnable sendPreview = this::dispatchPreview;

    private void dispatchPreview() {
        previewScheduled = false;
        if (ready && initialized)
            channel.invokeMethod("preview", List.of(previewIndex, (double) previewProgress));
    }

    FlutterDockHost(Context context, IntPredicate activate, Runnable firstFrame) {
        super(context, transparentSurface(context));
        engine = new FlutterEngine(context.getApplicationContext());
        channel = new MethodChannel(engine.getDartExecutor().getBinaryMessenger(),
                "photodrift/navigation_dock");
        channel.setMethodCallHandler((call, result) -> {
            switch (call.method) {
                case "init" -> {
                    initialized = true;
                    boolean dark = (context.getResources().getConfiguration().uiMode
                            & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                    result.success(Map.of("enabled", enabled,
                            "dark", dark, "accent", Integer.toUnsignedLong(AppAppearance.surface(context))));
                }
                case "activate" -> {
                    if (!(call.arguments instanceof Integer index) || index < 0 || index >= 4
                            || (enabled & (1 << index)) == 0 || !isShown()) {
                        result.success(false);
                        return;
                    }
                    result.success(activate.test(index));
                }
                default -> result.notImplemented();
            }
        });
        addOnFirstFrameRenderedListener(new FlutterUiDisplayListener() {
            @Override public void onFlutterUiDisplayed() {
                if (ready) return;
                ready = true;
                post(firstFrame);
            }
            @Override public void onFlutterUiNoLongerDisplayed() {}
        });
        attachToFlutterEngine(engine);
        engine.getDartExecutor().executeDartEntrypoint(DartExecutor.DartEntrypoint.createDefault());
    }

    private static FlutterTextureView transparentSurface(Context context) {
        FlutterTextureView view = new FlutterTextureView(context);
        view.setOpaque(false);
        return view;
    }

    boolean isReady() { return ready; }

    void setEnabledActions(int mask) {
        if (mask == enabled) return;
        enabled = mask;
        if (initialized) channel.invokeMethod("enabled", mask);
    }

    void previewAction(int index, float progress) {
        if (!ready || !initialized) return;
        if (progress <= 0 || index < 0) {
            index = -1;
            progress = 0;
        }
        if (index == previewIndex && progress == previewProgress) return;
        previewIndex = index;
        previewProgress = progress;
        // MotionEvents can arrive faster than display frames on high-refresh phones.
        // Send the newest pose once per frame instead of queuing stale Flutter lens positions.
        if (!previewScheduled) {
            previewScheduled = true;
            postOnAnimation(sendPreview);
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (!isEnabled() || getAlpha() == 0) return false;
            float density = getResources().getDisplayMetrics().density;
            float barWidth = Math.min(360 * density, getWidth() - 42 * density);
            float center = getWidth() / 2f;
            WindowInsets insets = getRootWindowInsets();
            int navigationInset = insets == null ? 0
                    : insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            float labelSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11,
                    getResources().getDisplayMetrics());
            float dockHeight = (ActionDock.HEIGHT_DP - 11) * density + labelSize;
            float dockTop = getHeight() - Math.max(21 * density, navigationInset) - dockHeight;
            // The Flutter texture extends above the visible dock to make room for its shadow.
            if (Math.abs(event.getX() - center) > barWidth / 2 + 8 * density
                    || event.getY() < dockTop - 8 * density
                    || event.getY() >= getHeight() - Math.max(13 * density, navigationInset)) return false;
        }
        return super.dispatchTouchEvent(event);
    }

    void resumeDock() { engine.getLifecycleChannel().appIsResumed(); }
    void pauseDock() {
        previewAction(-1, 0);
        engine.getLifecycleChannel().appIsPaused();
    }

    void destroyDock() {
        removeCallbacks(sendPreview);
        previewScheduled = false;
        channel.setMethodCallHandler(null);
        detachFromFlutterEngine();
        engine.destroy();
    }
}
