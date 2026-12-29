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
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.TypefaceSpan;
import android.util.Size;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.window.OnBackInvokedDispatcher;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int PERMISSION_REQUEST = 11;
    private static final int TRASH_REQUEST = 12;
    private static final int OVERVIEW_REQUEST = 13;
    private static final int PICK_REQUEST = 14;
    private static final long READ_TIMEOUT_MS = 12_000;
    private static final int STACK_PEEK_DP = 8;
    private static final int PHOTO_CAPTION_GAP_DP = STACK_PEEK_DP + 16;
    private static final Typeface COUNT_HEAVY = Typeface.create(Typeface.DEFAULT, 900, false);
    private int BG, SURFACE, WHITE, MUTED, MINT, CORAL;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService images = Executors.newFixedThreadPool(2);
    private volatile Size thumbnailSize = new Size(1080, 1440);
    private final SimpleDateFormat photoDate = new SimpleDateFormat("yyyy年M月d日", Locale.CHINA);
    private final List<Photo> photos = new ArrayList<>();
    private final ReviewHistory reviewHistory = new ReviewHistory();
    // Only for this scan. An unreadable photo stays pending in the database.
    private final Set<Long> skipped = new HashSet<>();
    private PhotoSummary photoSummary;
    private String reviewAlbumId,reviewAlbumName;
    private int scopeTotal,scopeReviewed;
    private TextView scopeLabel, screenTitle;
    private AlbumDial albumDial;
    private PhotoPalette palette;
    private ReviewFinish completion;
    private final LruCache<Long, int[]> palettes = new LruCache<>(64);
    private PhotoDatabase database;
    private FrameLayout root;
    private FrameLayout actionBar;
    private int statusInset;
    private int navigationInset;
    private LinearLayout metadata;
    private ActionDock actions;
    private boolean sheetVisible, showActions;
    private final List<PhotoActionButton> actionButtons = new ArrayList<>();
    private final java.util.Map<Integer,ActionRow> actionRows=new java.util.HashMap<>();
    private int activeActionKey=-1;
    private static final class ActionRow {final ActionDock dock;final List<PhotoActionButton> buttons;ActionRow(ActionDock dock,List<PhotoActionButton> buttons){this.dock=dock;this.buttons=buttons;}}
    private SwipeCard canvas;
    private ImageView image;
    private PhotoStage deck;
    private PhotoAura aura;
    private final PhotoDepth depth = new PhotoDepth();
    private PhotoPresentation presentation;
    private SwipeCue swipeCue;
    private FavoriteFlight favoriteFlight;
    private Filmstrip filmstrip;
    private PhotoFlip flip;
    private SwipeCard backCard, spareCard;
    private ImageView backImage;

    private Bitmap displayedImage;
    private Photo nextPreview, previousPreview;
    private String dragDirection = "up";
    private boolean backdropDeferred;
    private boolean returningPreviousPreview;
    private float dragProgress;
    private PreviewPose releasedPreview;
    private boolean previewLanded;
    private boolean previousAvailable;
    private final LruCache<Long, Bitmap> thumbnails = new LruCache<>((int) Math.min(48L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(Long key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private final Map<Photo, CompletableFuture<Bitmap>> imageLoads = new HashMap<>();
    private RollingDate detail;
    private TextView counter, albumDetail, emptyMessage;
    private LinearLayout emptyState, readActions;
    private Button skipPhoto;
    private HeaderIconButton menuButton;
    private LinearLayout libraryTools;
    private ImageButton backButton, overviewButton;
    private int backIcon;
    private int current = -1;
    private int favoriteIndex = 0;
    private int imageGeneration = 0;
    private final Runnable showLoading = () -> {
        emptyMessage.setText(R.string.reading_photo);
        emptyMessage.setVisibility(View.VISIBLE);
    };
    private final Runnable readTimeout = () -> {
        // A stalled provider must not hold a swipe open. Ignore its late result.
        displayPhoto(null, false, ++imageGeneration);
        emptyMessage.setText(R.string.photo_timeout);
    };
    private boolean favoritesMode = false;
    private boolean trashMode = false;
    private int trashIndex = 0;
    private boolean busy = false;
    private long[] pendingTrashIds = new long[0];
    private boolean photoAvailable;
    private boolean detailsOpened;
    private PendingSwipe pendingSwipe;
    private ReviewUndo lastDecision;

    private record ReviewUndo(Photo photo, int status, boolean pending, boolean removeFavorite,
                              boolean queued, SwipeTrail trail) {}
    private SwipeTrail undoTrail;
    private long pendingOverviewId = -1;
    private ArrayList<String> pendingSelectionUris = new ArrayList<>();
    private MotionLayer pageGhost;
    private boolean pageChanging;
    private android.animation.ValueAnimator pageMotion;

    private static final class PendingSwipe {
        final Photo photo;
        final int status;
        boolean animationFinished, changedSystemFavorite;
        Boolean saved;
        String errorMessage;
        PendingSwipe(Photo photo, int status) {
            this.photo = photo;
            this.status = status;
        }
    }

    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(AppAppearance.wrap(base));
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        database = new PhotoDatabase(this);
        reviewAlbumId=getPreferences(MODE_PRIVATE).getString("review_album_id",null);
        reviewAlbumName=getPreferences(MODE_PRIVATE).getString("review_album_name",null);
        if (state != null) {
            reviewHistory.restore(state.getLongArray("review_history"),state.getInt("review_history_position",-1));
            pendingTrashIds = state.getLongArray("pendingTrashIds");
            if (pendingTrashIds == null) pendingTrashIds = new long[0];
            favoritesMode = state.getBoolean("favoritesMode");
            trashMode = state.getBoolean("trashMode");
            favoriteIndex = state.getInt("favoriteIndex");
            trashIndex = state.getInt("trashIndex");
            pendingOverviewId = state.getLong("pendingOverviewId",-1);
            ArrayList<String> selection=state.getStringArrayList("pendingSelectionUris");
            if(selection!=null)pendingSelectionUris=selection;
        }
        BG=getColor(R.color.canvas); SURFACE=getColor(R.color.control_surface);
        WHITE=getColor(R.color.ink); MUTED=getColor(R.color.secondary_ink);
        MINT=AppAppearance.accent(this); CORAL=getColor(R.color.recycle);
        android.graphics.Rect window = getWindowManager().getCurrentWindowMetrics().getBounds();
        thumbnailSize = new Size(Math.max(1, window.width()), Math.max(1, window.height()));
        buildUi();
        WindowAppearance.edgeToEdge(getWindow(),
                (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                        == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
            if (flip.active()) {
                flip.close();
                return;
            }
            if (filmstrip.active()) {
                filmstrip.dismiss();
                return;
            }
            if (busy || canvas.isTransitioning()) return;
            if (trashMode) toggleTrash();
            else if (favoritesMode) toggleFavorites();
            else finish();
        });
        if(!pendingSelectionUris.isEmpty())resolveSelectedPhotos();
        else if (hasAccess()) {
            presentation.prepare();
            scan();
        } else showPermission();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putLongArray("review_history",reviewHistory.snapshot());
        out.putInt("review_history_position",reviewHistory.position());
        out.putLongArray("pendingTrashIds", pendingTrashIds);
        out.putBoolean("favoritesMode", favoritesMode);
        out.putBoolean("trashMode", trashMode);
        out.putInt("favoriteIndex", favoriteIndex);
        out.putInt("trashIndex", trashIndex);
        out.putLong("pendingOverviewId",pendingOverviewId);
        out.putStringArrayList("pendingSelectionUris",pendingSelectionUris);
        super.onSaveInstanceState(out);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!hasAccess() && !photos.isEmpty()) showPermission();
        if (detailsOpened) {
            canvas.setTransitionAlpha(1);
            backCard.setTransitionAlpha(1);
        }
        if (detailsOpened && !busy) {
            detailsOpened = false;
            Photo returning=currentPhoto();
            if(hasAccess()&&returning!=null)worker.execute(()->{
                boolean available=false;long modified=returning.generation;
                try(Cursor cursor=getContentResolver().query(returning.uri(),new String[]{MediaStore.Images.Media._ID,MediaStore.Images.Media.GENERATION_MODIFIED},null,null,null)){available=cursor!=null&&cursor.moveToFirst();if(available)modified=cursor.getLong(1);}catch(Exception ignored){}
                if(!available)runOnUiThread(()->{if(!isDestroyed()&&currentPhoto()==returning){thumbnails.remove(returning.id);scan();}});
                else if(modified!=returning.generation){long changed=modified;runOnUiThread(()->{if(isDestroyed()||currentPhoto()!=returning)return;returning.generation=changed;thumbnails.remove(returning.id);int generation=imageGeneration;images.execute(()->{Bitmap updated=thumbnail(returning);runOnUiThread(()->{if(!isDestroyed()&&imageGeneration==generation&&!pageChanging&&!canvas.isTransitioning()&&currentPhoto()==returning&&updated!=null)displayPhoto(updated,false,generation);});});});}
            });
        }
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (flip != null && flip.active()) return super.dispatchTouchEvent(event);
        if (filmstrip != null && filmstrip.active()) {
            filmstrip.touch(event);
            return true;
        }
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_POINTER_DOWN
                && event.getPointerCount() == 2 && startFilmstrip(event)) return true;
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && presentation != null) {
            presentation.finish();
            android.graphics.Rect bounds = new android.graphics.Rect();
            if (!canvas.getGlobalVisibleRect(bounds) || !bounds.contains((int) event.getRawX(), (int) event.getRawY()))
                canvas.cancelTap();
        }
        return super.dispatchTouchEvent(event);
    }

    private boolean startFilmstrip(android.view.MotionEvent event) {
        if (filmstrip == null || !filmstrip.isLaidOut() || busy || pageChanging || !photoAvailable
                || canvas.isTransitioning() || canvas.isDragging() || favoritesMode || trashMode
                || pendingTrashIds.length != 0 || detailsOpened || currentPhoto() == null) return false;
        android.graphics.Rect bounds = new android.graphics.Rect();
        if (!canvas.getGlobalVisibleRect(bounds) || !bounds.contains((int) event.getRawX(), (int) event.getRawY()))
            return false;
        List<Photo> scope = new ArrayList<>();
        Photo active = currentPhoto();
        int index = -1;
        for (Photo photo : photos) {
            if (!reviewable(photo)) continue;
            if (photo == active) index = scope.size();
            scope.add(photo);
        }
        if (index < 0 || scope.size() < 2) return false;
        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(event);
        cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
        canvas.cancelHold();
        presentation.finish();
        canvas.revealInPlace();
        favoriteFlight.stop();
        menuButton.stopConfirmation();
        swipeCue.clear();
        filmstrip.start(event, scope, index, canvas, backCard, displayedImage, thumbnails, palettes, images,
                this::selectFilmPhoto);
        return true;
    }

    private void selectFilmPhoto(Photo photo) {
        int generation = imageGeneration;
        images.execute(() -> {
            Bitmap bitmap = thumbnail(photo);
            runOnUiThread(() -> {
                if (isDestroyed() || !filmstrip.waitingFor(photo)) return;
                int index = indexOf(photo.id);
                if (generation != imageGeneration || index < 0 || photos.get(index) != photo || !reviewable(photo)) {
                    filmstrip.finish();
                    return;
                }
                if (bitmap == null) {
                    filmstrip.unavailable();
                    Toast.makeText(this, "无法读取照片", Toast.LENGTH_SHORT).show();
                    return;
                }
                lastDecision = null;
                current = index;
                reviewHistory.forwardTo(photo.id);
                thumbnails.put(photo.id, bitmap);
                render();
                // Wait for the new aspect ratio and caption height before expanding the tile.
                deck.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        deck.getViewTreeObserver().removeOnPreDrawListener(this);
                        if (filmstrip.waitingFor(photo)) filmstrip.selected(bitmap);
                        return true;
                    }
                });
            });
        });
    }

    @Override protected void onPause() {
        flip.finish();
        filmstrip.finish();
        canvas.cancelHold();
        favoriteFlight.stop();
        presentation.finish();
        super.onPause();
    }

    @Override protected void onDestroy() {
        PhotoSheet.destroy(this);

        for(ActionRow row:actionRows.values())row.dock.animate().setListener(null).cancel();
        cancelPageChange();
        deck.removeCallbacks(showLoading);
        deck.removeCallbacks(readTimeout);
        imageGeneration++;
        worker.execute(database::close);
        worker.shutdown();
        images.shutdown();
        super.onDestroy();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private ContinuousCornerDrawable shape(int color, int radius) {
        return new ContinuousCornerDrawable(color,dp(radius));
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
        root=new FrameLayout(this);root.setBackgroundColor(BG);
        root.setClipChildren(true);root.setClipToPadding(false);
        root.setOnApplyWindowInsetsListener((v,insets) -> {
            android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            // Inset the controls while the photo stage draws to both window edges.
            root.setPadding(bars.left,bars.top,bars.right,0);
            if (filmstrip != null) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) filmstrip.getLayoutParams();
                if (lp.topMargin != -bars.top || lp.leftMargin != -bars.left || lp.rightMargin != -bars.right) {
                    lp.setMargins(-bars.left, -bars.top, -bars.right, 0);
                    filmstrip.setLayoutParams(lp);
                }
            }
            if (statusInset != bars.top) {
                statusInset = bars.top;
                if (deck != null) {
                    FrameLayout.LayoutParams stageParams = (FrameLayout.LayoutParams) deck.getLayoutParams();
                    stageParams.topMargin = -statusInset;
                    deck.setLayoutParams(stageParams);
                }
            }
            if(navigationInset!=bars.bottom){
                navigationInset=bars.bottom;
                if(actionBar!=null){
                    FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)actionBar.getLayoutParams();
                    lp.bottomMargin=Math.max(navigationInset,dp(21));actionBar.setLayoutParams(lp);
                }
                if(deck!=null&&canvas!=null)fitCard(canvas,displayedImage);
            }
            if (completion != null && completion.isShown()) positionCompletion();
            return insets;
        });
        setContentView(root);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);
        FrameLayout.LayoutParams headerLp = new FrameLayout.LayoutParams(-1, headerHeight() - dp(6), Gravity.TOP);
        headerLp.setMargins(dp(16), dp(6), dp(16), 0);
        root.addView(header, headerLp);
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(heading, new LinearLayout.LayoutParams(0, -1, 1));
        albumDial = new AlbumDial(this);
        albumDial.setOnClickListener(v -> openAlbums());
        heading.addView(albumDial, new LinearLayout.LayoutParams(dp(48), dp(48)));

        libraryTools = new LinearLayout(this);
        libraryTools.setBackground(new FloatingSurface(this, ContinuousCorner.FULL, getColor(R.color.header_controls)));
        libraryTools.setVisibility(View.GONE);
        heading.addView(libraryTools, new LinearLayout.LayoutParams(-2, dp(48)));
        backButton = iconButton(R.drawable.ic_favorite_mode, "返回整理", WHITE, Color.TRANSPARENT, 48);
        backButton.setOnClickListener(v -> {
            if (canvas.isTransitioning()) return;
            if (trashMode) toggleTrash();
            else if (favoritesMode) toggleFavorites();
        });
        libraryTools.addView(backButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        overviewButton = iconButton(R.drawable.ic_grid, "总览", WHITE, Color.TRANSPARENT, 48);
        overviewButton.setId(R.id.open_overview);
        overviewButton.setOnClickListener(v -> openOverview());
        libraryTools.addView(overviewButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout progress = new LinearLayout(this);
        progress.setOrientation(LinearLayout.VERTICAL);
        progress.setGravity(Gravity.CENTER_VERTICAL);
        progress.setPadding(dp(8), 0, dp(6), 0);
        heading.addView(progress, new LinearLayout.LayoutParams(0, -1, 1));
        screenTitle = label("", 22, WHITE, true);
        screenTitle.setTypeface(Typeface.DEFAULT_BOLD);
        screenTitle.setVisibility(View.GONE);
        screenTitle.setAccessibilityHeading(true);
        counter = label("", 15, WHITE, false);
        counter.setId(R.id.review_progress);
        counter.setFontFeatureSettings("tnum");
        scopeLabel = label("", 12, MUTED, false);
        for (TextView line : new TextView[]{screenTitle, counter, scopeLabel}) {
            line.setIncludeFontPadding(false);
            line.setSingleLine(true);
            line.setEllipsize(android.text.TextUtils.TruncateAt.END);
            progress.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        menuButton = iconButton(R.drawable.ic_more, "更多", WHITE, getColor(R.color.header_controls), 48);
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) menuButton.setImageDrawable(new MenuGlyph(WHITE));
        menuButton.setOnClickListener(this::showMenu);
        header.addView(menuButton, new LinearLayout.LayoutParams(dp(48), dp(48)));

        deck=new PhotoStage(this);deck.setCards(() -> canvas, () -> backCard, this::pickUpNext);deck.setClipChildren(true);deck.setClipToPadding(true);
        FrameLayout.LayoutParams stageParams = new FrameLayout.LayoutParams(-1, -1, Gravity.TOP);
        stageParams.topMargin = -statusInset;
        root.addView(deck, 0, stageParams);
        aura = new PhotoAura(this);
        deck.addView(aura, new FrameLayout.LayoutParams(-1, -1));
        spareCard = createCard(false);
        backCard = createCard(false);
        backImage = (ImageView) backCard.getChildAt(0);
        canvas = createCard(true);
        image = (ImageView) canvas.getChildAt(0);
        image.setContentDescription("当前照片");
        emptyState = new LinearLayout(this);
        emptyState.setOrientation(LinearLayout.VERTICAL);
        emptyState.setGravity(Gravity.CENTER);
        emptyState.setTranslationZ(dp(2));
        deck.addView(emptyState, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        emptyMessage = label("", 17, MUTED, false);
        emptyMessage.setGravity(Gravity.CENTER);
        emptyMessage.setPadding(dp(24), 0, dp(24), 0);
        emptyMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        emptyState.addView(emptyMessage);
        readActions = new LinearLayout(this);
        readActions.setGravity(Gravity.CENTER);
        readActions.setPadding(0, dp(18), 0, 0);
        readActions.setVisibility(View.GONE);
        emptyState.addView(readActions);
        Button retry = recoveryButton(R.id.retry_photo, SURFACE, WHITE);
        retry.setText(R.string.retry_photo);
        retry.setOnClickListener(v -> retryRead());
        skipPhoto = recoveryButton(R.id.skip_photo, AppAppearance.surface(this), AppAppearance.onSurface(this));
        skipPhoto.setOnClickListener(v -> {
            if (!canRecover() || !readFailed()) return;
            if (favoritesMode && nextPreview == null) toggleFavorites();
            else if (trashMode && nextPreview == null) toggleTrash();
            else swipe("up");
        });
        completion = new ReviewFinish(this);
        completion.setTranslationZ(dp(2));
        deck.addView(completion,new FrameLayout.LayoutParams(-1,dp(300),Gravity.TOP));
        deck.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if(r-l!=or-ol||b-t!=ob-ot){
                if (completion.isShown()) positionCompletion();
                thumbnailSize=new Size(Math.max(1,r-l-dp(32)),Math.max(1,b-t-dp(8)));
                fitCard(canvas,displayedImage);updateBackdrop(dragDirection,0);
            }
        });
        swipeCue = new SwipeCue(this);
        swipeCue.setTranslationZ(dp(3));
        deck.addView(swipeCue, new FrameLayout.LayoutParams(-1, -1));
        View.OnLayoutChangeListener relight = (v,l,t,r,b,ol,ot,or,ob) -> aura.invalidate();
        canvas.addOnLayoutChangeListener(relight);
        backCard.addOnLayoutChangeListener(relight);
        spareCard.addOnLayoutChangeListener(relight);
        SwipeCard.Listener gestures = new SwipeCard.Listener() {
            @Override public boolean canSwipe(String direction) {
                if (busy || pageChanging || pendingTrashIds.length != 0) return false;
                if (readFailed()) {
                    if ("down".equals(direction)) return previousAvailable;
                    return "up".equals(direction) && (!(favoritesMode || trashMode) || nextPreview != null);
                }
                if (!favoritesMode && !trashMode && "down".equals(direction) && !previousAvailable) return false;
                if (trashMode && "right".equals(direction)) return false;
                return photoAvailable
                        || (!favoritesMode && !trashMode && currentPhoto()==null && !photos.isEmpty() && "down".equals(direction));
            }
            @Override public String caption(String direction) {
                if (readFailed() && !favoritesMode && !trashMode && "up".equals(direction))
                    return getString(R.string.skip_photo);
                if (trashMode) return "left".equals(direction) ? "收藏" : "right".equals(direction) ? "待回收" : "up".equals(direction) ? "下一张" : "上一张";
                if (favoritesMode) return "right".equals(direction) ? "待回收" :
                        "left".equals(direction) ? "已收藏" : "up".equals(direction) ? "下一张" : "上一张";
                switch (direction) {
                    case "left": return "收藏";
                    case "down": return previousAvailable ? "上一张" : "第一张";
                    case "right": return "待回收";
                    default: return "下一张";
                }
            }
            @Override public int color(String direction) {
                return "right".equals(direction) ? CORAL : "left".equals(direction) ? MINT : WHITE;
            }
            @Override public int icon(String direction) {
                switch (direction) {
                    case "right": return R.drawable.ic_trash;
                    case "left": return R.drawable.ic_favorite;
                    case "down": return R.drawable.ic_previous_photo;
                    default: return R.drawable.ic_next_photo;
                }
            }
            @Override public void onFlip() {
                if (busy || pageChanging || !photoAvailable || detailsOpened || canvas.isTransitioning()
                        || pendingTrashIds.length != 0 || currentPhoto() == null) return;
                canvas.revealInPlace();
                flip.show(currentPhoto(), displayedImage, canvas, backCard, metadata, actionBar, header, images, navigationInset);
            }
            @Override public void onImmersion(boolean active) {
                presentation.immerse(canvas, backCard, active);
            }
            @Override public void onDrag(String direction, float progress) {
                swipeCue.track(canvas, this, direction, progress, statusInset + headerHeight());
                updateActionFeedback(direction, progress);
                updateBackdrop(direction, progress);
            }
            @Override public android.graphics.RectF viewport() { return photoViewport(); }
            @Override public void onRelease(String direction) {
                swipeCue.release(direction, switch (direction) {
                    case "left", "right" -> menuButton;
                    default -> null;
                });
                if ("left".equals(direction) && pendingSwipe != null) swipeCue.waitForFavorite();
                releasePreview(direction);
            }
            @Override public void onFlightProgress(float progress) {
                swipeCue.fly(progress);
                moveReleasedPreview(progress);
            }
            @Override public void onFlightEnd(boolean animated) {
                swipeCue.finishFlight();
                finishPreviewFlight(animated);
            }
            @Override public void onCommit(String direction) { prepareSwipe(direction); }
            @Override public void onSwipe(String direction) {
                swipe(direction);
            }
        };
        canvas.setListener(gestures); backCard.setListener(gestures); spareCard.setListener(gestures);


        metadata = new LinearLayout(this);
        metadata.setGravity(Gravity.CENTER_VERTICAL);
        metadata.setPadding(dp(6), 0, dp(6), 0);
        metadata.setMinimumHeight(dp(48));
        metadata.setTranslationZ(dp(2));
        metadata.setVisibility(View.INVISIBLE);
        deck.addView(metadata, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        LinearLayout captionText = new LinearLayout(this);
        captionText.setOrientation(LinearLayout.VERTICAL);
        captionText.setGravity(Gravity.CENTER_VERTICAL);
        metadata.addView(captionText, new LinearLayout.LayoutParams(0, -2, 1));
        detail = new RollingDate(this);
        detail.setTextSize(17);
        detail.setTextColor(WHITE);
        detail.setGravity(Gravity.CENTER_VERTICAL);
        detail.setTypeface(Typeface.DEFAULT_BOLD);
        detail.setId(R.id.photo_date);
        albumDetail = label("", 13, MUTED, false);
        albumDetail.setId(R.id.photo_album);
        for (TextView line : new TextView[]{detail, albumDetail}) {
            line.setSingleLine(true);
            line.setEllipsize(android.text.TextUtils.TruncateAt.END);
            captionText.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        palette = new PhotoPalette(this);
        metadata.addView(palette, new LinearLayout.LayoutParams(dp(84), dp(48)));
        metadata.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(b-t!=ob-ot&&metadata.getParent()==deck)fitCard(canvas,displayedImage);});
        actionBar=new FrameLayout(this);actionBar.setClipChildren(false);actionBar.setClipToPadding(false);
        boolean landscape=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int dockWidth=dp(landscape?312:ActionDock.MAX_WIDTH_DP);
        int dockHeight=actionHeight()+dp(2*ActionDock.PADDING_DP);
        int dockGravity=Gravity.BOTTOM|(landscape?Gravity.END:Gravity.CENTER_HORIZONTAL);
        View dockSurface=new View(this);
        dockSurface.setElevation(dp(7));
        dockSurface.setOutlineAmbientShadowColor(0x65000000);
        dockSurface.setOutlineSpotShadowColor(0x48000000);
        dockSurface.setBackground(shape(getColor(R.color.dock_surface),ContinuousCorner.FULL));
        dockSurface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams surfaceParams=new FrameLayout.LayoutParams(dockWidth,dockHeight,dockGravity);
        if(landscape)surfaceParams.setMarginEnd(dp(21));
        actionBar.addView(dockSurface,surfaceParams);
        // Review has no toolbar. Only collections and the permission screen need buttons.
        for(int key=1;key<5;key++){
            actions=new ActionDock(this);actionButtons.clear();populateActions(key);
            actions.setTranslationZ(dp(7));
            actionRows.put(key,new ActionRow(actions,new ArrayList<>(actionButtons)));
            FrameLayout.LayoutParams row=new FrameLayout.LayoutParams(dockWidth,dockHeight,dockGravity);
            if(landscape)row.setMarginEnd(dp(21));
            actionBar.addView(actions,row);actions.setVisibility(View.INVISIBLE);
        }
        actionBar.setVisibility(View.GONE);
        actionBar.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            int width=Math.max(1,Math.min(dockWidth,r-l-dp(2*ActionDock.EDGE_MARGIN_DP)));
            if(surfaceParams.width!=width){surfaceParams.width=width;dockSurface.setLayoutParams(surfaceParams);}
            for (ActionRow row : actionRows.values()) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) row.dock.getLayoutParams();
                if (lp.width != width) {
                    lp.width = width;
                    row.dock.setLayoutParams(lp);
                }
            }
        });
        FrameLayout.LayoutParams actionBarParams=new FrameLayout.LayoutParams(-1,dockHeight+dp(16),Gravity.BOTTOM);
        actionBarParams.bottomMargin=Math.max(navigationInset,dp(21));
        root.addView(actionBar,actionBarParams);
        favoriteFlight = new FavoriteFlight(this);
        root.addView(favoriteFlight, new FrameLayout.LayoutParams(-1, -1));
        presentation = new PhotoPresentation(header, metadata, actionBar, aura);
        renderActions();
        if(landscape){
            deck.removeView(metadata);
            metadata.setPadding(dp(12), 0, dp(12), 0);
            FrameLayout.LayoutParams caption=new FrameLayout.LayoutParams(dp(312),-2,Gravity.CENTER_VERTICAL|Gravity.END);caption.setMarginEnd(dp(20));root.addView(metadata,caption);
        }
        filmstrip = new Filmstrip(this);
        root.addView(filmstrip, new FrameLayout.LayoutParams(-1, -1));
        flip = new PhotoFlip(this);
        flip.setTranslationZ(dp(5));
        root.addView(flip, new FrameLayout.LayoutParams(-1, -1));
    }

    private Button recoveryButton(int id, int fill, int ink) {
        Button button = new Button(this);
        button.setId(id);
        button.setTextColor(ink);
        button.setTextSize(15);
        button.setMinHeight(dp(48));
        button.setPadding(dp(20), 0, dp(20), 0);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf((ink & 0xffffff) | 0x22000000),
                shape(fill, ContinuousCorner.FULL), shape(Color.WHITE, ContinuousCorner.FULL)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMarginStart(dp(5));
        params.setMarginEnd(dp(5));
        readActions.addView(button, params);
        return button;
    }

    private HeaderIconButton iconButton(int icon, String caption, int tint, int background, int size) {
        HeaderIconButton button = new HeaderIconButton(this);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(tint));
        int padding = dp((size - (size >= 64 ? 28 : 24)) / 2f);
        button.setPadding(padding, padding, padding, padding);
        button.setContentDescription(caption);
        button.setTooltipText(caption);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf((MINT & 0xFFFFFF)|0x22000000),
                shape(background, size / 2), shape(Color.WHITE, size / 2)));
        return button;
    }

    private void showMenu(View anchor) {
        if (busy || pageChanging || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        favoriteFlight.stop();
        menuButton.stopConfirmation();
        ReviewUndo undo = lastDecision;
        PhotoMenu.UndoItem item = undo == null ? null : new PhotoMenu.UndoItem(
                thumbnails.get(undo.photo.id), undo.queued ? "撤销待回收" : "撤销收藏");
        PhotoMenu.show(this, anchor, favoritePhotos().size(), queuedPhotos().size(), favoritesMode, trashMode, item, action -> {
            switch (action) {
                case UNDO -> undoSwipe(undo);
                case FAVORITES -> toggleFavorites();
                case TRASH -> toggleTrash();
                case APPEARANCE -> AppearanceDialog.show(this);
                case ALBUMS -> openAlbums();
                case DATES -> {
                    if (hasAccess()) DateRangeDialog.show(this, (start, end) -> {
                        setAlbumScope(null);
                        scan(new ReviewSelection(start, end));
                    });
                    else requestAccess();
                }
                case PICK -> choosePhotos();
                case REFRESH -> { if (hasAccess()) scan(); else requestAccess(); }
            }
        });
    }

    private void setAlbumScope(AlbumGroups.Album album){
        reviewHistory.clear();
        reviewAlbumId=album==null?null:album.id;reviewAlbumName=album==null?null:album.name;
        getPreferences(MODE_PRIVATE).edit().putString("review_album_id",reviewAlbumId).putString("review_album_name",reviewAlbumName).apply();invalidatePhotoSummary();
    }

    private void selectAlbum(AlbumGroups.Album album){
        setAlbumScope(album);favoritesMode=false;trashMode=false;current=-1;
        scan(album==null?null:new ReviewSelection(album.ids));
    }

    private boolean inReviewScope(Photo photo){return reviewAlbumId==null||reviewAlbumId.equals(photo.albumId);}

    private void openAlbums() {
        if (busy || pageChanging || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        if (hasAccess()) AlbumDialog.show(this, photos, reviewAlbumId, this::selectAlbum);
        else requestAccess();
    }

    private int headerHeight() {
        return dp(Math.max(64, 15 + 50 * getResources().getConfiguration().fontScale));
    }

    private int actionHeight(){
        float scale=getResources().getConfiguration().fontScale;
        int normalHeight=ActionDock.HEIGHT_DP-2*ActionDock.PADDING_DP;
        return dp(scale>1.3f?Math.max(normalHeight,14*scale*2.5f+8):normalHeight);
    }

    private void action(String text,Runnable run) {
        int icon=R.drawable.ic_next_photo;
        if(text.contains("回收"))icon=R.drawable.ic_trash;
        else if(text.contains("收藏"))icon=R.drawable.ic_favorite;
        else if(text.contains("撤回"))icon=R.drawable.ic_restore;
        else if(text.contains("返回"))icon=R.drawable.ic_back;
        boolean compact=!text.equals("选择照片");
        String direction=text.equals("下一张")?"up":"";
        PhotoActionButton button=new PhotoActionButton(this,icon,text,direction,compact);
        button.setOnClickListener(v -> {if(button.isEnabled()&&actionButtons.contains(button)&&!busy&&!canvas.isTransitioning()&&pendingTrashIds.length==0)run.run();});
        actionButtons.add(button);
        float weight=1f;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,actionHeight(),weight);
        if(!compact){lp.setMarginStart(dp(4));lp.setMarginEnd(dp(4));}
        actions.addView(button,lp);updateActionEnabled(button);
    }

    private void updateActionEnabled(PhotoActionButton button) {
        String text=button.getContentDescription().toString();
        boolean enabled=text.equals("选择照片")||text.equals("返回整理")||(!pageChanging&&photoAvailable&&currentPhoto()!=null);
        button.setEnabled(enabled);
        boolean waiting=currentPhoto()!=null&&(pageChanging||!photoAvailable);
        button.setAlpha(enabled||waiting?1:.35f);
    }

    void setSheetVisible(boolean visible) {
        if (sheetVisible == visible) return;
        sheetVisible = visible;
        updateActionBar();
    }

    private void updateActionBar() {
        boolean show = actions != null && !sheetVisible && !readFailed()
                && (activeActionKey == 4 || currentPhoto() != null);
        if (show == showActions) return;
        showActions = show;
        actionBar.animate().cancel();
        actionBar.setImportantForAccessibility(show ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (!actionBar.isLaidOut() || !android.animation.ValueAnimator.areAnimatorsEnabled()
                || (!show && !pageChanging && !sheetVisible)) {
            actionBar.setVisibility(show ? View.VISIBLE : View.GONE);
            actionBar.setAlpha(show ? 1 : 0);
            return;
        }
        if (show) actionBar.setVisibility(View.VISIBLE);
        actionBar.animate().alpha(show ? 1 : 0).setDuration(show ? 180 : 135)
                .setInterpolator(new android.view.animation.PathInterpolator(.25f,0,.16f,1))
                .withEndAction(() -> { if (!showActions) actionBar.setVisibility(View.GONE); })
                .start();
    }

    private void updateDockSurface() {
        for (ActionRow row : actionRows.values()) {
            ActionDock dock = row.dock;
            boolean show = dock == actions;
            dock.setEnabled(show);
            dock.setImportantForAccessibility(show ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            if (!show && dock.getVisibility() != View.VISIBLE) continue;
            dock.animate().setListener(null).cancel();
            if (!actionBar.isLaidOut() || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
                dock.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
                dock.setAlpha(show ? 1 : 0);
                dock.setTranslationY(0);
                continue;
            }
            if (dock.getVisibility() != View.VISIBLE) {
                dock.setAlpha(0);
                dock.setTranslationY(dp(6));
                dock.setVisibility(View.VISIBLE);
            }
            dock.animate().alpha(show ? 1 : 0).translationY(show ? 0 : -dp(5))
                    .setInterpolator(new android.view.animation.PathInterpolator(.26f,0,.18f,1))
                    .setDuration(show ? 190 : 115)
                    .withEndAction(() -> { if (!dock.isEnabled()) dock.setVisibility(View.INVISIBLE); })
                    .start();
        }
    }

    private void updateActionFeedback(String direction,float progress) {
        if (actions != null) actions.feedback(direction, progress);
        if(metadata!=null && !pageChanging) {
            metadata.animate().cancel();
            float phase = Math.min(1, progress * 1.65f);
            float alpha = 1 - phase * phase * (3 - 2 * phase);
            palette.setEnabled(progress == 0);
            if(progress==0&&!canvas.isDragging()&&metadata.getAlpha()<.999f&&android.animation.ValueAnimator.areAnimatorsEnabled())metadata.animate().alpha(1).setDuration(140).start();
            else metadata.setAlpha(alpha);
        }
    }

    private void selectActionRow(int key) {
        boolean changed = key != activeActionKey;
        if (changed) {
            if (actions != null) actions.feedback("", 0);
            for (PhotoActionButton button : actionButtons) button.setEnabled(false);
            activeActionKey = key;
            ActionRow row = actionRows.get(key);
            actions = row == null ? null : row.dock;
            actionButtons.clear();
            if (row != null) actionButtons.addAll(row.buttons);
        }
        for (PhotoActionButton button : actionButtons) updateActionEnabled(button);

        if (changed) updateDockSurface();
        updateActionBar();
    }

    private void renderActions() {
        selectActionRow(trashMode ? (queuedPhotos().size() > 1000 ? 3 : 2) : favoritesMode ? 1 : 0);
    }

    private void populateActions(int key){
        if(key==4){action("选择照片",this::requestAccess);return;}
        if (key==2||key==3) {
            action("撤回这张", () -> updateCurrent(SwipeDecision.restoredStatus(currentPhoto().status)));
            action("下一张", () -> canvas.animateAction("up"));
            action(key==3?"回收1000张":"全部回收",this::flushTrash);
        } else if (key==1) {
            action("返回整理", () -> toggleFavorites());
            action("取消收藏", () -> updateCurrent(1));
            action("下一张", () -> canvas.animateAction("up"));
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
        lastDecision = null;
        reviewHistory.clear();
        skipped.clear();
        thumbnails.evictAll();
        palettes.evictAll();
        photos.clear(); current = -1; favoritesMode = false; trashMode = false;
        invalidatePhotoSummary();
        render();
        emptyMessage.setText("尚未选择照片");
        selectActionRow(4);
    }

    private void choosePhotos(){
        if(!hasAccess()){requestAccess();return;}
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).putExtra(Intent.EXTRA_LOCAL_ONLY,true),PICK_REQUEST);}
        catch(Exception error){Toast.makeText(this,"无法打开系统选图",Toast.LENGTH_SHORT).show();}
    }

    private void resolveSelectedPhotos(){
        busy=true;ArrayList<String> uris=new ArrayList<>(pendingSelectionUris);
        worker.execute(()->{
            java.util.Set<Long> ids=new java.util.HashSet<>();
            for(String value:uris)try{
                Uri uri=Uri.parse(value);Uri media=MediaStore.AUTHORITY.equals(uri.getAuthority())?uri:MediaStore.getMediaUri(this,uri);
                if(media==null)continue;
                try(Cursor cursor=getContentResolver().query(media,new String[]{MediaStore.Images.Media._ID,MediaStore.Images.Media.MIME_TYPE},null,null,null)){
                    if(cursor!=null&&cursor.moveToFirst()&&cursor.getString(1)!=null&&cursor.getString(1).startsWith("image/"))ids.add(cursor.getLong(0));
                }
            }catch(Exception ignored){/* Unsupported/cloud providers are not silently copied into the library. */}
            runOnUiThread(()->{if(isDestroyed())return;pendingSelectionUris.clear();busy=false;
                if(ids.isEmpty())Toast.makeText(this,"未找到可读取的本机照片",Toast.LENGTH_SHORT).show();
                else {setAlbumScope(null);scan(new ReviewSelection(ids));}
            });
        });
    }

    private void scan() { scan(null); }

    private void scan(ReviewSelection selection) {
        if (busy || pendingTrashIds.length != 0 || canvas.isTransitioning()) return;
        lastDecision = null;
        busy = true;
        if (!photoAvailable && !pageChanging && readActions.getVisibility() != View.VISIBLE) {
            completion.hide();
            showLoading.run();
        }
        worker.execute(() -> {
            List<Photo> found = new ArrayList<>();
            String error = null;
            int added=0;
            String[] columns = {MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media.DATE_TAKEN,
                    MediaStore.Images.Media.DATE_ADDED,MediaStore.Images.Media.BUCKET_ID,MediaStore.Images.Media.GENERATION_MODIFIED};
            try (Cursor cursor = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    columns, null, null, MediaStore.Images.Media.DATE_ADDED + " DESC")) {
                if (cursor != null) {
                    while (cursor.moveToNext()) {
                        long date = cursor.getLong(3);
                        if (date <= 0) date = cursor.getLong(4) * 1000;
                        Photo foundPhoto=new Photo(cursor.getLong(0),cursor.getString(1),cursor.getString(2),date,cursor.getString(5));foundPhoto.generation=cursor.getLong(6);found.add(foundPhoto);
                    }
                }
                database.merge(found);
                if(selection!=null){
                    java.util.List<Long> chosen=new ArrayList<>();for(Photo photo:found)if(selection.includes(photo))chosen.add(photo.id);
                    java.util.Set<Long> accepted=database.enqueue(chosen);added=accepted.size();
                    for(Photo photo:found)if(accepted.contains(photo.id))photo.pending=true;
                }
            } catch (Exception e) {
                error = "读取相册失败，请检查照片权限后刷新。";
            }
            String finalError = error;
            int selectedCount=added;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                if (finalError != null) {
                    presentation.showHeader();
                    if (readActions.getVisibility() != View.VISIBLE) emptyMessage.setText(finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                long previousId = currentPhoto() == null ? -1 : currentPhoto().id;
                skipped.clear();
                photos.clear(); photos.addAll(found);
                invalidatePhotoSummary();
                long savedId = getPreferences(MODE_PRIVATE).getLong("current_photo", previousId);
                current = indexOf(savedId);
                if (current < 0 || !inReviewScope(photos.get(current)) || (!photos.get(current).pending&&!reviewHistory.isCurrent(savedId)) || photos.get(current).status == 3 || SwipeDecision.queued(photos.get(current).status)) current = nextPending(-1);
                if(selection!=null&&selectedCount>0){reviewHistory.clear();favoritesMode=false;trashMode=false;current=nextPending(-1);}
                favoriteIndex = Math.min(favoriteIndex, Math.max(0, favoritePhotos().size() - 1));
                trashIndex = Math.min(trashIndex, Math.max(0, queuedPhotos().size() - 1));
                applyOverviewSelection();
                Photo next = currentPhoto();
                if (photoAvailable && !pageChanging && (next == null || previousId != next.id)) beginPageChange();
                renderActions(); render();
                if(selection!=null)Toast.makeText(this,selectedCount>0?"已加入 "+selectedCount+" 张":"没有可加入的照片",Toast.LENGTH_SHORT).show();
            });
        });
    }

    private int indexOf(long id) {
        for (int i = 0; i < photos.size(); i++) if (photos.get(i).id == id) return i;
        return -1;
    }

    private int nextPending(int after) {
        if (photos.isEmpty()) return -1;
        for (int step = 1; step <= photos.size()-(after>=0?1:0); step++) {
            int i = (after + step) % photos.size();
            Photo photo=photos.get(i);
            if (photo.pending && reviewable(photo)) return i;
        }
        return -1;
    }

    private int nextReview(int after) {
        java.util.OptionalLong forward=reviewHistory.neighbor(1,this::availableInReview);
        if(forward.isPresent()&&forward.getAsLong()!=ReviewHistory.END)return indexOf(forward.getAsLong());
        return nextPending(after);
    }

    private boolean availableInReview(long id) {
        Photo photo=summary().byId.get(id);
        return photo!=null&&reviewable(photo);
    }

    private boolean reviewable(Photo photo) {
        return inReviewScope(photo) && photo.status != 3 && !SwipeDecision.queued(photo.status)
                && !skipped.contains(photo.id);
    }

    private int previousReview() {
        java.util.OptionalLong previous=reviewHistory.neighbor(-1,this::availableInReview);
        if(previous.isPresent())return indexOf(previous.getAsLong());
        for(int i=(current<0?photos.size():current)-1;i>=0;i--)
            if(reviewable(photos.get(i)))return i;
        return -1;
    }

    private void advanceReview() {
        current=nextReview(current);
        reviewHistory.forwardTo(current<0?ReviewHistory.END:photos.get(current).id);
    }

    private boolean readFailed() {
        return readActions.getVisibility() == View.VISIBLE && currentPhoto() != null;
    }

    private boolean canRecover() {
        return readActions.getVisibility() == View.VISIBLE && !busy && !pageChanging
                && !canvas.isTransitioning() && !canvas.isDragging() && pendingTrashIds.length == 0;
    }

    private void retryRead() {
        if (!canRecover()) return;
        if (!hasAccess()) { requestAccess(); return; }
        if (currentPhoto() == null) {
            // Retry the remaining pending photos in their original review order.
            skipped.clear();
            reviewHistory.clear();
            current = nextPending(-1);
        }
        render();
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
            int previous=previousReview();
            if(previous>=0)previousPreview=photos.get(previous);
        }
        previousAvailable = previousPreview != null;
    }

    private void fitCard(View card, Bitmap bitmap) {
        if (deck.getWidth() == 0 || deck.getHeight() == 0) return;
        boolean captionInDeck=metadata==null||metadata.getParent()==deck;
        int metaHeight=captionInDeck?(metadata==null?dp(32):Math.max(dp(32),metadata.getMeasuredHeight())):0;
        boolean portrait=getResources().getConfiguration().orientation!=android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int insetTop = statusInset + headerHeight() + dp(portrait ? 8 : 4);
        int insetBottom = navigationInset + (portrait && (favoritesMode || trashMode)
                ? actionHeight() + dp(30) : dp(12));
        int contentHeight=Math.max(1,deck.getHeight()-insetTop-insetBottom);
        int captionGap = captionInDeck ? dp(PHOTO_CAPTION_GAP_DP) : 0;
        int verticalReserve = captionInDeck ? captionGap + dp(16) : dp(24);
        int availableWidth = Math.max(1,deck.getWidth()-dp(portrait?32:368)), availableHeight = Math.max(1,contentHeight-metaHeight-verticalReserve);
        int width = availableWidth, height = availableHeight;
        if (bitmap != null) {
            float factor = Math.min(availableWidth / (float) bitmap.getWidth(), availableHeight / (float) bitmap.getHeight());
            width = Math.round(bitmap.getWidth() * factor); height = Math.round(bitmap.getHeight() * factor);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
        int slack=Math.max(0,contentHeight-height-metaHeight-captionGap);
        int top=insetTop+Math.max(dp(4),slack/2);
        int gravity=Gravity.TOP|(portrait?Gravity.CENTER_HORIZONTAL:Gravity.START),start=portrait?0:dp(16)+(availableWidth-width)/2;
        if (lp.width != width || lp.height != height || lp.topMargin!=top || lp.getMarginStart()!=start || lp.gravity!=gravity) {
            lp.width = width; lp.height = height; lp.gravity = gravity;lp.topMargin=top;lp.setMarginStart(start);card.setLayoutParams(lp);
        }
        if(card==canvas)positionMetadata(width,top+height);
    }

    private void positionMetadata(int width,int photoBottom) {
        if(metadata==null||metadata.getParent()!=deck)return;
        int top = photoBottom + dp(PHOTO_CAPTION_GAP_DP);
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)metadata.getLayoutParams();
        int targetWidth = Math.min(Math.max(width, dp(304)), Math.min(dp(480), deck.getWidth() - dp(40)));
        boolean wrap = getResources().getConfiguration().fontScale > 1.3f || targetWidth < dp(276);
        int orientation = wrap ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL;
        if (metadata.getOrientation() != orientation) {
            metadata.setOrientation(orientation);
            metadata.getChildAt(0).setLayoutParams(new LinearLayout.LayoutParams(wrap ? -1 : 0, -2, wrap ? 0 : 1));
            detail.setSingleLine(!wrap);
            detail.setMaxLines(wrap ? 2 : 1);
        }
        if(lp.width!=targetWidth||lp.topMargin!=top){lp.width=targetWidth;lp.topMargin=top;metadata.setLayoutParams(lp);}
    }

    private android.graphics.RectF photoViewport() {
        int[] stage=new int[2],frame=new int[2];deck.getLocationOnScreen(stage);root.getLocationOnScreen(frame);
        return new android.graphics.RectF(frame[0]+root.getPaddingLeft()-stage[0],
                frame[1]-stage[1],
                frame[0]+root.getWidth()-root.getPaddingRight()-stage[0],frame[1]+root.getHeight()-root.getPaddingBottom()-stage[1]);
    }

    private record PreviewPose(float x, float y, float scale, float alpha) { }

    private static final float PREVIEW_PEEK_ALPHA = .82f;
    private static final float PREVIEW_LANDING_SCALE = .98f;

    private Photo previewPhoto(String direction) {
        return "down".equals(direction) ? previousPreview : nextPreview;
    }

    private boolean bindPreview(String direction) {
        Photo target = previewPhoto(direction);
        Bitmap bitmap=target==null?null:thumbnails.get(target.id);
        if(bitmap==null){backCard.setVisibility(View.INVISIBLE);return false;}
        if(!(backImage.getDrawable() instanceof BitmapDrawable)||((BitmapDrawable)backImage.getDrawable()).getBitmap()!=bitmap)backImage.setImageBitmap(bitmap);
        backCard.setTranslationZ("down".equals(direction) ? dp(1.5f) : 0);
        backImage.setVisibility(View.VISIBLE);fitCard(backCard,bitmap);return true;
    }

    private float cardCenterX(FrameLayout.LayoutParams layout) {
        if ((layout.gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.CENTER_HORIZONTAL) {
            return deck.getWidth() / 2f;
        }
        float centerFromStart = layout.getMarginStart() + layout.width / 2f;
        return deck.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? deck.getWidth() - centerFromStart : centerFromStart;
    }

    private PreviewPose stackedPose(String direction) {
        FrameLayout.LayoutParams back = (FrameLayout.LayoutParams) backCard.getLayoutParams();
        if ("down".equals(direction)) {
            // Return the previous photo through the same edge it left when browsing forward.
            float bottom = back.topMargin + back.height * (1 + PREVIEW_LANDING_SCALE) / 2f;
            return new PreviewPose(0, -bottom, PREVIEW_LANDING_SCALE, 1);
        }
        FrameLayout.LayoutParams front = (FrameLayout.LayoutParams) canvas.getLayoutParams();
        // Fit the next bitmap behind the foreground with a single scale, even when their aspect ratios differ.
        float scale = Math.min(.97f, .97f * Math.min(front.width / (float) back.width, front.height / (float) back.height));
        float height = back.height * scale;
        float peek = Math.min(dp(STACK_PEEK_DP), height * .18f);
        float centerY = front.topMargin + front.height + peek - height / 2f;
        return new PreviewPose(cardCenterX(front) - cardCenterX(back), centerY - back.topMargin - back.height / 2f,
                scale, PREVIEW_PEEK_ALPHA);
    }

    private static float mix(float from, float to, float progress) { return from + (to - from) * progress; }

    private void applyPreviewPose(PreviewPose pose, float progress, float scale) {
        backCard.setTranslationX(mix(pose.x(), 0, progress));
        backCard.setTranslationY(mix(pose.y(), 0, progress));
        setPreviewScale(mix(pose.scale(), scale, progress));
        backCard.setAlpha(mix(pose.alpha(), 1, progress));
    }

    private void showRestingPreview(boolean animate) {
        backCard.animate().cancel();
        if (!bindPreview("up")) { depth.clear(); return; }
        depth.rest(backImage, animate);
        PreviewPose rest = stackedPose("up");
        if (animate && backCard.getVisibility() != View.VISIBLE) {
            applyPreviewPose(rest, 0, rest.scale());
            backCard.setAlpha(0);
        }
        backCard.setVisibility(View.VISIBLE);
        if (animate) {
            backCard.animate().translationX(rest.x()).translationY(rest.y()).scaleX(rest.scale()).scaleY(rest.scale())
                    .alpha(rest.alpha()).setStartDelay(0).setDuration(210)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f)).start();
        } else applyPreviewPose(rest, 0, rest.scale());
    }

    private int[] previewColors(String direction) {
        Photo target = previewPhoto(direction);
        return target == null ? null : palettes.get(target.id);
    }

    private void updateBackdrop(String direction, float progress) {
        if (backdropDeferred || pageChanging || !photoAvailable || deck.getWidth() == 0
                || (returningPreviousPreview && progress == 0)) return;
        String previousDirection = dragDirection;
        boolean wasDragging = dragProgress > 0;
        dragDirection = progress > 0 ? direction : "up";
        dragProgress = progress;
        if (progress == 0) {
            aura.restore();
            boolean animate = (wasDragging || backCard.getVisibility() != View.VISIBLE)
                    && android.animation.ValueAnimator.areAnimatorsEnabled();
            if (animate && "down".equals(previousDirection)) {
                returningPreviousPreview = true;
                depth.rest(backImage, true);
                PreviewPose rest = stackedPose("down");
                backCard.animate().translationX(rest.x()).translationY(rest.y()).scaleX(rest.scale()).scaleY(rest.scale())
                        .alpha(0).setStartDelay(0).setDuration(210)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f)).withEndAction(() -> {
                            returningPreviousPreview = false;
                            showRestingPreview(false);
                        }).start();
            } else showRestingPreview(animate);
            return;
        }
        backCard.animate().cancel();
        returningPreviousPreview = false;
        if (!bindPreview(direction)) {
            aura.restore();
            return;
        }
        backCard.setVisibility(View.VISIBLE);
        PreviewPose origin = stackedPose(direction);
        float reveal = "down".equals(direction)
                ? Math.max(0, Math.min(1, canvas.getTranslationY() / Math.max(1, -origin.y())))
                : PhotoMotion.reveal(canvas.getTranslationX(), canvas.getTranslationY(),
                        canvas.getWidth(), canvas.getHeight(), dp(144));
        depth.reveal(backImage, reveal);
        aura.drag(backCard, previewColors(direction), reveal);
        applyPreviewPose(origin, reveal, PREVIEW_LANDING_SCALE);
    }

    private void releasePreview(String direction) {
        updateActionFeedback(direction, 1);
        backdropDeferred = true;
        backCard.animate().cancel();
        returningPreviousPreview = false;
        releasedPreview = null;
        previewLanded = false;
        Bitmap shown = backImage.getDrawable() instanceof BitmapDrawable drawable ? drawable.getBitmap() : null;
        boolean visible = backCard.getVisibility() == View.VISIBLE;
        boolean samePlacement = (backCard.getTranslationZ() > 0) == "down".equals(direction);
        if (!bindPreview(direction)) return;
        aura.release(backCard, previewColors(direction));
        if (visible && samePlacement && shown == ((BitmapDrawable) backImage.getDrawable()).getBitmap()) {
            releasedPreview = new PreviewPose(backCard.getTranslationX(), backCard.getTranslationY(), backCard.getScaleX(), backCard.getAlpha());
        } else {
            depth.reveal(backImage, 0);
            releasedPreview = stackedPose(direction);
            applyPreviewPose(releasedPreview, 0, PREVIEW_LANDING_SCALE);
        }
        depth.release();
        backCard.setVisibility(View.VISIBLE);
    }

    private void moveReleasedPreview(float progress) {
        if (releasedPreview != null) {
            // Let the next image come into focus just ahead of the departing card.
            float reveal = PhotoMotion.arrival(progress);
            previewLanded = reveal >= 1;
            aura.fly(reveal);
            depth.fly(reveal);
            applyPreviewPose(releasedPreview, reveal, PREVIEW_LANDING_SCALE);
        }
    }

    private void finishPreviewFlight(boolean animated) {
        depth.clear();
        if (releasedPreview == null) return;
        applyPreviewPose(releasedPreview, 1, animated ? PREVIEW_LANDING_SCALE : 1);
        releasedPreview = null;
        if (animated) backCard.springArrivalScale();
    }

    private void setPreviewScale(float scale) {
        backCard.setScaleX(scale);
        backCard.setScaleY(scale);
    }

    private void hidePreview() {
        depth.clear();
        backCard.animate().cancel();
        backCard.setVisibility(View.INVISIBLE);
        returningPreviousPreview = false;
        releasedPreview = null;
        dragDirection = "up";
        dragProgress = 0;
    }

    private Bitmap thumbnail(Photo photo) {
        synchronized (photo) {
            Bitmap cached = thumbnails.get(photo.id);
            if (cached != null) return cached;
            Bitmap decoded = PhotoPreview.load(getContentResolver(), photo.uri(), thumbnailSize);
            if (decoded == null) return null;
            int[] colors = PhotoPalette.sample(decoded);
            if (colors != null) palettes.put(photo.id, colors);
            else palettes.remove(photo.id);
            thumbnails.put(photo.id, decoded);
            return decoded;
        }
    }

    // Main thread only. Joining a slow prefetch must leave the second decoder free
    // for the next photo if this one times out.
    private CompletableFuture<Bitmap> loadPreview(Photo photo) {
        CompletableFuture<Bitmap> pending = imageLoads.get(photo);
        if (pending != null && !pending.isDone()) return pending;
        CompletableFuture<Bitmap> load = CompletableFuture.supplyAsync(() -> thumbnail(photo), images);
        imageLoads.put(photo, load);
        load.whenComplete((bitmap, error) -> runOnUiThread(() -> imageLoads.remove(photo, load)));
        return load;
    }

    private void prefetch(Photo target) {
        if (target == null || thumbnails.get(target.id) != null || imageLoads.containsKey(target)) return;
        loadPreview(target).thenRun(() -> runOnUiThread(() -> {
            if (!isDestroyed() && previewPhoto(dragDirection) == target)
                updateBackdrop(dragDirection, dragProgress);
        }));
    }

    private void displayPhoto(Bitmap bitmap, boolean entering, int generation) {
        displayedImage = bitmap;
        Photo active = currentPhoto();
        int[] colors = bitmap == null || active == null ? null : palettes.get(active.id);
        palette.bind(colors);
        aura.bind(entering && bitmap != null ? backCard : canvas, colors);
        if (active != null) {
            String date = active.takenAt > 0 ? photoDate.format(new Date(active.takenAt)) : "未知日期";
            boolean changed = (entering || undoTrail != null) && bitmap != null;
            detail.showDate(date, active.takenAt, changed);
        }
        if (entering && bitmap != null) {
            depth.clear();
            // Keep the already-rendered incoming surface, rather than binding it to the outgoing card.
            backdropDeferred = true;
            boolean prepared = backCard.getVisibility() == View.VISIBLE
                    && backImage.getDrawable() instanceof BitmapDrawable drawable
                    && drawable.getBitmap() == bitmap;
            if (!prepared) backImage.setImageBitmap(bitmap);
            backImage.setVisibility(View.VISIBLE);
            fitCard(backCard, bitmap);
            backCard.animate().cancel();backCard.animate().setStartDelay(0);
            backCard.setVisibility(View.VISIBLE); backCard.setAlpha(1);
            backCard.setTranslationX(0); backCard.setTranslationY(0);
            if (!prepared) {
                backCard.revealInPlace();
                if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                    setPreviewScale(.95f);
                    backCard.springArrivalScale();
                }
            }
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
        hidePreview();
        fitCard(canvas, bitmap);
        if (bitmap != null) {image.setImageBitmap(bitmap);canvas.setVisibility(View.VISIBLE);}
        else {
            image.setImageDrawable(null);
            image.setVisibility(View.GONE);
            canvas.setVisibility(View.INVISIBLE);
            emptyMessage.setVisibility(View.VISIBLE);
            emptyMessage.setText(R.string.photo_unreadable);
            skipPhoto.setText(!favoritesMode && !trashMode ? R.string.skip_photo
                    : nextPreview == null ? R.string.return_to_review : R.string.next_photo);
            skipPhoto.setVisibility(View.VISIBLE);
            readActions.setVisibility(View.VISIBLE);
            if (metadata.getParent() != deck) metadata.setVisibility(View.INVISIBLE);
            updateActionFeedback("", 0);
            updateActionBar();
        }
        canvas.revealInPlace();
        photoAvailable=bitmap!=null;
        if (photoAvailable && !pageChanging) presentation.enter(canvas, backCard);
        else presentation.showHeader();
        if(pageChanging)finishPageChange();
        else for(PhotoActionButton button:actionButtons)updateActionEnabled(button);
        updateBackdrop("up", 0);
    }

    private SwipeCard createCard(boolean front) {
        SwipeCard card = new SwipeCard(this);
        card.setEnabled(front);
        card.setTranslationZ(front ? dp(1) : 0);
        card.setOnClickListener(v -> openDetails());
        card.setContentDescription("查看照片");
        card.setBackgroundColor(SURFACE);
        ImageView photo = new ImageView(this);
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(photo, new FrameLayout.LayoutParams(-1, -1));
        if (!front) {
            card.setVisibility(View.INVISIBLE);
            card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            photo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        deck.addView(card, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        return card;
    }

    private void pickUpNext() {
        if (!canvas.isTransitioning() || spareCard.coasting() || pageChanging || !previewLanded || releasedPreview == null
                || pendingTrashIds.length != 0 || (busy && (pendingSwipe == null
                || !Boolean.TRUE.equals(pendingSwipe.saved)))) return;
        if (!(backImage.getDrawable() instanceof BitmapDrawable shown) || !backCard.isLaidOut()
                || backCard.isLayoutRequested()) return;
        Photo target = backCard.getTranslationZ() > 0 ? previousPreview : nextPreview;
        if (target == null || thumbnails.get(target.id) != shown.getBitmap()) return;
        canvas.handOffFlight();
    }

    private void promotePreview() {
        SwipeCard retired = canvas;
        if (retired.coasting()) {
            retired.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            SwipeCard exiting = retired;
            retired = spareCard;
            spareCard = exiting;
        }
        ImageView retiredImage = (ImageView) retired.getChildAt(0);
        retired.setVisibility(View.INVISIBLE);
        canvas = backCard; image = backImage;
        backCard = retired; backImage = retiredImage;
        canvas.adoptPreview(); canvas.setTranslationZ(dp(1)); backCard.setTranslationZ(0);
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
        positionMetadata(promoted.width,promoted.topMargin+promoted.height);
        palette.arrive();
        backdropDeferred = false;
        hidePreview();
        photoAvailable=displayedImage!=null;
        for(PhotoActionButton button:actionButtons)updateActionEnabled(button);
        updateActionFeedback("",0);
        updateBackdrop("up", 0);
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
        if (photoSummary == null) {
            photoSummary = new PhotoSummary(photos);scopeTotal=0;scopeReviewed=0;
            if(reviewAlbumId==null){scopeTotal=photos.size();scopeReviewed=photoSummary.reviewed;}
            else for(Photo photo:photos)if(inReviewScope(photo)){scopeTotal++;if(!photo.pending)scopeReviewed++;}
        }
        return photoSummary;
    }

    private void openDetails() {
        if (busy || pageChanging || !photoAvailable || detailsOpened || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        Photo photo = currentPhoto();
        if (photo == null) return;
        detailsOpened = true;
        ViewerPreview.offer(photo.uri(), displayedImage, canvas, backCard, SURFACE,
                activeActionKey == 0 ? metadata : actionBar);
        startActivity(new Intent(this, PhotoViewerActivity.class).setData(photo.uri())
                .putExtra("photo_name", photo.name));
    }

    private void render() {
        deck.removeCallbacks(showLoading);
        deck.removeCallbacks(readTimeout);
        flip.finish();
        canvas.cancelHold();
        presentation.finish();
        readActions.setVisibility(View.GONE);
        if(!favoritesMode&&!trashMode)
            reviewHistory.show(current>=0&&current<photos.size()?photos.get(current).id:ReviewHistory.END);
        photoAvailable = false;
        preparePreviews();
        renderActions();
        Photo photo = currentPhoto();
        photoAvailable = false;
        summary();int done = scopeReviewed;
        boolean reviewing = !favoritesMode && !trashMode;
        String scope = reviewAlbumName == null ? "全部相册" : reviewAlbumName;
        albumDial.setVisibility(reviewing ? View.VISIBLE : View.GONE);
        libraryTools.setVisibility(reviewing ? View.GONE : View.VISIBLE);
        int icon = trashMode ? R.drawable.ic_trash_mode : R.drawable.ic_favorite_mode;
        if (!reviewing && icon != backIcon) {
            backButton.setActivated(false);
            backButton.setImageResource(icon);
            backIcon = icon;
        }
        backButton.setActivated(!reviewing);
        albumDial.setContentDescription("切换相册，" + scope);
        albumDial.update(done, scopeTotal, reviewing && canvas.isTransitioning() && !pageChanging);
        scopeLabel.setText(scope);
        scopeLabel.setVisibility(reviewing ? View.VISIBLE : View.GONE);
        int queuedCount = queuedPhotos().size();
        screenTitle.setText(trashMode ? "待回收" : favoritesMode ? "收藏夹" : "");
        screenTitle.setVisibility(trashMode || favoritesMode ? View.VISIBLE : View.GONE);
        counter.setTextColor(trashMode || favoritesMode ? MUTED : WHITE);
        String count = Integer.toString(trashMode ? queuedCount : favoritesMode ? favoritePhotos().size() : done);
        String suffix = trashMode || favoritesMode ? " 张照片" : " / " + scopeTotal;
        SpannableString progress = new SpannableString(count + suffix);
        if (reviewing) {
            float width = Math.max(dp(80), counter.getWidth());
            if (counter.getWidth() == 0) width = dp(200);
            float space = width - counter.getPaint().measureText(suffix);
            float factor = Math.max(1, Math.min(1.8f, space / (counter.getPaint().measureText(count) * 1.12f)));
            progress.setSpan(new TypefaceSpan(COUNT_HEAVY), 0, count.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            progress.setSpan(new RelativeSizeSpan(factor), 0, count.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            progress.setSpan(new android.text.style.ForegroundColorSpan(MUTED), count.length(),
                    progress.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        boolean changed = !progress.toString().contentEquals(counter.getText());
        counter.setText(progress);
        if (changed && reviewing && counter.isLaidOut() && !pageChanging
                && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            counter.animate().cancel();
            counter.setTranslationY(dp(3));
            counter.setAlpha(.6f);
            counter.animate().alpha(1).translationY(0).setDuration(170)
                    .setInterpolator(new android.view.animation.PathInterpolator(.2f, 0, 0, 1)).start();
        }
        imageGeneration++;
        completion.hide();
        if (photo == null) {
            hidePreview();
            displayedImage = null; image.setImageDrawable(null); canvas.setVisibility(View.INVISIBLE);
            fitCard(canvas, null);
            image.setVisibility(View.GONE);
            palette.bind(null);
            if (reviewing && !skipped.isEmpty()) {
                emptyMessage.setVisibility(View.VISIBLE);
                emptyMessage.setText(getString(R.string.photo_skipped, skipped.size()));
                skipPhoto.setVisibility(View.GONE);
                readActions.setVisibility(View.VISIBLE);
            } else if (reviewing && scopeTotal > 0 && done == scopeTotal) {
                emptyMessage.setVisibility(View.GONE);
                showCompletion();
            } else {
                emptyMessage.setVisibility(View.VISIBLE);
                emptyMessage.setText(trashMode ? "没有待回收的照片" : favoritesMode ? "没有收藏的照片" :
                        scopeTotal == 0 ? "没有可访问的照片" : "已到最后一张");
            }
            presentation.showHeader();
            aura.bind(null, null);
            detail.showDate("", 0, false);
            albumDetail.setText("");
            metadata.setVisibility(View.INVISIBLE);
            if (!favoritesMode && !trashMode) getPreferences(MODE_PRIVATE).edit().putLong("current_photo", -1).apply();
            backdropDeferred = false;
            canvas.revealInPlace();
            if(pageChanging)finishPageChange();
            return;
        }
        emptyMessage.setVisibility(View.GONE);
        metadata.setVisibility(View.VISIBLE);
        palette.bind(null);
        image.setVisibility(View.VISIBLE);
        image.setContentDescription(photo.name + "，" + photo.album);
        albumDetail.setText(photo.album);
        if (!favoritesMode && !trashMode) getPreferences(MODE_PRIVATE).edit().putLong("current_photo", photo.id).apply();
        int generation = imageGeneration;
        boolean entering = canvas.isTransitioning();
        Bitmap cached = thumbnails.get(photo.id);
        if (cached != null) displayPhoto(cached, entering, generation);
        else {
            if (!entering) {
                aura.bind(null, null);
                detail.showDate("", 0, false);
                hidePreview();
                if (!pageChanging) {
                    displayedImage = null;
                    image.setImageDrawable(null);
                }
                canvas.setVisibility(View.INVISIBLE);
            }
            if (!pageChanging) deck.postDelayed(showLoading, 500);
            deck.postDelayed(readTimeout, READ_TIMEOUT_MS);
            loadPreview(photo).whenComplete((result, error) -> runOnUiThread(() -> {
                if (isDestroyed() || generation != imageGeneration) return;
                deck.removeCallbacks(showLoading);
                deck.removeCallbacks(readTimeout);
                emptyMessage.setVisibility(View.GONE);
                displayPhoto(result, entering, generation);
            }));
        }
        prefetch(nextPreview);
        prefetch(previousPreview);
    }

    private void showCompletion() {
        int favorites = 0, queued = 0;
        for (Photo photo : photos) {
            if (!inReviewScope(photo)) continue;
            if (photo.status == 2) favorites++;
            if (SwipeDecision.queued(photo.status)) queued++;
        }
        List<Bitmap> recent = new ArrayList<>(3);
        long[] visits = reviewHistory.snapshot();
        for (int i = reviewHistory.position(); i >= 0 && recent.size() < 3; i--) {
            long id = visits[i];
            if (id == ReviewHistory.END || !availableInReview(id)) continue;
            Bitmap bitmap = thumbnails.get(id);
            if (bitmap != null && !recent.contains(bitmap)) recent.add(bitmap);
        }
        positionCompletion();
        completion.show(recent, favorites, queued);
    }

    private void positionCompletion() {
        if (deck.getHeight() == 0) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) completion.getLayoutParams();
        int top = statusInset + headerHeight();
        int available = Math.max(1, deck.getHeight()-top-navigationInset-dp(12));
        int height = Math.min(dp(300), available);
        top += (available-height)/2;
        if (lp.height == height && lp.topMargin == top) return;
        lp.topMargin = top;
        lp.height = height;
        completion.setLayoutParams(lp);
    }

    private void swipe(String direction) {
        if (pendingSwipe != null) {
            pendingSwipe.animationFinished = true;
            finishPreparedSwipe();
            return;
        }
        if (busy) return;
        updateActionFeedback("", 0);
        if (readFailed() && !favoritesMode && !trashMode && "up".equals(direction)) {
            lastDecision = null;
            Photo photo = currentPhoto();
            if (photo.pending) skipped.add(photo.id);
            advanceReview();
            render();
            return;
        }
        if (trashMode) {
            if ("left".equals(direction)) updateCurrent(2);
            else {
                int size = queuedPhotos().size();
                if (size > 0) trashIndex = (trashIndex + ("down".equals(direction) ? size - 1 : 1)) % size;
                render();
            }
            return;
        }
        if (!favoritesMode && currentPhoto() == null && "down".equals(direction)) {
            previous();
            return;
        }
        if (currentPhoto() == null) return;
        if (favoritesMode) {
            switch (direction) {
                case "up": nextFavorite(); break;
                case "down": previousFavorite(); break;
                case "right": updateCurrent(SwipeDecision.queueStatus(currentPhoto().status)); break;
                default: nextFavorite(); break;
            }
        } else {
            switch (direction) {
                case "down": previous(); break;
                case "left": updateCurrent(2); break;
                case "right": updateCurrent(SwipeDecision.queueStatus(currentPhoto().status)); break;
                default: updateCurrent(1); break;
            }
        }
    }

    private void previous() {
        int previous=previousReview();
        if(previous>=0){
            reviewHistory.backTo(photos.get(previous).id);
            current=previous;
            render();
            return;
        }
        Toast.makeText(this, "已经是这一轮的第一张", Toast.LENGTH_SHORT).show();
        render();
    }

    private void beginPageChange() {
        beginPageChange(null);
    }

    private void beginPageChange(SwipeTrail trail) {
        undoTrail = trail;
        lastDecision = null;
        favoriteFlight.stop();
        menuButton.stopConfirmation();
        boolean waiting = pageChanging && pageMotion == null && pageGhost != null;
        stopPageMotion();
        if (!waiting) {
            // Freeze before resetting the drag springs or changing the bitmap, including
            // the stack edge, date and any partially faded layer from a previous switch.
            MotionLayer previous = pageGhost;
            pageGhost = MotionLayer.hold(deck);
            if (previous != null) previous.remove();
            else if (pageGhost != null) pageGhost.remember(canvas,displayedImage);
            if (metadata.getParent() != deck) MotionLayer.changeLabel(metadata, dp(7));
        }
        pageChanging = true;
        swipeCue.clear();
        if (trail == null) MotionLayer.changeLabel((View)albumDial.getParent(), dp(favoritesMode || trashMode ? -9 : 9));
        counter.animate().cancel();
        counter.setAlpha(1);
        counter.setTranslationY(0);
        hidePreview();
        canvas.revealInPlace();
        canvas.setAlpha(0);
        metadata.animate().cancel();
        metadata.animate().setStartDelay(0);
        metadata.setTranslationY(0);
        metadata.setAlpha(0);
        palette.setEnabled(false);
        emptyState.setAlpha(0);
    }

    private void finishPageChange() {
        if (!pageChanging) return;
        stopPageMotion();
        if (!android.animation.ValueAnimator.areAnimatorsEnabled() || pageGhost == null) {
            cancelPageChange();
            return;
        }
        if (undoTrail != null && photoAvailable) {
            rewindPhoto(undoTrail);
            return;
        }
        boolean returning = !favoritesMode && !trashMode;
        float travel = dp(returning ? -12 : 12);
        float start = returning ? 1.032f : .948f;
        float end = returning ? .948f : 1.032f;
        float oldAlpha = pageGhost.getAlpha();
        FrameLayout.LayoutParams bounds = (FrameLayout.LayoutParams)canvas.getLayoutParams();
        boolean morph = photoAvailable && pageGhost.target(displayedImage, cardCenterX(bounds),
                bounds.topMargin,bounds.width,bounds.height);
        boolean preview = photoAvailable && bindPreview("up");
        float peek = 0;
        if (preview) {
            depth.reveal(backImage, 0);
            PreviewPose rest = stackedPose("up");
            applyPreviewPose(rest, 0, rest.scale());
            peek = rest.alpha();
            backCard.setAlpha(0);
            backCard.setVisibility(View.VISIBLE);
        }
        final float peekAlpha = peek;
        canvas.setAlpha(0);
        pageMotion = android.animation.ValueAnimator.ofFloat(0, .36f);
        pageMotion.setDuration(360);
        pageMotion.setInterpolator(new android.view.animation.LinearInterpolator());
        pageMotion.addUpdateListener(a -> {
            float t = (float)a.getAnimatedValue();
            float p = PlatterMotion.settle(t, .36f, 355, .76f);
            float offset;
            if (morph) {
                offset = pageGhost.interpolate(t,p);
            } else {
                // Empty states and interrupted switches resume from the composed screen.
                float out = PlatterMotion.ease((t-.025f)/.205f);
                pageGhost.setAlpha(oldAlpha*(1-out));
                pageGhost.setTranslationY(-travel*p);
                pageGhost.setScaleX(mix(1,end,p));
                pageGhost.setScaleY(pageGhost.getScaleX());
                canvas.setAlpha(PlatterMotion.ease(t/.16f));
                canvas.setScaleX(mix(start,1,p));
                canvas.setScaleY(canvas.getScaleX());
                offset = travel*(1-p);
                canvas.setTranslationY(offset);
            }
            metadata.setAlpha(PlatterMotion.ease((t-.095f)/.16f));
            metadata.setTranslationY(metadata.getParent() == deck ? offset : travel*(1-p));
            emptyState.setAlpha(PlatterMotion.ease((t-.07f)/.18f));
            if (preview) backCard.setAlpha(peekAlpha * PlatterMotion.ease((t-.245f)/.11f));
        });
        pageMotion.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (animation == pageMotion) cancelPageChange();
            }
        });
        pageMotion.start();
    }

    private void rewindPhoto(SwipeTrail trail) {
        // The departing photo becomes the real stack behind the returning one.
        boolean preview = bindPreview("up");
        PreviewPose rest = preview ? stackedPose("up") : null;
        int[] colors = preview ? previewColors("up") : null;
        if (preview) {
            backCard.setVisibility(View.VISIBLE);
            applyPreviewPose(rest, 1, 1);
            aura.drag(backCard, colors, 1);
        }
        trail.rewind(0, canvas);
        canvas.setAlpha(1);
        pageMotion = android.animation.ValueAnimator.ofFloat(0, 1);
        pageMotion.setDuration(420);
        pageMotion.setInterpolator(new android.view.animation.LinearInterpolator());
        pageMotion.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            float progress = PlatterMotion.ease((t - .08f) / .9f);
            trail.rewind(progress, canvas);
            pageGhost.setAlpha(1 - PlatterMotion.ease(t / .32f));
            if (preview) {
                applyPreviewPose(rest, 1 - progress, 1);
                depth.reveal(backImage, 1 - progress);
                aura.drag(backCard, colors, 1 - progress);
            } else aura.setAlpha(progress);
            metadata.setAlpha(PlatterMotion.ease((t - .43f) / .55f));
        });
        pageMotion.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (animation != pageMotion) return;
                cancelPageChange();
                if (canvas.hasWindowFocus()) canvas.performHapticFeedback(android.view.HapticFeedbackConstants.GESTURE_END);
            }
        });
        pageMotion.start();
    }

    private void cancelPageChange() {
        stopPageMotion();
        if (pageGhost != null) pageGhost.remove();
        pageGhost = null;
        if (undoTrail != null) {
            undoTrail.rewind(1, canvas);
            undoTrail = null;
            aura.setAlpha(1);
        }
        pageChanging = false;
        if (canvas != null) {
            canvas.setAlpha(1);
            canvas.setTranslationY(0);
            canvas.setScaleX(1);
            canvas.setScaleY(1);
            metadata.setAlpha(1);
            metadata.setTranslationY(0);
            palette.setEnabled(true);
            emptyState.setAlpha(1);
            for (PhotoActionButton button : actionButtons) updateActionEnabled(button);
            updateBackdrop("up", 0);
        }
    }

    private void stopPageMotion(){if(pageMotion!=null){pageMotion.removeAllListeners();pageMotion.removeAllUpdateListeners();pageMotion.cancel();pageMotion=null;}}

    private void toggleFavorites() {
        if (busy || pendingTrashIds.length != 0) return;
        if (!hasAccess()) { requestAccess(); return; }
        beginPageChange();
        trashMode = false;
        favoritesMode = !favoritesMode;
        favoriteIndex = 0;
        if (!favoritesMode && current < 0) current = nextPending(-1);
        renderActions(); render();
    }

    private void openOverview() {
        if (busy || canvas.isTransitioning() || pendingTrashIds.length != 0 || (!favoritesMode && !trashMode)) return;
        startActivityForResult(new Intent(this, OverviewActivity.class).putExtra("trash",trashMode),OVERVIEW_REQUEST);
    }

    private void applyOverviewSelection() {
        if (pendingOverviewId < 0) return;
        List<Photo> list=trashMode?queuedPhotos():favoritePhotos();
        for(int i=0;i<list.size();i++)if(list.get(i).id==pendingOverviewId){
            if(trashMode)trashIndex=i;else favoriteIndex=i;
            break;
        }
        pendingOverviewId=-1;
    }

    private void toggleTrash() {
        if (busy || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        if (!hasAccess()) { requestAccess(); return; }
        beginPageChange();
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
        if (busy||pageChanging||!photoAvailable) return;
        Photo photo = currentPhoto();
        if (photo == null) return;
        // Reviewing history must not silently remove an existing favorite when skipping it.
        final int savedStatus = !favoritesMode && !trashMode && status == 1 && photo.status == 2 ? 2 : status;
        final Boolean systemFavorite = status == 2 ? Boolean.TRUE : favoritesMode && status == 1 ? Boolean.FALSE : null;
        busy = true;
        worker.execute(() -> {
            String failure = null;
            try { PhotoFavorites.saveStatus(database, getContentResolver(), photo, savedStatus, systemFavorite); }
            catch (Exception e) { failure = saveFailure(e, systemFavorite); }
            final String errorMessage = failure;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                if (errorMessage != null) { Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show(); render(); return; }
                applySavedStatus(photo, savedStatus);
            });
        });
    }

    private void prepareSwipe(String direction) {
        lastDecision = null;
        favoriteFlight.stop();
        menuButton.stopConfirmation();
        for(PhotoActionButton button:actionButtons)if(button.direction.equals(direction)){
            button.confirm();
        }
        prefetch(previewPhoto(direction));
        Photo photo = currentPhoto();
        if (busy || photo == null || !photoAvailable) return;
        int status;
        if ("right".equals(direction) && !trashMode) status = SwipeDecision.queueStatus(photo.status);
        else if ("left".equals(direction) && !favoritesMode) status = 2;
        else if ("up".equals(direction) && !favoritesMode && !trashMode) status = photo.status == 2 ? 2 : 1;
        else return;
        PendingSwipe decision = new PendingSwipe(photo, status);
        pendingSwipe = decision; busy = true;
        worker.execute(() -> {
            boolean saved = true;
            Boolean systemFavorite = "left".equals(direction) ? Boolean.TRUE : null;
            try {
                decision.changedSystemFavorite = PhotoFavorites.saveStatus(database, getContentResolver(),
                        decision.photo, decision.status, systemFavorite);
            }
            catch (Exception error) { saved = false; decision.errorMessage = saveFailure(error, systemFavorite); }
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
        updateActionFeedback("", 0);
        if (!decision.saved) {
            swipeCue.clear();
            canvas.revealInPlace();
            Toast.makeText(this, decision.errorMessage, Toast.LENGTH_SHORT).show();
            render();
            return;
        }
        boolean queued = SwipeDecision.queued(decision.status);
        boolean favorite = decision.status == 2 && decision.photo.status != 2;
        if (queued || favorite || decision.changedSystemFavorite) {
            if (!favoritesMode && !trashMode) {
                lastDecision = new ReviewUndo(decision.photo, decision.photo.status, decision.photo.pending,
                        decision.changedSystemFavorite, queued, canvas.takeTrail());
            }
            if (queued) menuButton.confirm(R.drawable.ic_trash, CORAL);
            else favoriteFlight.send(swipeCue, menuButton, MINT);
        }
        swipeCue.clear();
        applySavedStatus(decision.photo, decision.status);
    }

    private void undoSwipe(ReviewUndo undo) {
        if (undo == null || lastDecision != undo || busy || pageChanging || canvas.isTransitioning()
                || favoritesMode || trashMode || pendingTrashIds.length != 0) return;
        int index = indexOf(undo.photo.id);
        if (index < 0 || photos.get(index) != undo.photo) return;
        busy = true;
        worker.execute(() -> {
            try {
                PhotoFavorites.saveStatus(database, getContentResolver(), undo.photo, undo.status,
                        undo.pending, undo.removeFavorite ? Boolean.FALSE : null);
            } catch (RuntimeException error) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    busy = false;
                    Toast.makeText(this, "撤销失败，请重试", Toast.LENGTH_SHORT).show();
                });
                return;
            }
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy = false;
                if (lastDecision != undo) return;
                beginPageChange(undo.trail);
                undo.photo.status = undo.status;
                undo.photo.pending = undo.pending;
                invalidatePhotoSummary();
                reviewHistory.backTo(undo.photo.id);
                current = index;
                render();
            });
        });
    }

    private String saveFailure(Exception error, Boolean systemFavorite) {
        android.util.Log.w("PhotoDrift", "Could not save photo status", error);
        if (systemFavorite != null) {
            if (error instanceof SecurityException && checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)
                    != PackageManager.PERMISSION_GRANTED) return "同步喜欢需要允许访问所有照片";
            return "同步喜欢失败，请重试";
        }
        return "保存失败，请重试";
    }

    private void applySavedStatus(Photo photo, int status) {
        if ((favoritesMode || trashMode) && photoAvailable && !canvas.isTransitioning()) beginPageChange();
        photo.status = status;
        photo.pending = status == 0;
        if (!photo.pending) skipped.remove(photo.id);
        invalidatePhotoSummary();
        if (trashMode) {
            if (trashIndex >= queuedPhotos().size()) trashIndex = 0;
        } else if (favoritesMode) {
            if (favoriteIndex >= favoritePhotos().size()) favoriteIndex = 0;
        } else advanceReview();
        render();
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
        if(request==PICK_REQUEST){
            if(result==RESULT_OK&&data!=null){
                pendingSelectionUris.clear();
                android.content.ClipData items=data.getClipData();
                int count=items==null?(data.getData()==null?0:1):items.getItemCount();
                for(int i=0;i<count;i++){
                    Uri uri=items==null?data.getData():items.getItemAt(i).getUri();
                    if(uri==null)continue;
                    try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}
                    pendingSelectionUris.add(uri.toString());
                }
                if(!pendingSelectionUris.isEmpty())resolveSelectedPhotos();
            }
            return;
        }
        if (request == OVERVIEW_REQUEST) {
            if (result == RESULT_OK && data != null) {
                Photo prior=currentPhoto();long chosen=data.getLongExtra("photo_id",-1);
                if(!photos.isEmpty()&&(prior==null||prior.id!=chosen))beginPageChange();
                boolean selectedTrash=data.getBooleanExtra("trash",false);
                trashMode=selectedTrash;favoritesMode=!selectedTrash;
                pendingOverviewId=data.getLongExtra("photo_id",-1);
                // A rotated/recreated parent may receive this before its asynchronous scan.
                // Keep the media ID until the library is populated instead of losing the choice.
                if(!photos.isEmpty()) {
                    applyOverviewSelection();renderActions();render();
                }
            }
            return;
        }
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
                    if (index >= 0) {photos.get(index).status = 3;photos.get(index).pending=false;}
                }
                invalidatePhotoSummary();
                if (trashMode) {
                    if (trashIndex >= queuedPhotos().size()) trashIndex = 0;
                } else if (favoritesMode) {
                    if (favoriteIndex >= favoritePhotos().size()) favoriteIndex = 0;
                } else {
                    advanceReview();
                }
                render();
            });
        });
    }
}
