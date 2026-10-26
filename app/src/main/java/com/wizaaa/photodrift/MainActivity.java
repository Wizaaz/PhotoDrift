package com.wizaaa.photodrift;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.window.OnBackInvokedDispatcher;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.PopupMenu;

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
    private static final int BG = Color.rgb(18, 20, 24);
    private static final int SURFACE = Color.rgb(33, 37, 44);
    private static final int WHITE = Color.rgb(239, 241, 245);
    private static final int MUTED = Color.rgb(167, 172, 181);
    private static final int MINT = Color.rgb(205, 198, 255);
    private static final int CORAL = Color.rgb(241, 181, 173);

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService images = Executors.newSingleThreadExecutor();
    private final List<Photo> photos = new ArrayList<>();
    private PhotoDatabase database;
    private LinearLayout root, actions;
    private SwipeCard canvas;
    private ImageView image;
    private TextView title, counter, detail, emptyMessage, trashCount;
    private ImageButton favoritesButton, trashButton;
    private View progressFill;
    private int current = -1;
    private int favoriteIndex = 0;
    private int imageGeneration = 0;
    private boolean favoritesMode = false;
    private boolean trashMode = false;
    private int trashIndex = 0;
    private boolean busy = false;
    private long[] pendingTrashIds = new long[0];
    private boolean returningFromSettings;
    private boolean mediaManagementAllowed;
    private boolean photoAvailable;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        database = new PhotoDatabase(this);
        if (state != null) {
            pendingTrashIds = state.getLongArray("pendingTrashIds");
            if (pendingTrashIds == null) pendingTrashIds = new long[0];
            favoritesMode = state.getBoolean("favoritesMode");
            trashMode = state.getBoolean("trashMode");
            favoriteIndex = state.getInt("favoriteIndex");
            trashIndex = state.getInt("trashIndex");
            returningFromSettings = state.getBoolean("returningFromSettings");
        }
        buildUi();
        getWindow().getInsetsController().setSystemBarsAppearance(0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
            if (busy || canvas.isTransitioning()) return;
            if (trashMode) toggleTrash();
            else if (favoritesMode) toggleFavorites();
            else finish();
        });
        if (hasAccess()) scan(); else showPermission();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putLongArray("pendingTrashIds", pendingTrashIds);
        out.putBoolean("favoritesMode", favoritesMode);
        out.putBoolean("trashMode", trashMode);
        out.putInt("favoriteIndex", favoriteIndex);
        out.putInt("trashIndex", trashIndex);
        out.putBoolean("returningFromSettings", returningFromSettings);
        super.onSaveInstanceState(out);
    }

    @Override protected void onResume() {
        super.onResume();
        updateMediaAccess();
        if (!hasAccess() && !photos.isEmpty()) showPermission();
        if (returningFromSettings) {
            returningFromSettings = false;
            if (hasAccess()) scan(); else showPermission();
        }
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
        root.addView(header, new LinearLayout.LayoutParams(-1, dp(56)));
        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        title = label("拾光整理", 24, WHITE, true);
        heading.addView(title);
        favoritesButton = iconButton(R.drawable.ic_favorite, "收藏夹", MINT, Color.TRANSPARENT, 48);
        favoritesButton.setOnClickListener(v -> { if (!canvas.isTransitioning()) toggleFavorites(); });
        header.addView(favoritesButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        FrameLayout trashControl = new FrameLayout(this);
        header.addView(trashControl, new LinearLayout.LayoutParams(dp(48), dp(48)));
        trashButton = iconButton(R.drawable.ic_trash, "待回收 0", MUTED, Color.TRANSPARENT, 48);
        trashButton.setOnClickListener(v -> toggleTrash());
        trashControl.addView(trashButton, new FrameLayout.LayoutParams(-1, -1));
        trashCount = label("", 10, BG, true);
        trashCount.setGravity(Gravity.CENTER);
        trashCount.setMinWidth(dp(16));
        trashCount.setPadding(dp(3), 0, dp(3), 0);
        trashCount.setBackground(shape(CORAL, 8));
        trashCount.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(-2, dp(16), Gravity.TOP | Gravity.END);
        badgeLp.setMargins(0, dp(3), dp(2), 0);
        trashControl.addView(trashCount, badgeLp);
        ImageButton more = iconButton(R.drawable.ic_more, "更多", MUTED, Color.TRANSPARENT, 48);
        more.setOnClickListener(v -> showMenu(more));
        header.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout stats = new LinearLayout(this);
        stats.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams statsLp = new LinearLayout.LayoutParams(-1, dp(32));
        statsLp.topMargin = dp(4);
        root.addView(stats, statsLp);
        counter = label("读取照片中…", 12, MUTED, false);
        stats.addView(counter, new LinearLayout.LayoutParams(0, -1, 1));

        FrameLayout track = new FrameLayout(this);
        track.setBackground(shape(SURFACE, 3));
        root.addView(track, new LinearLayout.LayoutParams(-1, dp(2)));
        progressFill = new View(this);
        progressFill.setBackground(shape(MINT, 3));
        track.addView(progressFill, new FrameLayout.LayoutParams(0, -1));
        track.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> updateProgress());

        FrameLayout deck = new FrameLayout(this);
        deck.setClipChildren(false);
        deck.setClipToPadding(false);
        LinearLayout.LayoutParams deckLp = new LinearLayout.LayoutParams(-1, 0, 1);
        deckLp.topMargin = dp(16);
        root.addView(deck, deckLp);
        View backCard = new View(this);
        backCard.setBackground(shape(Color.rgb(38, 47, 57), 24));
        FrameLayout.LayoutParams backLp = new FrameLayout.LayoutParams(-1, -1);
        backLp.setMargins(dp(10), dp(12), dp(10), 0);
        backCard.setRotation(-2);
        deck.addView(backCard, backLp);
        canvas = new SwipeCard(this);
        canvas.setBackground(shape(SURFACE, 24));
        FrameLayout.LayoutParams canvasLp = new FrameLayout.LayoutParams(-1, -1);
        canvasLp.bottomMargin = dp(10);
        deck.addView(canvas, canvasLp);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("当前照片");
        canvas.addView(image, new FrameLayout.LayoutParams(-1, -1));
        emptyMessage = label("", 17, WHITE, false);
        emptyMessage.setGravity(Gravity.CENTER);
        emptyMessage.setPadding(dp(30), dp(30), dp(30), dp(30));
        canvas.addView(emptyMessage, new FrameLayout.LayoutParams(-1, -1));
        canvas.setListener(new SwipeCard.Listener() {
            @Override public boolean canSwipe(String direction) {
                return !busy && pendingTrashIds.length == 0 && (photoAvailable
                        || (!favoritesMode && !trashMode && !photos.isEmpty() && "left".equals(direction)));
            }
            @Override public String caption(String direction) {
                if (trashMode) return "up".equals(direction) ? "↑ 撤回" : "left".equals(direction) ? "← 上一张" : "→ 下一张";
                if (favoritesMode) return "down".equals(direction) ? trashCaption() :
                        "up".equals(direction) ? "↑ 返回整理" : "left".equals(direction) ? "← 上一张" : "→ 下一张";
                switch (direction) {
                    case "right": return "♥ 收藏";
                    case "left": return "← 回看";
                    case "down": return trashCaption();
                    default: return "↑ 跳过";
                }
            }
            @Override public int color(String direction) {
                return "down".equals(direction) && !trashMode ? CORAL : "right".equals(direction) ? MINT : WHITE;
            }
            @Override public void onSwipe(String direction) { swipe(direction); }
        });

        detail = label("", 13, MUTED, false);
        detail.setGravity(Gravity.CENTER);
        detail.setSingleLine(true);
        detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams detailLp = new LinearLayout.LayoutParams(-1, dp(30));
        detailLp.topMargin = dp(14);
        root.addView(detail, detailLp);
        updateMediaAccess();

        actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(-1, dp(100));
        actionLp.topMargin = dp(6);
        root.addView(actions, actionLp);
        renderActions();
    }

    private ImageButton iconButton(int icon, String caption, int tint, int background, int size) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(tint));
        int padding = dp((size - (size >= 64 ? 28 : 24)) / 2f);
        button.setPadding(padding, padding, padding, padding);
        button.setContentDescription(caption);
        button.setTooltipText(caption);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28FFFFFF),
                shape(background, size / 2), shape(Color.WHITE, size / 2)));
        button.setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(this, R.animator.button_press));
        return button;
    }

    private void showMenu(View anchor) {
        if (busy || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "刷新相册");
        menu.getMenu().add(0, 2, 1, "选择照片");
        menu.getMenu().add(0, 3, 2, "免确认回收").setCheckable(true).setChecked(MediaStore.canManageMedia(this));
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 3) requestMediaAccess();
            else if (item.getItemId() == 2 || !hasAccess()) requestAccess();
            else scan();
            return true;
        });
        menu.show();
    }

    private void action(String text, int background, int foreground, Runnable run) {
        int icon = R.drawable.ic_next;
        if (text.contains("回收")) icon = R.drawable.ic_trash;
        else if (text.contains("收藏")) icon = R.drawable.ic_favorite;
        else if (text.contains("跳过")) icon = R.drawable.ic_up;
        else if (text.contains("撤回")) icon = R.drawable.ic_restore;
        else if (text.contains("回看") || text.contains("返回")) icon = R.drawable.ic_back;
        int size = background == MINT ? 72 : text.equals("回看") ? 48 : 64;
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setGravity(Gravity.CENTER);
        ImageButton button = iconButton(icon, text, foreground, background, size);
        button.setOnClickListener(v -> {
            if (!busy && !canvas.isTransitioning() && pendingTrashIds.length == 0) run.run();
        });
        boolean enabled = text.equals("选择照片") || text.equals("返回整理") || currentPhoto() != null
                || (text.equals("回看") && !photos.isEmpty());
        button.setEnabled(enabled);
        group.setAlpha(enabled ? 1 : .35f);
        FrameLayout iconSlot = new FrameLayout(this);
        iconSlot.addView(button, new FrameLayout.LayoutParams(dp(size), dp(size), Gravity.CENTER));
        group.addView(iconSlot, new LinearLayout.LayoutParams(-1, dp(72)));
        TextView caption = label(text, 12, MUTED, false);
        caption.setGravity(Gravity.CENTER);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        caption.setSingleLine(true);
        LinearLayout.LayoutParams captionLp = new LinearLayout.LayoutParams(-1, dp(20));
        captionLp.topMargin = dp(6);
        group.addView(caption, captionLp);
        actions.addView(group, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void renderActions() {
        if (actions == null) return;
        actions.removeAllViews();
        if (trashMode) {
            action("撤回这张", SURFACE, WHITE, () -> canvas.animateAction("up"));
            action("下一张", SURFACE, WHITE, () -> canvas.animateAction("right"));
            action(queuedPhotos().size() > 1000 ? "回收1000张" : "全部回收", CORAL, BG, this::flushTrash);
        } else if (favoritesMode) {
            action("返回整理", SURFACE, WHITE, () -> toggleFavorites());
            action("取消收藏", SURFACE, MINT, () -> updateCurrent(1));
            action("下一张", MINT, BG, () -> canvas.animateAction("right"));
        } else {
            action("回看", SURFACE, MUTED, () -> canvas.animateAction("left"));
            action("回收", SURFACE, CORAL, () -> canvas.animateAction("down"));
            action("跳过", SURFACE, WHITE, () -> canvas.animateAction("up"));
            action("收藏", MINT, BG, () -> canvas.animateAction("right"));
        }
    }

    private boolean hasAccess() {
        return checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAccess() {
        requestPermissions(new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}, PERMISSION_REQUEST);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == PERMISSION_REQUEST) {
            if (hasAccess()) scan(); else showPermission();
        }
    }

    private void showPermission() {
        photos.clear(); current = -1; favoritesMode = false; trashMode = false;
        render();
        emptyMessage.setText("尚未选择照片");
        actions.removeAllViews();
        action("选择照片", MINT, BG, this::requestAccess);
    }

    private void scan() {
        if (busy || pendingTrashIds.length != 0 || canvas.isTransitioning()) return;
        busy = true;
        emptyMessage.setVisibility(View.VISIBLE);
        emptyMessage.setText("正在读取照片…");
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
                long savedId = getPreferences(MODE_PRIVATE).getLong("current_photo", previousId);
                current = indexOf(savedId);
                if (current < 0 || photos.get(current).status != 0) current = nextPending(-1);
                favoriteIndex = Math.min(favoriteIndex, Math.max(0, favoritePhotos().size() - 1));
                trashIndex = Math.min(trashIndex, Math.max(0, queuedPhotos().size() - 1));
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
        if (trashMode) {
            List<Photo> list = queuedPhotos();
            return trashIndex >= 0 && trashIndex < list.size() ? list.get(trashIndex) : null;
        }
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

    private List<Photo> queuedPhotos() {
        List<Photo> list = new ArrayList<>();
        for (Photo p : photos) if (SwipeDecision.queued(p.status)) list.add(p);
        return list;
    }

    private String trashCaption() { return mediaManagementAllowed ? "↓ 回收" : "↓ 待回收"; }

    private void updateMediaAccess() {
        mediaManagementAllowed = MediaStore.canManageMedia(this);
    }

    private void requestMediaAccess() {
        if (busy || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        if (!hasAccess()) { requestAccess(); return; }
        try {
            returningFromSettings = true;
            startActivity(new Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            returningFromSettings = false;
            Toast.makeText(this, "无法打开系统设置", Toast.LENGTH_SHORT).show();
        }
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
        renderActions();
        Photo photo = currentPhoto();
        photoAvailable = photo != null;
        int done = 0;
        for (Photo p : photos) if (p.status != 0) done++;
        title.setText(trashMode ? "待回收" : favoritesMode ? "我的收藏" : "拾光整理");
        favoritesButton.setContentDescription(favoritesMode ? "返回整理" : "收藏夹");
        favoritesButton.setTooltipText(favoritesMode ? "返回整理" : "收藏夹");
        favoritesButton.setImageResource(favoritesMode ? R.drawable.ic_back : R.drawable.ic_favorite);
        trashButton.setContentDescription(trashMode ? "返回整理" : "待回收 " + queuedPhotos().size());
        trashButton.setTooltipText(trashMode ? "返回整理" : "待回收");
        trashButton.setImageResource(trashMode ? R.drawable.ic_back : R.drawable.ic_trash);
        int queuedCount = queuedPhotos().size();
        trashCount.setText(queuedCount > 99 ? "99+" : Integer.toString(queuedCount));
        trashCount.setVisibility(!trashMode && queuedCount > 0 ? View.VISIBLE : View.GONE);
        counter.setText(trashMode ? "等待回收 " + queuedPhotos().size() + " 张" :
                favoritesMode ? "已收藏 " + favoritePhotos().size() + " 张" : "已整理 " + done + " / " + photos.size());
        updateProgress();
        imageGeneration++;
        image.setImageDrawable(null);
        if (photo == null) {
            image.setVisibility(View.GONE);
            emptyMessage.setVisibility(View.VISIBLE);
            emptyMessage.setText(trashMode ? "没有待回收的照片" : favoritesMode ? "没有收藏的照片" :
                    photos.isEmpty() ? "没有可访问的照片" : "本轮已整理完成");
            detail.setText("");
            canvas.reveal();
            return;
        }
        emptyMessage.setVisibility(View.GONE);
        image.setVisibility(View.VISIBLE);
        image.setContentDescription(photo.name + "，" + photo.album);
        String date = photo.takenAt > 0 ? DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.CHINA).format(new Date(photo.takenAt)) : "未知日期";
        detail.setText(getString(R.string.photo_detail, date, photo.album));
        if (!favoritesMode && !trashMode) getPreferences(MODE_PRIVATE).edit().putLong("current_photo", photo.id).apply();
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
                canvas.reveal();
            });
        });
    }

    private void swipe(String direction) {
        if (busy) return;
        if (trashMode) {
            if ("up".equals(direction)) updateCurrent(SwipeDecision.restoredStatus(currentPhoto().status));
            else {
                int size = queuedPhotos().size();
                if (size > 0) trashIndex = (trashIndex + ("left".equals(direction) ? size - 1 : 1)) % size;
                render();
            }
            return;
        }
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
            if (photos.get(i).status != 3 && !SwipeDecision.queued(photos.get(i).status)) { current = i; render(); return; }
        }
        Toast.makeText(this, "已经是这一轮的第一张", Toast.LENGTH_SHORT).show();
        render();
    }

    private void toggleFavorites() {
        if (busy || pendingTrashIds.length != 0) return;
        if (!hasAccess()) { requestAccess(); return; }
        trashMode = false;
        favoritesMode = !favoritesMode;
        favoriteIndex = 0;
        if (!favoritesMode && current < 0) current = nextPending(-1);
        renderActions(); render();
    }

    private void toggleTrash() {
        if (busy || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        if (!hasAccess()) { requestAccess(); return; }
        trashMode = !trashMode;
        favoritesMode = false;
        trashIndex = 0;
        if (!trashMode && current < 0) current = nextPending(-1);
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
        // Reviewing history must not silently remove an existing favorite when skipping it.
        final int savedStatus = !favoritesMode && !trashMode && status == 1 && photo.status == 2 ? 2 : status;
        busy = true;
        worker.execute(() -> {
            boolean success = true;
            try { database.setStatus(photo.id, savedStatus); }
            catch (Exception e) { success = false; }
            boolean saved = success;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                if (!saved) { Toast.makeText(this, "保存失败，请重试", Toast.LENGTH_SHORT).show(); render(); return; }
                photo.status = savedStatus;
                if (trashMode) {
                    if (trashIndex >= queuedPhotos().size()) trashIndex = 0;
                } else if (favoritesMode) {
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
        if (!MediaStore.canManageMedia(this)) {
            // Keep review uninterrupted even if the user declines special access.
            updateCurrent(SwipeDecision.queueStatus(photo.status));
            return;
        }
        startTrash(java.util.Collections.singletonList(photo));
    }

    private void flushTrash() {
        List<Photo> queued = queuedPhotos();
        if (queued.isEmpty() || busy) return;
        // Android caps each MediaStore request; larger queues are processed in visible batches.
        startTrash(queued.subList(0, Math.min(1000, queued.size())));
    }

    private void startTrash(List<Photo> targets) {
        if (busy || pendingTrashIds.length != 0 || targets.isEmpty()) return;
        List<Uri> uris = new ArrayList<>();
        long[] ids = new long[targets.size()];
        for (int i = 0; i < targets.size(); i++) { uris.add(targets.get(i).uri()); ids[i] = targets.get(i).id; }
        try {
            pendingTrashIds = ids;
            busy = true;
            IntentSender sender = MediaStore.createTrashRequest(getContentResolver(), uris, true).getIntentSender();
            startIntentSenderForResult(sender, TRASH_REQUEST, null, 0, 0, 0);
        } catch (Exception e) {
            pendingTrashIds = new long[0];
            busy = false;
            render();
            Toast.makeText(this, "未能回收，请检查媒体管理权限或刷新相册后重试。", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != TRASH_REQUEST) return;
        long[] ids = pendingTrashIds;
        pendingTrashIds = new long[0];
        if (result != RESULT_OK || ids.length == 0) {
            busy = false;
            if (photos.isEmpty() && hasAccess()) scan(); else render();
            return;
        }
        busy = true;
        worker.execute(() -> {
            boolean success = true;
            try { database.markTrashed(ids); }
            catch (Exception e) { success = false; }
            boolean saved = success;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                if (!saved || photos.isEmpty()) { canvas.reveal(); scan(); return; }
                for (long id : ids) {
                    int index = indexOf(id);
                    if (index >= 0) photos.get(index).status = 3;
                }
                if (trashMode) {
                    if (trashIndex >= queuedPhotos().size()) trashIndex = 0;
                } else if (favoritesMode) {
                    if (favoriteIndex >= favoritePhotos().size()) favoriteIndex = 0;
                } else {
                    current = nextPending(current);
                }
                render();
            });
        });
    }
}
