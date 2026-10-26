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
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Size;
import android.util.LruCache;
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
    private int BG, SURFACE, WHITE, MUTED, MINT, CORAL;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService images = Executors.newFixedThreadPool(2);
    private volatile Size thumbnailSize = new Size(1080, 1440);
    private final DateFormat photoDate = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.CHINA);
    private final List<Photo> photos = new ArrayList<>();
    private PhotoSummary photoSummary;
    private PhotoDatabase database;
    private LinearLayout root, actions, metadata;
    private final List<PhotoActionButton> actionButtons = new ArrayList<>();
    private int actionMode = -1;
    private boolean actionBatchLarge;
    private SwipeCard canvas;
    private ImageView image;
    private FrameLayout deck;
    private SwipeCard backCard;
    private ImageView backImage;

    private Bitmap displayedImage;
    private Photo nextPreview, previousPreview;
    private String dragDirection = "left";
    private boolean backdropDeferred;
    private float dragProgress;
    private boolean previousAvailable;
    private final LruCache<Long, Bitmap> thumbnails = new LruCache<>((int) Math.min(48L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(Long key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private final java.util.Set<Long> prefetching = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private TextView title, counter, detail, albumDetail, emptyMessage, trashCount;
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
    private boolean detailsOpened;
    private PendingSwipe pendingSwipe;

    private static final class PendingSwipe {
        final Photo photo;
        final int status;
        boolean animationFinished;
        Boolean saved;
        PendingSwipe(Photo photo, int status) { this.photo = photo; this.status = status; }
    }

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
        BG=getColor(R.color.canvas); SURFACE=getColor(R.color.control_surface);
        WHITE=getColor(R.color.ink); MUTED=getColor(R.color.secondary_ink);
        MINT=getColor(R.color.favorite); CORAL=getColor(R.color.recycle);
        buildUi();
        getWindow().getInsetsController().setSystemBarsAppearance(
                (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES ? 0 :
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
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
        if (detailsOpened && !busy) {
            detailsOpened = false;
            thumbnails.evictAll();
            if (hasAccess()) render();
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
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,insets) -> {
            android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            root.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
        });
        setContentView(root);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(24),0,dp(12),0);
        root.addView(header,new LinearLayout.LayoutParams(-1,dp(60)));
        title=label("拾光整理",20,WHITE,true);header.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        favoritesButton=iconButton(R.drawable.ic_favorite,"收藏夹",MUTED,Color.TRANSPARENT,48);
        favoritesButton.setOnClickListener(v -> {if(!canvas.isTransitioning())toggleFavorites();});
        header.addView(favoritesButton,new LinearLayout.LayoutParams(dp(48),dp(48)));
        FrameLayout trashControl=new FrameLayout(this);header.addView(trashControl,new LinearLayout.LayoutParams(dp(48),dp(48)));
        trashButton=iconButton(R.drawable.ic_trash,"待回收 0",MUTED,Color.TRANSPARENT,48);trashButton.setOnClickListener(v -> toggleTrash());
        trashControl.addView(trashButton,new FrameLayout.LayoutParams(-1,-1));
        trashCount=label("",10,BG,true);trashCount.setGravity(Gravity.CENTER);trashCount.setMinWidth(dp(15));
        trashCount.setPadding(dp(3),0,dp(3),0);trashCount.setBackground(shape(CORAL,8));
        trashCount.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams countLp=new FrameLayout.LayoutParams(-2,dp(15),Gravity.TOP|Gravity.END);countLp.topMargin=dp(3);countLp.setMarginEnd(dp(2));
        trashControl.addView(trashCount,countLp);
        ImageButton more=iconButton(R.drawable.ic_more,"更多",MUTED,Color.TRANSPARENT,48);more.setOnClickListener(v -> showMenu(more));
        header.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout progress=new LinearLayout(this);progress.setGravity(Gravity.CENTER_VERTICAL);progress.setPadding(dp(24),0,dp(24),0);
        root.addView(progress,new LinearLayout.LayoutParams(-1,dp(Math.max(24,24*getResources().getConfiguration().fontScale))));
        counter=label("读取照片中…",12,MUTED,false);counter.setId(R.id.review_progress);
        progress.addView(counter,new LinearLayout.LayoutParams(0,-1,1));
        FrameLayout track=new FrameLayout(this);track.setBackground(shape(SURFACE,2));
        progress.addView(track,new LinearLayout.LayoutParams(dp(80),dp(2)));
        progressFill=new View(this);progressFill.setBackground(shape(MINT,2));track.addView(progressFill,new FrameLayout.LayoutParams(0,-1));
        track.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {if(r-l!=or-ol)updateProgress();});
        deck=new FrameLayout(this);deck.setClipChildren(true);deck.setClipToPadding(true);
        LinearLayout.LayoutParams deckLp=new LinearLayout.LayoutParams(-1,0,1);deckLp.topMargin=dp(8);deckLp.bottomMargin=dp(8);
        root.addView(deck,deckLp);
        backCard=new SwipeCard(this);backCard.setEnabled(false);backCard.setTranslationZ(0);
        backCard.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        backCard.setOnClickListener(v -> openDetails());backCard.setContentDescription("查看照片");
        backCard.setBackground(shape(SURFACE,16));
        backImage=new ImageView(this);backImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        backImage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        backCard.addView(backImage,new FrameLayout.LayoutParams(-1,-1));backCard.setVisibility(View.INVISIBLE);
        deck.addView(backCard,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        canvas=new SwipeCard(this);canvas.setBackground(shape(SURFACE,16));canvas.setTranslationZ(dp(1));
        canvas.setContentDescription("查看照片");canvas.setOnClickListener(v -> openDetails());
        deck.addView(canvas,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setContentDescription("当前照片");
        canvas.addView(image,new FrameLayout.LayoutParams(-1,-1));
        emptyMessage=label("",17,MUTED,false);emptyMessage.setGravity(Gravity.CENTER);emptyMessage.setPadding(dp(32),0,dp(32),0);
        emptyMessage.setTranslationZ(dp(2));deck.addView(emptyMessage,new FrameLayout.LayoutParams(-1,-1));
        deck.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if(r-l!=or-ol||b-t!=ob-ot){
                thumbnailSize=new Size(Math.max(1,Math.min(1600,r-l-dp(32))),Math.max(1,Math.min(1600,b-t-dp(8))));
                fitCard(canvas,displayedImage);updateBackdrop(dragDirection,0);
            }
        });
        SwipeCard.Listener gestures = new SwipeCard.Listener() {
            @Override public boolean canSwipe(String direction) {
                if (!favoritesMode && !trashMode && "right".equals(direction) && !previousAvailable) return false;
                if (trashMode && "down".equals(direction)) return false;
                return !busy && pendingTrashIds.length == 0 && (photoAvailable
                        || (!favoritesMode && !trashMode && !photos.isEmpty() && "right".equals(direction)));
            }
            @Override public String caption(String direction) {
                if (trashMode) return "up".equals(direction) ? "收藏" : "down".equals(direction) ? "待回收" : "left".equals(direction) ? "下一张" : "上一张";
                if (favoritesMode) return "down".equals(direction) ? trashCaption() :
                        "up".equals(direction) ? "已收藏" : "left".equals(direction) ? "下一张" : "上一张";
                switch (direction) {
                    case "up": return "收藏";
                    case "right": return previousAvailable ? "上一张" : "第一张";
                    case "down": return trashCaption();
                    default: return "下一张";
                }
            }
            @Override public int color(String direction) {
                return "down".equals(direction) ? CORAL : "up".equals(direction) ? MINT : WHITE;
            }
            @Override public int icon(String direction) {
                switch (direction) {
                    case "down": return R.drawable.ic_trash;
                    case "up": return R.drawable.ic_favorite;
                    case "right": return R.drawable.ic_back;
                    default: return R.drawable.ic_next;
                }
            }
            @Override public void onDrag(String direction, float progress) { updateActionFeedback(direction, progress); updateBackdrop(direction, progress); }
            @Override public void onCommit(String direction) { prepareSwipe(direction); }
            @Override public void onSwipe(String direction) { swipe(direction); }
        };
        canvas.setListener(gestures); backCard.setListener(gestures);


        metadata=new LinearLayout(this);metadata.setOrientation(LinearLayout.VERTICAL);metadata.setTranslationZ(dp(2));
        deck.addView(metadata,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        detail=label("",16,WHITE,true);detail.setId(R.id.photo_date);detail.setSingleLine(true);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        detail.setMinHeight(dp(26));metadata.addView(detail,new LinearLayout.LayoutParams(-1,-2));
        albumDetail=label("",12,MUTED,false);albumDetail.setId(R.id.photo_album);albumDetail.setSingleLine(true);albumDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        albumDetail.setMinHeight(dp(21));metadata.addView(albumDetail,new LinearLayout.LayoutParams(-1,-2));
        updateMediaAccess();
        actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER);actions.setPadding(dp(16),dp(2),dp(16),dp(12));
        root.addView(actions,new LinearLayout.LayoutParams(-1,dp(68)));renderActions();
        if(getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
            root.removeView(header);root.removeView(progress);root.removeView(deck);root.removeView(actions);deck.removeView(metadata);
            root.setOrientation(LinearLayout.HORIZONTAL);
            root.addView(deck,new LinearLayout.LayoutParams(0,-1,1));
            LinearLayout side=new LinearLayout(this);side.setOrientation(LinearLayout.VERTICAL);
            root.addView(side,new LinearLayout.LayoutParams(dp(340),-1));
            side.addView(header,new LinearLayout.LayoutParams(-1,dp(60)));
            side.addView(progress,new LinearLayout.LayoutParams(-1,dp(Math.max(24,24*getResources().getConfiguration().fontScale))));
            metadata.setPadding(dp(24),dp(20),dp(24),0);
            side.addView(metadata,new LinearLayout.LayoutParams(-1,-2));
            side.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
            side.addView(actions,new LinearLayout.LayoutParams(-1,dp(68)));
        }
    }

    private ImageButton iconButton(int icon, String caption, int tint, int background, int size) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(tint));
        int padding = dp((size - (size >= 64 ? 28 : 24)) / 2f);
        button.setPadding(padding, padding, padding, padding);
        button.setContentDescription(caption);
        button.setTooltipText(caption);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf((WHITE & 0xFFFFFF)|0x18000000),
                shape(background, size / 2), shape(Color.WHITE, size / 2)));
        button.setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(this, R.animator.button_press));
        return button;
    }

    private void showMenu(View anchor) {
        if (busy || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        PhotoMenu.show(this, anchor, MediaStore.canManageMedia(this), action -> {
            if (action == 3) requestMediaAccess();
            else if (action == 2 || !hasAccess()) requestAccess();
            else scan();
        });
    }

    private void action(String text, int background, int foreground, Runnable run) {
        int icon=R.drawable.ic_next;
        if(text.contains("回收"))icon=R.drawable.ic_trash;
        else if(text.contains("收藏"))icon=R.drawable.ic_favorite;
        else if(text.contains("撤回"))icon=R.drawable.ic_restore;
        else if(text.contains("上一张")||text.contains("返回"))icon=R.drawable.ic_back;
        boolean compact=text.equals("上一张")||text.equals("下一张");
        String direction=text.equals("上一张")?"right":text.equals("下一张")?"left":text.equals("回收")?"down":text.equals("收藏")?"up":"";
        int tint=text.contains("回收")?CORAL:text.contains("收藏")?MINT:WHITE;
        PhotoActionButton button=new PhotoActionButton(this,icon,text,tint,direction,compact);
        button.setOnClickListener(v -> {if(!busy&&!canvas.isTransitioning()&&pendingTrashIds.length==0)run.run();});
        actionButtons.add(button);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(compact?dp(48):0,dp(52),compact?0:1);
        lp.setMargins(dp(4),0,dp(4),0);actions.addView(button,lp);updateActionEnabled(button);
    }

    private void updateActionEnabled(PhotoActionButton button) {
        String text=button.getContentDescription().toString();
        boolean enabled=text.equals("选择照片")||text.equals("返回整理")||currentPhoto()!=null||(text.equals("上一张")&&previousAvailable);
        if(!favoritesMode&&!trashMode&&text.equals("上一张"))enabled=previousAvailable;
        button.setEnabled(enabled);button.setAlpha(enabled?1:.35f);
    }

    private void updateActionFeedback(String direction,float progress) {
        for(PhotoActionButton button:actionButtons)button.feedback(button.direction.equals(direction)?progress:0);
        if(metadata!=null) {
            metadata.animate().cancel();
            float alpha=1-Math.min(1,progress*4);
            if(progress==0&&!canvas.isDragging()&&metadata.getAlpha()<.999f&&android.animation.ValueAnimator.areAnimatorsEnabled())metadata.animate().alpha(1).setDuration(140).start();
            else metadata.setAlpha(alpha);
        }
    }

    private void clearActions() {
        actions.removeAllViews(); actionButtons.clear(); actionMode = -1;
    }

    private void renderActions() {
        if (actions == null) return;
        int mode = trashMode ? 2 : favoritesMode ? 1 : 0;
        boolean large = trashMode && queuedPhotos().size() > 1000;
        if (actionMode == mode && actionBatchLarge == large) {
            for (PhotoActionButton button : actionButtons) updateActionEnabled(button);
            return;
        }
        clearActions(); actionMode = mode; actionBatchLarge = large;
        if (trashMode) {
            action("撤回这张", SURFACE, WHITE, () -> updateCurrent(SwipeDecision.restoredStatus(currentPhoto().status)));
            action("下一张", SURFACE, WHITE, () -> canvas.animateAction("left"));
            action(queuedPhotos().size() > 1000 ? "回收1000张" : "全部回收", CORAL, BG, this::flushTrash);
        } else if (favoritesMode) {
            action("返回整理", SURFACE, WHITE, () -> toggleFavorites());
            action("取消收藏", SURFACE, MINT, () -> updateCurrent(1));
            action("下一张", MINT, BG, () -> canvas.animateAction("left"));
        } else {
            action("上一张", SURFACE, MUTED, () -> canvas.animateAction("right"));
            action("回收", SURFACE, CORAL, () -> canvas.animateAction("down"));
            action("收藏", MINT, BG, () -> canvas.animateAction("up"));
            action("下一张", SURFACE, WHITE, () -> canvas.animateAction("left"));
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
        thumbnails.evictAll();
        photos.clear(); current = -1; favoritesMode = false; trashMode = false;
        invalidatePhotoSummary();
        render();
        emptyMessage.setText("尚未选择照片");
        clearActions();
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
                invalidatePhotoSummary();
                long savedId = getPreferences(MODE_PRIVATE).getLong("current_photo", previousId);
                current = indexOf(savedId);
                if (current < 0 || photos.get(current).status == 3 || SwipeDecision.queued(photos.get(current).status)) current = nextPending(-1);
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

    private int nextReview(int after) {
        for (int i = after + 1; i < photos.size(); i++)
            if (photos.get(i).status != 3 && !SwipeDecision.queued(photos.get(i).status)) return i;
        return -1;
    }

    private void preparePreviews() {
        nextPreview = null; previousPreview = null;
        if (favoritesMode || trashMode) {
            List<Photo> list = trashMode ? queuedPhotos() : favoritePhotos();
            int index = trashMode ? trashIndex : favoriteIndex;
            if (list.size() > 1 && index < list.size()) {
                nextPreview = list.get((index + 1) % list.size());
                previousPreview = list.get((index + list.size() - 1) % list.size());
            }
        } else {
            int next = current >= 0 ? nextReview(current) : -1;
            if (next >= 0) nextPreview = photos.get(next);
            for (int i = (current < 0 ? photos.size() : current) - 1; i >= 0; i--) {
                if (photos.get(i).status != 3 && !SwipeDecision.queued(photos.get(i).status)) { previousPreview = photos.get(i); break; }
            }
        }
        previousAvailable = previousPreview != null;
    }

    private void fitCard(View card, Bitmap bitmap) {
        if (deck.getWidth() == 0 || deck.getHeight() == 0) return;
        boolean captionInDeck=metadata==null||metadata.getParent()==deck;
        int metaHeight=captionInDeck?(metadata==null?dp(47):Math.max(dp(47),metadata.getMeasuredHeight())):0;
        int availableWidth = Math.max(1,deck.getWidth()-dp(32)), availableHeight = Math.max(1,deck.getHeight()-metaHeight-dp(24));
        int width = availableWidth, height = availableHeight;
        if (bitmap != null) {
            float factor = Math.min(availableWidth / (float) bitmap.getWidth(), availableHeight / (float) bitmap.getHeight());
            width = Math.round(bitmap.getWidth() * factor); height = Math.round(bitmap.getHeight() * factor);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
        int top=Math.max(dp(4),(deck.getHeight()-height-metaHeight-(captionInDeck?dp(12):0))/2);
        if (lp.width != width || lp.height != height || lp.topMargin!=top || lp.gravity!=(Gravity.TOP|Gravity.CENTER_HORIZONTAL)) {
            lp.width = width; lp.height = height; lp.gravity = Gravity.TOP|Gravity.CENTER_HORIZONTAL;lp.topMargin=top;card.setLayoutParams(lp);
        }
        if(card==canvas)positionMetadata(width,top+height+dp(12));
    }

    private void positionMetadata(int width,int top) {
        if(metadata==null||metadata.getParent()!=deck)return;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)metadata.getLayoutParams();
        int targetWidth=Math.min(width,Math.max(1,deck.getWidth()-dp(48)));
        if(lp.width!=targetWidth||lp.topMargin!=top){lp.width=targetWidth;lp.topMargin=top;metadata.setLayoutParams(lp);}
    }

    private void updateBackdrop(String direction, float progress) {
        if (backdropDeferred) return;
        float previousProgress = dragProgress;
        dragProgress = progress;
        dragDirection = direction;
        Photo target = "right".equals(direction) ? previousPreview : nextPreview;
        Bitmap bitmap = target == null ? null : thumbnails.get(target.id);
        if (bitmap == null) { backCard.setVisibility(View.INVISIBLE); return; }
        if (!(backImage.getDrawable() instanceof BitmapDrawable) || ((BitmapDrawable)backImage.getDrawable()).getBitmap()!=bitmap)
            backImage.setImageBitmap(bitmap);
        backImage.setVisibility(View.VISIBLE);
        fitCard(backCard, bitmap);
        backCard.setVisibility(View.VISIBLE);
        float amount = Math.max(0, Math.min(1, progress));
        backCard.animate().cancel();
        if (amount == 0 && previousProgress > 0 && !canvas.isDragging()) {
            backCard.animate().scaleX(.965f).scaleY(.965f).translationY(dp(6)).alpha(0)
                    .setDuration(250).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        } else {
            backCard.setScaleX(.965f + amount * .035f); backCard.setScaleY(backCard.getScaleX());
            backCard.setTranslationY(dp(6) * (1 - amount)); backCard.setAlpha(Math.min(1, amount * 2.4f));
        }
    }

    private Bitmap thumbnail(Photo photo) {
        synchronized (photo) {
            Bitmap cached = thumbnails.get(photo.id);
            if (cached != null) return cached;
            try {
                Bitmap decoded = getContentResolver().loadThumbnail(photo.uri(), thumbnailSize, null);
                decoded.prepareToDraw();
                thumbnails.put(photo.id, decoded);
                return decoded;
            } catch (Exception | OutOfMemoryError ignored) { return null; }
        }
    }

    private void prefetch(Photo target, int generation) {
        if (target == null || thumbnails.get(target.id) != null || !prefetching.add(target.id)) return;
        images.execute(() -> {
            thumbnail(target);
            prefetching.remove(target.id);
            runOnUiThread(() -> {
                if (!isDestroyed() && imageGeneration == generation && !backdropDeferred)
                    updateBackdrop(dragDirection, dragProgress);
            });
        });
    }

    private void displayPhoto(Bitmap bitmap, boolean entering, int generation) {
        displayedImage = bitmap;
        if (entering && bitmap != null) {
            // Keep the already-rendered incoming surface, rather than binding it to the outgoing card.
            backdropDeferred = true;
            if (!(backImage.getDrawable() instanceof BitmapDrawable)
                    || ((BitmapDrawable) backImage.getDrawable()).getBitmap() != bitmap) backImage.setImageBitmap(bitmap);
            backImage.setVisibility(View.VISIBLE);
            fitCard(backCard, bitmap);
            backCard.animate().cancel();
            backCard.setVisibility(View.VISIBLE); backCard.setAlpha(1);
            backCard.setScaleX(1); backCard.setScaleY(1); backCard.setTranslationX(0); backCard.setTranslationY(0);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) backCard.getLayoutParams();
            if (backCard.isLaidOut() && backCard.getWidth() == lp.width && backCard.getHeight() == lp.height) {
                promotePreview();
            } else {
                backCard.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        deck.getViewTreeObserver().removeOnPreDrawListener(this);
                        if (!isDestroyed() && imageGeneration == generation) promotePreview();
                        return true;
                    }
                });
            }
            return;
        }
        backdropDeferred = false;
        fitCard(canvas, bitmap);
        if (bitmap != null) image.setImageBitmap(bitmap);
        else {
            image.setVisibility(View.GONE); emptyMessage.setVisibility(View.VISIBLE);
            emptyMessage.setText("无法读取照片");
        }
        canvas.revealInPlace();
        updateBackdrop("left", 0);
    }

    private void promotePreview() {
        SwipeCard retired = canvas;
        ImageView retiredImage = image;
        retired.setVisibility(View.INVISIBLE);
        canvas = backCard; image = backImage;
        backCard = retired; backImage = retiredImage;
        canvas.revealInPlace(); canvas.setTranslationZ(dp(1)); backCard.setTranslationZ(0);
        canvas.setEnabled(true);
        canvas.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        backCard.revealInPlace();
        backCard.setEnabled(false);
        backCard.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        backImage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Photo photo = currentPhoto();
        if (photo != null) image.setContentDescription(photo.name + "，" + photo.album);
        image.setVisibility(View.VISIBLE);
        FrameLayout.LayoutParams promoted=(FrameLayout.LayoutParams)canvas.getLayoutParams();
        positionMetadata(promoted.width,promoted.topMargin+promoted.height+dp(12));
        backdropDeferred = false; dragProgress = 0; dragDirection = "left";
        updateActionFeedback("",0);
        updateBackdrop("left", 0);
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
        return summary().favorites;
    }

    private List<Photo> queuedPhotos() {
        return summary().queued;
    }

    private void invalidatePhotoSummary() { photoSummary = null; }
    private PhotoSummary summary() {
        if (photoSummary == null) photoSummary = new PhotoSummary(photos);
        return photoSummary;
    }

    private String trashCaption() { return mediaManagementAllowed ? "回收" : "待回收"; }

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

    private void openDetails() {
        if (busy || detailsOpened || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        Photo photo = currentPhoto();
        if (photo == null) return;
        detailsOpened = true;
        startActivity(new Intent(this, PhotoViewerActivity.class).setData(photo.uri())
                .putExtra("photo_name", photo.name));
    }

    private void updateProgress() {
        if (progressFill == null || progressFill.getParent() == null) return;
        int done = summary().reviewed;
        View parent = (View) progressFill.getParent();
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) progressFill.getLayoutParams();
        int width = photos.isEmpty() ? 0 : Math.round(parent.getWidth() * done / (float) photos.size());
        if (params.width != width) {
            params.width = width;
            progressFill.setLayoutParams(params);
        }
    }

    private void render() {
        preparePreviews();
        renderActions();
        Photo photo = currentPhoto();
        photoAvailable = photo != null;
        int done = summary().reviewed;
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
                favoritesMode ? "已收藏 " + favoritePhotos().size() + " 张" : done + " / " + photos.size());
        updateProgress();
        imageGeneration++;
        if (photo == null) {
            displayedImage = null; image.setImageDrawable(null); backCard.setVisibility(View.INVISIBLE);
            fitCard(canvas, null);
            image.setVisibility(View.GONE);
            emptyMessage.setVisibility(View.VISIBLE);
            emptyMessage.setText(trashMode ? "没有待回收的照片" : favoritesMode ? "没有收藏的照片" :
                    photos.isEmpty() ? "没有可访问的照片" : done == photos.size() ? "本轮已整理完成" : "已到最后一张");
            detail.setText(""); albumDetail.setText("");
            if (!favoritesMode && !trashMode) getPreferences(MODE_PRIVATE).edit().putLong("current_photo", -1).apply();
            backdropDeferred = false;
            canvas.revealInPlace();
            return;
        }
        emptyMessage.setVisibility(View.GONE);
        image.setVisibility(View.VISIBLE);
        image.setContentDescription(photo.name + "，" + photo.album);
        String date = photo.takenAt > 0 ? photoDate.format(new Date(photo.takenAt)) : "未知日期";
        detail.setText(date); albumDetail.setText(photo.album);
        if (!favoritesMode && !trashMode) getPreferences(MODE_PRIVATE).edit().putLong("current_photo", photo.id).apply();
        int generation = imageGeneration;
        boolean entering = canvas.isTransitioning();
        Bitmap cached = thumbnails.get(photo.id);
        if (cached != null) displayPhoto(cached, entering, generation);
        else images.execute(() -> {
            Bitmap result = thumbnail(photo);
            runOnUiThread(() -> {
                if (isDestroyed() || generation != imageGeneration) return;
                displayPhoto(result, entering, generation);
            });
        });
        prefetch(nextPreview, generation);
        prefetch(previousPreview, generation);
    }

    private void swipe(String direction) {
        if (pendingSwipe != null) {
            pendingSwipe.animationFinished = true;
            finishPreparedSwipe();
            return;
        }
        if (busy) return;
        if (trashMode) {
            if ("up".equals(direction)) updateCurrent(2);
            else {
                int size = queuedPhotos().size();
                if (size > 0) trashIndex = (trashIndex + ("right".equals(direction) ? size - 1 : 1)) % size;
                render();
            }
            return;
        }
        if (!favoritesMode && currentPhoto() == null && "right".equals(direction)) {
            previous();
            return;
        }
        if (currentPhoto() == null) return;
        if (favoritesMode) {
            switch (direction) {
                case "left": nextFavorite(); break;
                case "right": previousFavorite(); break;
                case "down": requestTrash(); break;
                default: nextFavorite(); break;
            }
        } else {
            switch (direction) {
                case "right": previous(); break;
                case "up": updateCurrent(2); break;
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
                applySavedStatus(photo, savedStatus);
            });
        });
    }

    private void prepareSwipe(String direction) {
        prefetch("right".equals(direction) ? previousPreview : nextPreview, imageGeneration);
        Photo photo = currentPhoto();
        if (busy || photo == null) return;
        int status;
        if ("down".equals(direction) && !trashMode && !mediaManagementAllowed) status = SwipeDecision.queueStatus(photo.status);
        else if ("up".equals(direction) && !favoritesMode) status = 2;
        else if ("left".equals(direction) && !favoritesMode && !trashMode) status = photo.status == 2 ? 2 : 1;
        else return;
        PendingSwipe decision = new PendingSwipe(photo, status);
        pendingSwipe = decision; busy = true;
        worker.execute(() -> {
            boolean saved = true;
            try { database.setStatus(decision.photo.id, decision.status); }
            catch (Exception error) { saved = false; }
            final boolean success = saved;
            runOnUiThread(() -> {
                if (isDestroyed() || pendingSwipe != decision) return;
                decision.saved = success;
                finishPreparedSwipe();
            });
        });
    }

    private void finishPreparedSwipe() {
        PendingSwipe decision = pendingSwipe;
        if (decision == null || !decision.animationFinished || decision.saved == null) return;
        pendingSwipe = null; busy = false;
        if (!decision.saved) {
            canvas.revealInPlace(); updateActionFeedback("",0);
            Toast.makeText(this, "保存失败，请重试", Toast.LENGTH_SHORT).show();
            render();
            return;
        }
        applySavedStatus(decision.photo, decision.status);
    }

    private void applySavedStatus(Photo photo, int status) {
        photo.status = status;
        invalidatePhotoSummary();
        if (trashMode) {
            if (trashIndex >= queuedPhotos().size()) trashIndex = 0;
        } else if (favoritesMode) {
            if (favoriteIndex >= favoritePhotos().size()) favoriteIndex = 0;
        } else current = nextReview(current);
        render();
    }

    private void requestTrash() {
        if (busy) return;
        Photo photo = currentPhoto();
        if (photo == null) return;
        if (!mediaManagementAllowed) {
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
                invalidatePhotoSummary();
                if (trashMode) {
                    if (trashIndex >= queuedPhotos().size()) trashIndex = 0;
                } else if (favoritesMode) {
                    if (favoriteIndex >= favoritePhotos().size()) favoriteIndex = 0;
                } else {
                    current = nextReview(current);
                }
                render();
            });
        });
    }
}
