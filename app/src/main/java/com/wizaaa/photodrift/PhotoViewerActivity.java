package com.wizaaa.photodrift;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.Size;
import android.view.Gravity;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PhotoViewerActivity extends Activity {
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private ZoomPhotoView photo;
    private Uri uri;
    private Bundle restoredZoom;
    private ViewerTransition transition;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        uri = getIntent().getData();
        if (uri == null) { finish(); return; }
        restoredZoom = state == null ? null : state.getBundle("transform");
        FrameLayout root = new FrameLayout(this);
        ViewerPreview preview = state == null ? ViewerPreview.take(uri) : null;
        Bitmap immediate = preview == null ? null : preview.image();
        if (immediate == null) {
            root.setBackgroundColor(Color.BLACK);
            PageMotion.configure(this, true);
        } else {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        }
        photo = new ZoomPhotoView(this);
        photo.setId(R.id.photo_zoom);
        photo.setContentDescription(getIntent().getStringExtra("photo_name"));
        if (immediate != null) photo.setBitmap(immediate);
        root.addView(photo, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = button(R.drawable.ic_back, "返回");
        back.setId(R.id.viewer_back);
        back.setOnClickListener(v -> {
            if (transition == null) finish();
            else transition.onBackInvoked();
        });
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        toolbar.addView(new android.view.View(this), new LinearLayout.LayoutParams(0, 1, 1));
        ImageButton open = button(R.drawable.ic_open, "在相册中打开");
        open.setId(R.id.open_gallery);
        open.setOnClickListener(v -> openGallery());
        toolbar.addView(open, new LinearLayout.LayoutParams(dp(48), dp(48)));
        FrameLayout.LayoutParams toolbarLp = new FrameLayout.LayoutParams(-1, dp(48), Gravity.TOP);
        root.addView(toolbar, toolbarLp);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            toolbarLp.setMargins(dp(16) + bars.left, bars.top + dp(8), dp(16) + bars.right, 0);
            toolbar.setLayoutParams(toolbarLp);
            return insets;
        });
        if (immediate != null) {
            transition = new ViewerTransition(this, photo, toolbar, preview);
            photo.setTransition(transition);
        }
        setContentView(root);
        WindowAppearance.edgeToEdge(getWindow(),true);
        loader.execute(()->loadPhoto(immediate!=null));
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private ImageButton button(int icon, String label) {
        ImageButton button = new HeaderIconButton(this);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        button.setContentDescription(label);
        button.setTooltipText(label);
        ContinuousCornerDrawable surface = new ContinuousCornerDrawable(0x88000000, dp(ContinuousCorner.FULL));
        ContinuousCornerDrawable mask = new ContinuousCornerDrawable(Color.WHITE, dp(ContinuousCorner.FULL));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), surface, mask));
        button.setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(this, R.animator.button_press));
        return button;
    }

    private void publish(Bitmap bitmap) {
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) { bitmap.recycle(); return; }
            photo.setBitmap(bitmap);
            if (restoredZoom != null) { photo.restore(restoredZoom); restoredZoom = null; }
        });
    }

    private void loadPhoto(boolean hasPreview) {
        boolean previewLoaded = hasPreview;
        if (!hasPreview) {
            Bitmap thumbnail = PhotoPreview.thumbnail(getContentResolver(), uri, new Size(1200, 1200), null);
            if (thumbnail != null) {
                publish(thumbnail);
                previewLoaded = true;
            }
        }
        try {
            Bitmap decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, source) -> {
                Size size = info.getSize();
                // Bound high-resolution decoding to a fraction of the heap, including panoramas.
                double budgetPixels = Math.min(16_000_000, Runtime.getRuntime().maxMemory() / 32.0);
                double factor = Math.min(1, Math.sqrt(budgetPixels / ((double) size.getWidth() * size.getHeight())));
                decoder.setTargetSize(Math.max(1, (int) (size.getWidth() * factor)), Math.max(1, (int) (size.getHeight() * factor)));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            publish(decoded);
        } catch (Exception | OutOfMemoryError error) {
            if (!previewLoaded) runOnUiThread(() -> {
                if (!isDestroyed() && !isFinishing()) Toast.makeText(this, "无法读取照片", Toast.LENGTH_SHORT).show();
            });
        }
    }

    private void openGallery() {
        try {
            String type = getContentResolver().getType(uri);
            Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type == null ? "image/*" : type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri(null, uri));
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "没有可用的相册应用", Toast.LENGTH_SHORT).show();
        } catch (SecurityException error) {
            Toast.makeText(this, "照片访问权限已失效", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (photo != null) state.putBundle("transform", photo.snapshot());
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        if (transition != null) transition.destroy();
        loader.shutdownNow();
        super.onDestroy();
    }
}
