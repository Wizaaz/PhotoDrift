package com.wizaaa.photodrift;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int PERMISSION_REQUEST = 11;
    private static final int TRASH_REQUEST = 12;
    private static final int BG = Color.rgb(17, 23, 29);
    private static final int SURFACE = Color.rgb(28, 36, 43);
    private static final int WHITE = Color.rgb(242, 245, 240);
    private static final int MUTED = Color.rgb(159, 175, 179);
    private static final int MINT = Color.rgb(175, 220, 201);
    private static final int CORAL = Color.rgb(239, 176, 166);

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService images = Executors.newSingleThreadExecutor();
    private final List<Photo> photos = new ArrayList<>();
    private PhotoDatabase database;
    private LinearLayout root, actions;
    private FrameLayout canvas;
    private ImageView image;
    private TextView title, counter, detail, hint, emptyMessage, favoritesButton;
    private View progressFill;
    private int current = -1;
    private int favoriteIndex = 0;
    private int imageGeneration = 0;
    private boolean favoritesMode = false;
    private boolean busy = false;
    private long pendingTrashId = -1;
    private float touchX, touchY;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        database = new PhotoDatabase(this);
        if (state != null) pendingTrashId = state.getLong("pendingTrashId", -1);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(0);
        getWindow().setDecorFitsSystemWindows(false);
        buildUi();
        if (hasAccess()) scan(); else showPermission();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putLong("pendingTrashId", pendingTrashId);
        super.onSaveInstanceState(out);
    }

    @Override public void onBackPressed() {
        if (favoritesMode) toggleFavorites();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        imageGeneration++;
        worker.execute(database::close);
        worker.shutdown();
        images.shutdown();
        super.onDestroy();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(dp(radius));
        return result;
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(20), dp(12), dp(20), dp(12));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            root.setPadding(dp(20) + bars.left, dp(12) + bars.top, dp(20) + bars.right, dp(12) + bars.bottom);
            return insets;
        });
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(58)));
        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        title = label("拾光整理", 25, WHITE, true);
        heading.addView(title);
        TextView subtitle = label("一次，只看一张", 12, MUTED, false);
        heading.addView(subtitle);
        favoritesButton = label("♡  收藏", 14, MINT, true);
        favoritesButton.setGravity(Gravity.CENTER);
        favoritesButton.setBackground(shape(SURFACE, 18));
        favoritesButton.setOnClickListener(v -> toggleFavorites());
        header.addView(favoritesButton, new LinearLayout.LayoutParams(dp(90), dp(44)));

        LinearLayout stats = new LinearLayout(this);
        stats.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams statsLp = new LinearLayout.LayoutParams(-1, dp(42));
        statsLp.topMargin = dp(10);
        root.addView(stats, statsLp);
        counter = label("读取照片中…", 13, WHITE, true);
        stats.addView(counter, new LinearLayout.LayoutParams(0, -1, 1));
        TextView rescan = label("刷新相册", 12, MUTED, false);
        rescan.setGravity(Gravity.CENTER);
        rescan.setOnClickListener(v -> {
            if (hasAccess()) scan(); else requestAccess();
        });
        stats.addView(rescan, new LinearLayout.LayoutParams(dp(86), dp(44)));

        FrameLayout track = new FrameLayout(this);
        track.setBackground(shape(SURFACE, 3));
        root.addView(track, new LinearLayout.LayoutParams(-1, dp(4)));
        progressFill = new View(this);
        progressFill.setBackground(shape(MINT, 3));
        track.addView(progressFill, new FrameLayout.LayoutParams(0, -1));
        track.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> updateProgress());

        canvas = new FrameLayout(this);
        canvas.setBackground(shape(SURFACE, 24));
        canvas.setClipToOutline(true);
        LinearLayout.LayoutParams canvasLp = new LinearLayout.LayoutParams(-1, 0, 1);
        canvasLp.topMargin = dp(16);
        root.addView(canvas, canvasLp);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("当前照片");
        canvas.addView(image, new FrameLayout.LayoutParams(-1, -1));
        emptyMessage = label("", 17, WHITE, false);
        emptyMessage.setGravity(Gravity.CENTER);
        emptyMessage.setPadding(dp(30), dp(30), dp(30), dp(30));
        canvas.addView(emptyMessage, new FrameLayout.LayoutParams(-1, -1));
        View.OnTouchListener gestures = (v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                touchX = event.getX(); touchY = event.getY(); return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = event.getX() - touchX, dy = event.getY() - touchY;
                if (Math.max(Math.abs(dx), Math.abs(dy)) > dp(75)) {
                    if (Math.abs(dx) > Math.abs(dy)) swipe(dx > 0 ? "right" : "left");
                    else swipe(dy > 0 ? "down" : "up");
                } else v.performClick();
                return true;
            }
            return true;
        };
        image.setOnTouchListener(gestures);
        canvas.setOnTouchListener(gestures);

        detail = label("", 14, WHITE, true);
        detail.setSingleLine(true);
        detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams detailLp = new LinearLayout.LayoutParams(-1, dp(30));
        detailLp.topMargin = dp(14);
        root.addView(detail, detailLp);
        hint = label("上滑跳过  ·  下滑回收  ·  右滑收藏  ·  左滑回看", 12, MUTED, false);
        root.addView(hint, new LinearLayout.LayoutParams(-1, dp(30)));

        actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(-1, dp(70));
        actionLp.topMargin = dp(10);
        root.addView(actions, actionLp);
        renderActions();
    }

    private void action(String text, int background, int foreground, Runnable run) {
        TextView button = label(text, 14, foreground, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(shape(background, 20));
        button.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(56), 1);
        lp.rightMargin = dp(8);
        actions.addView(button, lp);
    }

    private void renderActions() {
        if (actions == null) return;
        actions.removeAllViews();
        if (favoritesMode) {
            action("返回整理", SURFACE, WHITE, () -> toggleFavorites());
            action("取消收藏", SURFACE, MINT, () -> updateCurrent(1));
            action("下一张", MINT, BG, this::nextFavorite);
        } else {
            action("回收站", SURFACE, CORAL, this::requestTrash);
            action("跳过", SURFACE, WHITE, () -> updateCurrent(1));
            action("收藏", MINT, BG, () -> updateCurrent(2));
        }
    }

    private boolean hasAccess() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED) return true;
            return Build.VERSION.SDK_INT >= 34 && checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAccess() {
        if (Build.VERSION.SDK_INT >= 34) {
            requestPermissions(new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}, PERMISSION_REQUEST);
        } else if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.READ_MEDIA_IMAGES}, PERMISSION_REQUEST);
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, PERMISSION_REQUEST);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == PERMISSION_REQUEST) {
            if (hasAccess()) scan(); else showPermission();
        }
    }

    private void showPermission() {
        photos.clear(); current = -1;
        render();
        emptyMessage.setText("让照片重新与你相遇\n\n允许读取相册后，就可以随机整理。\n选“允许所有照片”才能浏览完整相册。");
        actions.removeAllViews();
        action("选择可访问的照片", MINT, BG, this::requestAccess);
    }

    private void scan() {
        if (busy) return;
        busy = true;
        emptyMessage.setVisibility(View.VISIBLE);
        emptyMessage.setText("正在整理这段回忆…");
        worker.execute(() -> {
            List<Photo> found = new ArrayList<>();
            String error = null;
            String[] columns = {MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATE_ADDED};
            try (Cursor cursor = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    columns, null, null, MediaStore.Images.Media.DATE_ADDED + " DESC")) {
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        long date = cursor.getLong(3);
                        if (date <= 0) date = cursor.getLong(4) * 1000;
                        found.add(new Photo(cursor.getLong(0), cursor.getString(1), cursor.getString(2), date));
                    }
                }
                database.merge(found);
            } catch (Exception e) {
                error = "读取相册失败，请检查照片权限后刷新。";
            }
            String finalError = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                if (finalError != null) {
                    emptyMessage.setText(finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                long previousId = currentPhoto() == null ? -1 : currentPhoto().id;
                photos.clear(); photos.addAll(found);
                favoritesMode = false;
                long savedId = getPreferences(MODE_PRIVATE).getLong("current_photo", previousId);
                current = indexOf(savedId);
                if (current < 0 || photos.get(current).status != 0) current = nextPending(-1);
                renderActions(); render();
            });
        });
    }

    private int indexOf(long id) {
        for (int i = 0; i < photos.size(); i++) if (photos.get(i).id == id) return i;
        return -1;
    }

    private int nextPending(int after) {
        if (photos.isEmpty()) return -1;
        for (int step = 1; step <= photos.size(); step++) {
            int i = (after + step) % photos.size();
            if (photos.get(i).status == 0) return i;
        }
        return -1;
    }

    private Photo currentPhoto() {
        if (favoritesMode) {
            List<Photo> list = favoritePhotos();
            return favoriteIndex >= 0 && favoriteIndex < list.size() ? list.get(favoriteIndex) : null;
        }
        return current >= 0 && current < photos.size() ? photos.get(current) : null;
    }

    private List<Photo> favoritePhotos() {
        List<Photo> list = new ArrayList<>();
        for (Photo p : photos) if (p.status == 2) list.add(p);
        return list;
    }

    private void updateProgress() {
        if (progressFill == null || progressFill.getParent() == null) return;
        int done = 0;
        for (Photo p : photos) if (p.status != 0) done++;
        View parent = (View) progressFill.getParent();
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) progressFill.getLayoutParams();
        params.width = photos.isEmpty() ? 0 : Math.round(parent.getWidth() * done / (float) photos.size());
        progressFill.setLayoutParams(params);
    }

    private void render() {
        Photo photo = currentPhoto();
        int done = 0;
        for (Photo p : photos) if (p.status != 0) done++;
        title.setText(favoritesMode ? "我的收藏" : "拾光整理");
        favoritesButton.setText(favoritesMode ? "返回" : "♡  收藏");
        counter.setText(favoritesMode ? "已收藏 " + favoritePhotos().size() + " 张" : "已整理 " + done + " / " + photos.size());
        updateProgress();
        hint.setText(favoritesMode ? "左右滑动浏览收藏  ·  下滑放入回收站" : "上滑跳过  ·  下滑回收  ·  右滑收藏  ·  左滑回看");
        imageGeneration++;
        image.setImageDrawable(null);
        if (photo == null) {
            image.setVisibility(View.GONE);
            emptyMessage.setVisibility(View.VISIBLE);
            emptyMessage.setText(favoritesMode ? "还没有收藏照片\n\n返回整理，右滑喜欢的照片。" :
                    photos.isEmpty() ? "相册里暂时没有可访问的照片。\n\n可以点“刷新相册”重新选择照片。" :
                    "这些照片都看过啦\n\n随时回来，新的照片会加入队列。左滑可回看上一张。");
            detail.setText(photos.isEmpty() ? "" : "今天就到这里");
            return;
        }
        emptyMessage.setVisibility(View.GONE);
        image.setVisibility(View.VISIBLE);
        image.setContentDescription(photo.name + "，" + photo.album);
        String date = photo.takenAt > 0 ? DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.CHINA).format(new Date(photo.takenAt)) : "未知日期";
        detail.setText(date + "  ·  " + photo.album);
        if (!favoritesMode) getPreferences(MODE_PRIVATE).edit().putLong("current_photo", photo.id).apply();
        int generation = imageGeneration;
        images.execute(() -> {
            Bitmap bitmap = null;
            try { bitmap = getContentResolver().loadThumbnail(photo.uri(), new Size(1800, 1800), null); }
            catch (Exception ignored) { }
            Bitmap result = bitmap;
            runOnUiThread(() -> {
                if (isDestroyed() || generation != imageGeneration) return;
                if (result != null) image.setImageBitmap(result);
                else {
                    image.setVisibility(View.GONE);
                    emptyMessage.setVisibility(View.VISIBLE);
                    emptyMessage.setText("这张照片暂时无法读取。\n可以跳过，或刷新相册。");
                }
            });
        });
    }

    private void swipe(String direction) {
        if (busy) return;
        if (!favoritesMode && currentPhoto() == null && "left".equals(direction)) {
            previous();
            return;
        }
        if (currentPhoto() == null) return;
        if (favoritesMode) {
            switch (direction) {
                case "left": previousFavorite(); break;
                case "right": nextFavorite(); break;
                case "down": requestTrash(); break;
                default: toggleFavorites(); break;
            }
        } else {
            switch (direction) {
                case "left": previous(); break;
                case "right": updateCurrent(2); break;
                case "down": requestTrash(); break;
                default: updateCurrent(1); break;
            }
        }
    }

    private void previous() {
        int start = current < 0 ? photos.size() : current;
        for (int i = start - 1; i >= 0; i--) {
            if (photos.get(i).status != 3) { current = i; render(); return; }
        }
        Toast.makeText(this, "已经是这一轮的第一张", Toast.LENGTH_SHORT).show();
    }

    private void toggleFavorites() {
        if (busy) return;
        favoritesMode = !favoritesMode;
        favoriteIndex = 0;
        if (!favoritesMode && current < 0) current = nextPending(-1);
        renderActions(); render();
    }

    private void nextFavorite() {
        int size = favoritePhotos().size();
        if (size > 0) favoriteIndex = (favoriteIndex + 1) % size;
        render();
    }

    private void previousFavorite() {
        int size = favoritePhotos().size();
        if (size > 0) favoriteIndex = (favoriteIndex + size - 1) % size;
        render();
    }

    private void updateCurrent(int status) {
        if (busy) return;
        Photo photo = currentPhoto();
        if (photo == null) return;
        busy = true;
        worker.execute(() -> {
            boolean success = true;
            try { database.setStatus(photo.id, status); }
            catch (Exception e) { success = false; }
            boolean saved = success;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                if (!saved) { Toast.makeText(this, "保存失败，请重试", Toast.LENGTH_SHORT).show(); return; }
                photo.status = status;
                if (favoritesMode) {
                    if (favoriteIndex >= favoritePhotos().size()) favoriteIndex = 0;
                } else {
                    current = nextPending(current);
                }
                render();
            });
        });
    }

    private void requestTrash() {
        if (busy) return;
        Photo photo = currentPhoto();
        if (photo == null) return;
        try {
            pendingTrashId = photo.id;
            IntentSender sender = MediaStore.createTrashRequest(getContentResolver(), java.util.Collections.singletonList(photo.uri()), true).getIntentSender();
            startIntentSenderForResult(sender, TRASH_REQUEST, null, 0, 0, 0);
        } catch (Exception e) {
            pendingTrashId = -1;
            Toast.makeText(this, "无法打开系统回收站确认，请刷新相册后重试", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != TRASH_REQUEST) return;
        long id = pendingTrashId;
        pendingTrashId = -1;
        if (result != RESULT_OK || id < 0) return;
        busy = true;
        worker.execute(() -> {
            boolean success = true;
            try { database.setStatus(id, 3); }
            catch (Exception e) { success = false; }
            boolean saved = success;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                if (!saved) { scan(); return; }
                int index = indexOf(id);
                if (index < 0) { scan(); return; }
                Photo photo = photos.get(index);
                photo.status = 3;
                if (favoritesMode) {
                    if (favoriteIndex >= favoritePhotos().size()) favoriteIndex = 0;
                } else {
                    current = nextPending(index);
                }
                render();
            });
        });
    }
}
