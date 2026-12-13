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
    private static final int OVERVIEW_REQUEST = 13;
    private static final int PICK_REQUEST = 14;
    private static final int STACK_PEEK_DP = 8;
    private static final int PHOTO_CAPTION_GAP_DP = STACK_PEEK_DP + 16;
    private static final Typeface COUNT_HEAVY = Typeface.create(Typeface.DEFAULT, 900, false);
    private int BG, SURFACE, WHITE, MUTED, MINT, CORAL;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService images = Executors.newFixedThreadPool(2);
    private volatile Size thumbnailSize = new Size(1080, 1440);
    private final DateFormat photoDate = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.CHINA);
    private final List<Photo> photos = new ArrayList<>();
    private final ReviewHistory reviewHistory = new ReviewHistory();
    private PhotoSummary photoSummary;
    private String reviewAlbumId,reviewAlbumName;
    private int scopeTotal,scopeReviewed;
    private TextView scopeLabel, screenTitle;
    private AlbumDial albumDial;
    private PhotoPalette palette;
    private final LruCache<Long, int[]> palettes = new LruCache<>(64);
    private PhotoDatabase database;
    private FrameLayout root;
    private FrameLayout actionBar;
    private int statusInset;
    private int navigationInset;
    private LinearLayout metadata;
    private ActionDock actions;
    private FlutterDockHost flutterDock;
    private View nativeDockSurface;
    private boolean sheetVisible;
    private final List<PhotoActionButton> actionButtons = new ArrayList<>();
    private int actionMode = -1;
    private boolean actionBatchLarge;
    private final java.util.Map<Integer,ActionRow> actionRows=new java.util.HashMap<>();
    private int activeActionKey=-1;
    private static final class ActionRow {final ActionDock dock;final List<PhotoActionButton> buttons;ActionRow(ActionDock dock,List<PhotoActionButton> buttons){this.dock=dock;this.buttons=buttons;}}
    private SwipeCard canvas;
    private ImageView image;
    private PhotoStage deck;
    private SwipeCard backCard;
    private ImageView backImage;

    private Bitmap displayedImage;
    private Photo nextPreview, previousPreview;
    private String dragDirection = "up";
    private boolean backdropDeferred;
    private boolean returningPreviousPreview;
    private float dragProgress;
    private PreviewPose releasedPreview;
    private boolean previousAvailable;
    private final LruCache<Long, Bitmap> thumbnails = new LruCache<>((int) Math.min(48L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(Long key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private final java.util.Set<Long> prefetching = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private TextView counter, detail, albumDetail, emptyMessage, trashCount;
    private ImageButton favoritesButton, trashButton;
    private ImageButton overviewButton;
    private int current = -1;
    private int favoriteIndex = 0;
    private int imageGeneration = 0;
    private boolean favoritesMode = false;
    private boolean trashMode = false;
    private int trashIndex = 0;
    private boolean busy = false;
    private long[] pendingTrashIds = new long[0];
    private boolean photoAvailable;
    private boolean detailsOpened;
    private PendingSwipe pendingSwipe;
    private long pendingOverviewId = -1;
    private ArrayList<String> pendingSelectionUris = new ArrayList<>();
    private MotionLayer pageGhost;
    private boolean pageChanging;
    private android.animation.ValueAnimator pageMotion;

    private static final class PendingSwipe {
        final Photo photo;
        final int status;
        boolean animationFinished;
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
            if (busy || canvas.isTransitioning()) return;
            if (trashMode) toggleTrash();
            else if (favoritesMode) toggleFavorites();
            else finish();
        });
        if(!pendingSelectionUris.isEmpty())resolveSelectedPhotos();
        else if (hasAccess()) scan(); else showPermission();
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
        if (flutterDock != null) flutterDock.resumeDock();
        if (!hasAccess() && !photos.isEmpty()) showPermission();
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

    @Override protected void onPause() {
        if (flutterDock != null) flutterDock.pauseDock();
        super.onPause();
    }

    @Override protected void onDestroy() {
        PhotoSheet.destroy(this);

        for(ActionRow row:actionRows.values())row.dock.animate().setListener(null).cancel();
        cancelPageChange();
        if (flutterDock != null) flutterDock.destroyDock();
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
                if (flutterDock != null) {
                    FrameLayout.LayoutParams dockParams =
                            (FrameLayout.LayoutParams) flutterDock.getLayoutParams();
                    dockParams.height = actionBar.getLayoutParams().height + dp(13) + navigationInset;
                    flutterDock.setLayoutParams(dockParams);
                }
                if(deck!=null&&canvas!=null)fitCard(canvas,displayedImage);
            }
            return insets;
        });
        setContentView(root);
        boolean largeHeader = stackedHeader();
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(largeHeader ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        header.setGravity(largeHeader ? Gravity.END : Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);
        FrameLayout.LayoutParams headerLp = new FrameLayout.LayoutParams(-1, headerHeight() - dp(6), Gravity.TOP);
        headerLp.setMargins(dp(16), dp(6), dp(16), 0);
        root.addView(header, headerLp);

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        // Reclaim the hidden overview slot for long album names and larger counts.
        // The fixed trailing edge keeps the visible tool buttons anchored.
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                largeHeader ? -1 : 0, largeHeader ? 0 : -1, 1);
        if (!largeHeader) headingParams.setMarginEnd(-dp(44));
        header.addView(heading, headingParams);
        albumDial = new AlbumDial(this);
        albumDial.setOnClickListener(v -> openAlbums());
        heading.addView(albumDial, new LinearLayout.LayoutParams(dp(48), dp(48)));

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
        overviewButton=iconButton(R.drawable.ic_grid,"总览",WHITE,Color.TRANSPARENT,48);
        overviewButton.setId(R.id.open_overview);overviewButton.setOnClickListener(v->openOverview());
        overviewButton.setVisibility(View.INVISIBLE);
        ToolCapsule tools=new ToolCapsule(this);
        header.addView(tools,new LinearLayout.LayoutParams(dp(192),dp(48)));
        tools.addView(overviewButton,new LinearLayout.LayoutParams(dp(48),dp(48)));
        favoritesButton=iconButton(R.drawable.ic_favorite_mode,"收藏夹",WHITE,Color.TRANSPARENT,48);
        favoritesButton.setOnClickListener(v -> {if(!canvas.isTransitioning())toggleFavorites();});
        tools.addView(favoritesButton,new LinearLayout.LayoutParams(dp(48),dp(48)));
        FrameLayout trashControl=new FrameLayout(this);tools.addView(trashControl,new LinearLayout.LayoutParams(dp(48),dp(48)));
        trashButton=iconButton(R.drawable.ic_trash_mode,"待回收 0",WHITE,Color.TRANSPARENT,48);trashButton.setOnClickListener(v -> toggleTrash());
        trashControl.addView(trashButton,new FrameLayout.LayoutParams(-1,-1));
        trashCount=label("",10,Color.luminance(CORAL)>.179f?Color.BLACK:Color.WHITE,false);trashCount.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,10);trashCount.setGravity(Gravity.CENTER);trashCount.setMinWidth(dp(15));
        trashCount.setTypeface(COUNT_HEAVY);
        trashCount.setFontFeatureSettings("tnum");
        trashCount.setPadding(dp(3),0,dp(3),0);trashCount.setBackground(shape(CORAL,ContinuousCorner.FULL));
        trashCount.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams countLp=new FrameLayout.LayoutParams(-2,dp(15),Gravity.TOP|Gravity.END);countLp.topMargin=dp(2);countLp.setMarginEnd(dp(1));
        trashControl.addView(trashCount,countLp);
        ImageButton more=iconButton(R.drawable.ic_more,"更多",WHITE,Color.TRANSPARENT,48);more.setOnClickListener(this::showMenu);
        tools.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));
        tools.setMode(0);
        deck=new PhotoStage(this);deck.setForegroundCard(()->canvas);deck.setClipChildren(true);deck.setClipToPadding(true);
        FrameLayout.LayoutParams stageParams = new FrameLayout.LayoutParams(-1, -1, Gravity.TOP);
        stageParams.topMargin = -statusInset;
        root.addView(deck, 0, stageParams);
        backCard=new SwipeCard(this);backCard.setEnabled(false);backCard.setTranslationZ(0);
        backCard.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        backCard.setOnClickListener(v -> openDetails());backCard.setContentDescription("查看照片");
        backCard.setBackground(shape(SURFACE,ContinuousCorner.PHOTO_RADIUS_DP));
        backImage=new ImageView(this);backImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        backImage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        backCard.addView(backImage,new FrameLayout.LayoutParams(-1,-1));backCard.setVisibility(View.INVISIBLE);
        deck.addView(backCard,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        canvas=new SwipeCard(this);canvas.setBackground(shape(SURFACE,ContinuousCorner.PHOTO_RADIUS_DP));canvas.setTranslationZ(dp(1));
        canvas.setContentDescription("查看照片");canvas.setOnClickListener(v -> openDetails());
        deck.addView(canvas,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setContentDescription("当前照片");
        canvas.addView(image,new FrameLayout.LayoutParams(-1,-1));
        emptyMessage=label("",17,MUTED,false);emptyMessage.setGravity(Gravity.CENTER);emptyMessage.setPadding(dp(32),0,dp(32),0);
        emptyMessage.setTranslationZ(dp(2));deck.addView(emptyMessage,new FrameLayout.LayoutParams(-1,-1));
        deck.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if(r-l!=or-ol||b-t!=ob-ot){
                thumbnailSize=new Size(Math.max(1,r-l-dp(32)),Math.max(1,b-t-dp(8)));
                fitCard(canvas,displayedImage);updateBackdrop(dragDirection,0);
            }
        });
        SwipeCard.Listener gestures = new SwipeCard.Listener() {
            @Override public boolean canSwipe(String direction) {
                if (!favoritesMode && !trashMode && "down".equals(direction) && !previousAvailable) return false;
                if (trashMode && "right".equals(direction)) return false;
                return !busy && !pageChanging && pendingTrashIds.length == 0 && (photoAvailable
                        || (!favoritesMode && !trashMode && currentPhoto()==null && !photos.isEmpty() && "down".equals(direction)));
            }
            @Override public String caption(String direction) {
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
            @Override public void onDrag(String direction, float progress) { updateActionFeedback(direction, progress); updateBackdrop(direction, progress); }
            @Override public android.graphics.RectF viewport() { return photoViewport(); }
            @Override public void onRelease(String direction) { releasePreview(direction); }
            @Override public void onFlightProgress(float progress) { moveReleasedPreview(progress); }
            @Override public void onFlightEnd(boolean animated) { finishPreviewFlight(animated); }
            @Override public void onCommit(String direction) { prepareSwipe(direction); }
            @Override public void onSwipe(String direction) { if("left".equals(direction))pulseFavorite();swipe(direction); }
        };
        canvas.setListener(gestures); backCard.setListener(gestures);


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
        detail = label("", 17, WHITE, true);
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
        nativeDockSurface=dockSurface;
        dockSurface.setElevation(dp(7));
        dockSurface.setOutlineAmbientShadowColor(0x65000000);
        dockSurface.setOutlineSpotShadowColor(0x48000000);
        dockSurface.setBackground(shape(getColor(R.color.dock_surface),ContinuousCorner.FULL));
        dockSurface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams surfaceParams=new FrameLayout.LayoutParams(dockWidth,dockHeight,dockGravity);
        if(landscape)surfaceParams.setMarginEnd(dp(21));
        actionBar.addView(dockSurface,surfaceParams);
        for(int key=0;key<5;key++){
            actions=new ActionDock(this);actionButtons.clear();populateActions(key);
            actions.setTranslationZ(dp(7));
            if(key==0)actions.useNavigationStyle(dockSurface);
            actionRows.put(key,new ActionRow(actions,new ArrayList<>(actionButtons)));
            FrameLayout.LayoutParams row=new FrameLayout.LayoutParams(dockWidth,dockHeight,dockGravity);
            if(landscape)row.setMarginEnd(dp(21));
            actionBar.addView(actions,row);actions.setVisibility(View.INVISIBLE);
        }
        actions=actionRows.get(0).dock;actionButtons.clear();actionButtons.addAll(actionRows.get(0).buttons);
        actionBar.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            int width=Math.max(1,Math.min(dockWidth,r-l-dp(2*ActionDock.EDGE_MARGIN_DP)));
            if(surfaceParams.width!=width){surfaceParams.width=width;dockSurface.setLayoutParams(surfaceParams);}
            for(ActionRow row:actionRows.values()){FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)row.dock.getLayoutParams();if(lp.width!=width){lp.width=width;row.dock.setLayoutParams(lp);}}
        });
        flutterDock = new FlutterDockHost(this, this::runFlutterDockAction, this::updateDockSurface);
        flutterDock.setAlpha(0);
        int flutterWidth = landscape ? dockWidth + dp(42) : FrameLayout.LayoutParams.MATCH_PARENT;
        FrameLayout.LayoutParams flutterParams = new FrameLayout.LayoutParams(
                flutterWidth, dockHeight + dp(29) + navigationInset,
                Gravity.BOTTOM | (landscape ? Gravity.END : Gravity.CENTER_HORIZONTAL));
        FrameLayout.LayoutParams actionBarParams=new FrameLayout.LayoutParams(-1,dockHeight+dp(16),Gravity.BOTTOM);
        actionBarParams.bottomMargin=Math.max(navigationInset,dp(21));
        root.addView(actionBar,actionBarParams);
        // The texture reaches the window edge. Prism applies the inset to the dock itself.
        root.addView(flutterDock, flutterParams);
        renderActions();
        if(landscape){
            deck.removeView(metadata);
            metadata.setPadding(dp(12), 0, dp(12), 0);
            FrameLayout.LayoutParams caption=new FrameLayout.LayoutParams(dp(312),-2,Gravity.CENTER_VERTICAL|Gravity.END);caption.setMarginEnd(dp(20));root.addView(metadata,caption);
        }
    }

    private ImageButton iconButton(int icon, String caption, int tint, int background, int size) {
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
        PhotoMenu.show(this, anchor, action -> {
            if (action == 4) AppearanceDialog.show(this);
            else if(action==6)openAlbums();
            else if(action==5){if(hasAccess())DateRangeDialog.show(this,(start,end)->{setAlbumScope(null);scan(new ReviewSelection(start,end));});else requestAccess();}
            else if (action == 2) choosePhotos();
            else if (!hasAccess()) requestAccess();
            else scan();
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

    private boolean stackedHeader() {
        android.content.res.Configuration config = getResources().getConfiguration();
        return config.fontScale > 1.3f || config.screenWidthDp < 360;
    }

    private int headerHeight() {
        float scale = getResources().getConfiguration().fontScale;
        return dp(stackedHeader() ? 62 + 50 * scale : scale > 1.15f ? 76 : 64);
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
        else if(text.contains("上一张"))icon=R.drawable.ic_previous_photo;
        else if(text.contains("返回"))icon=R.drawable.ic_back;
        boolean compact=!text.equals("选择照片");
        String direction=text.equals("上一张")?"down":text.equals("下一张")?"up":text.equals("回收")?"right":text.equals("收藏")?"left":"";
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
        boolean enabled=text.equals("选择照片")||text.equals("返回整理")||(!pageChanging&&photoAvailable&&currentPhoto()!=null)||(text.equals("上一张")&&previousAvailable&&!pageChanging);
        if(!favoritesMode&&!trashMode&&text.equals("上一张"))enabled=previousAvailable&&!pageChanging;
        button.setEnabled(enabled);
        boolean waiting=currentPhoto()!=null&&(pageChanging||!photoAvailable);
        button.setAlpha(enabled||waiting?1:.35f);
        if (activeActionKey == 0 && flutterDock != null && !waiting && button == actionButtons.get(actionButtons.size()-1)) {
            int mask = 0;
            for (int i = 0; i < actionButtons.size(); i++) {
                if (actionButtons.get(i).isEnabled()) mask |= 1 << i;
            }
            flutterDock.setEnabledActions(mask);
        }
    }

    private boolean runFlutterDockAction(int index) {
        if (activeActionKey != 0 || pageChanging || sheetVisible || busy || canvas.isTransitioning() || pendingTrashIds.length != 0
                || index >= actionButtons.size()) return false;
        PhotoActionButton button = actionButtons.get(index);
        if (!button.isEnabled()) return false;
        return button.performClick();
    }

    // Keep the inset and touch geometry stable while a sheet covers the bottom actions.
    void setSheetVisible(boolean visible) {
        if (sheetVisible == visible) return;
        sheetVisible = visible;
        fadeDock(actionBar, !visible);
        fadeDock(flutterDock, !visible && activeActionKey == 0 && flutterDock.isReady());
    }

    private void fadeDock(View dock, boolean show) {
        dock.animate().cancel();
        float target = show ? 1 : 0;
        if (!dock.isLaidOut() || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            dock.setAlpha(target);
        } else {
            dock.animate().alpha(target).setDuration(show ? 180 : 135)
                    .setInterpolator(new android.view.animation.PathInterpolator(.25f,0,.16f,1)).start();
        }
    }

    private void updateDockSurface() {
        if (flutterDock == null || isDestroyed()) return;
        boolean useFlutter = activeActionKey == 0 && flutterDock.isReady();
        if (!useFlutter) flutterDock.previewAction(-1, 0);
        // Keep the Flutter texture attached. Its old pixels may still be fading,
        // but from this frame only the destination row accepts input.
        flutterDock.setEnabled(useFlutter);
        flutterDock.setImportantForAccessibility(useFlutter ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        fadeDock(flutterDock, useFlutter && !sheetVisible);
        fadeDock(nativeDockSurface, !useFlutter);
        for (ActionRow row : actionRows.values()) {
            ActionDock dock = row.dock;
            boolean show = dock == actions && !useFlutter;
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
        if (activeActionKey == 0 && flutterDock != null && flutterDock.isReady()) {
            int slot = switch (direction) {
                case "down" -> 0;
                case "left" -> 1;
                case "right" -> 2;
                case "up" -> 3;
                default -> -1;
            };
            flutterDock.previewAction(slot, progress);
        } else {
            actions.feedback(direction,progress);
        }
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
        if (activeActionKey == key) return;
        ActionRow previous = actionRows.get(activeActionKey);
        if (previous != null) {
            previous.dock.feedback("", 0);
            for (PhotoActionButton button : previous.buttons) button.setEnabled(false);
        }
        activeActionKey = key;
        ActionRow target = actionRows.get(key);
        actions = target.dock;
        actionButtons.clear();
        actionButtons.addAll(target.buttons);
        for (PhotoActionButton button : actionButtons) updateActionEnabled(button);
        updateDockSurface();
    }

    private void renderActions() {
        if (actions == null) return;
        int mode = trashMode ? 2 : favoritesMode ? 1 : 0;
        boolean empty = mode != 0 && currentPhoto() == null;
        if (empty && pageChanging && actionBar.getVisibility() == View.VISIBLE) {
            actionBar.animate().cancel();
            actionBar.animate().alpha(0).setDuration(145).withEndAction(() -> {
                if ((trashMode || favoritesMode) && currentPhoto() == null) actionBar.setVisibility(View.GONE);
            }).start();
        } else {
            actionBar.setVisibility(empty ? View.GONE : View.VISIBLE);
            if (!empty && !sheetVisible && actionBar.getAlpha() < 1) fadeDock(actionBar, true);
        }
        boolean large = trashMode && queuedPhotos().size() > 1000;
        if (actionMode == mode && actionBatchLarge == large) {
            for (PhotoActionButton button : actionButtons) updateActionEnabled(button);
            return;
        }
        actionMode = mode;
        actionBatchLarge = large;
        selectActionRow(mode==2 && large ? 3 : mode);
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
        } else {
            action("上一张", () -> canvas.animateAction("down"));
            action("收藏", () -> canvas.animateAction("left"));
            action("回收", () -> canvas.animateAction("right"));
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
        reviewHistory.clear();
        thumbnails.evictAll();
        palettes.evictAll();
        photos.clear(); current = -1; favoritesMode = false; trashMode = false;
        invalidatePhotoSummary();
        render();
        emptyMessage.setText("尚未选择照片");
        selectActionRow(4);actionMode=-1;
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
        busy = true;
        if (!photoAvailable && !pageChanging) {
            emptyMessage.setVisibility(View.VISIBLE);
            emptyMessage.setText("正在读取照片…");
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
                    emptyMessage.setText(finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                long previousId = currentPhoto() == null ? -1 : currentPhoto().id;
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
            if (inReviewScope(photo)&&photo.pending&&photo.status!=3&&!SwipeDecision.queued(photo.status)) return i;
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
        return inReviewScope(photo)&&photo.status!=3&&!SwipeDecision.queued(photo.status);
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
        int insetTop=statusInset+headerHeight()+dp(portrait?8:4),insetBottom=navigationInset+(portrait?actionHeight()+dp(30):dp(12));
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

    private void pulseFavorite(){
        ((HeaderIconButton)favoritesButton).pulse();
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
        if (!bindPreview("up")) return;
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

    private void updateBackdrop(String direction, float progress) {
        if (backdropDeferred || pageChanging || !photoAvailable || deck.getWidth() == 0
                || (returningPreviousPreview && progress == 0)) return;
        String previousDirection = dragDirection;
        boolean wasDragging = dragProgress > 0;
        dragDirection = progress > 0 ? direction : "up";
        dragProgress = progress;
        if (progress == 0) {
            boolean animate = (wasDragging || backCard.getVisibility() != View.VISIBLE)
                    && android.animation.ValueAnimator.areAnimatorsEnabled();
            if (animate && "down".equals(previousDirection)) {
                returningPreviousPreview = true;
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
        if (!bindPreview(direction)) return;
        backCard.setVisibility(View.VISIBLE);
        PreviewPose origin = stackedPose(direction);
        if ("down".equals(direction)) {
            float reveal = Math.max(0, Math.min(1, canvas.getTranslationY() / Math.max(1, -origin.y())));
            applyPreviewPose(origin, reveal, PREVIEW_LANDING_SCALE);
            return;
        }
        float dx = Math.abs(canvas.getTranslationX()), dy = Math.abs(canvas.getTranslationY());
        float travel = Math.max(canvas.getWidth(), canvas.getHeight()) * .8f;
        float reveal = Math.min(1, Math.max(dx, dy) / Math.max(dp(1), travel));
        applyPreviewPose(origin, reveal * (.7f + .3f * reveal), PREVIEW_LANDING_SCALE);
    }

    private void releasePreview(String direction) {
        updateActionFeedback(direction, 1);
        backdropDeferred = true;
        backCard.animate().cancel();
        returningPreviousPreview = false;
        releasedPreview = null;
        Bitmap shown = backImage.getDrawable() instanceof BitmapDrawable drawable ? drawable.getBitmap() : null;
        boolean visible = backCard.getVisibility() == View.VISIBLE;
        boolean samePlacement = (backCard.getTranslationZ() > 0) == "down".equals(direction);
        if (!bindPreview(direction)) return;
        if (visible && samePlacement && shown == ((BitmapDrawable) backImage.getDrawable()).getBitmap()) {
            releasedPreview = new PreviewPose(backCard.getTranslationX(), backCard.getTranslationY(), backCard.getScaleX(), backCard.getAlpha());
        } else {
            releasedPreview = stackedPose(direction);
            applyPreviewPose(releasedPreview, 0, PREVIEW_LANDING_SCALE);
        }
        backCard.setVisibility(View.VISIBLE);
    }

    private void moveReleasedPreview(float progress) {
        if (releasedPreview != null) {
            applyPreviewPose(releasedPreview, Math.max(0, Math.min(1, progress)), PREVIEW_LANDING_SCALE);
        }
    }

    private void finishPreviewFlight(boolean animated) {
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
            try {
                Bitmap decoded;
                try { decoded = PhotoPreview.decode(getContentResolver(), photo.uri(), thumbnailSize); }
                catch (Exception | OutOfMemoryError error) {
                    decoded = getContentResolver().loadThumbnail(photo.uri(), thumbnailSize, null);
                    decoded.prepareToDraw();
                }
                int[] colors = PhotoPalette.sample(decoded);
                if (colors != null) palettes.put(photo.id, colors);
                thumbnails.put(photo.id, decoded);
                return decoded;
            } catch (Exception | OutOfMemoryError ignored) { return null; }
        }
    }

    private void prefetch(Photo target) {
        if (target == null || thumbnails.get(target.id) != null || !prefetching.add(target.id)) return;
        images.execute(() -> {
            thumbnail(target);
            prefetching.remove(target.id);
            runOnUiThread(() -> {
                Photo desired = previewPhoto(dragDirection);
                if (!isDestroyed() && desired != null && desired.id == target.id)
                    updateBackdrop(dragDirection, dragProgress);
            });
        });
    }

    private void displayPhoto(Bitmap bitmap, boolean entering, int generation) {
        displayedImage = bitmap;
        Photo active = currentPhoto();
        palette.bind(bitmap == null || active == null ? null : palettes.get(active.id));
        if (entering && bitmap != null) {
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
            image.setVisibility(View.GONE); emptyMessage.setVisibility(View.VISIBLE);
            emptyMessage.setText("无法读取照片");
        }
        canvas.revealInPlace();
        photoAvailable=bitmap!=null;
        if(pageChanging)finishPageChange();
        else for(PhotoActionButton button:actionButtons)updateActionEnabled(button);
        updateBackdrop("up", 0);
    }

    private void promotePreview() {
        SwipeCard retired = canvas;
        ImageView retiredImage = image;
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
        ViewerPreview.offer(photo.uri(),displayedImage);
        startActivity(new Intent(this, PhotoViewerActivity.class).setData(photo.uri())
                .putExtra("photo_name", photo.name));
    }

    private void render() {
        if(!favoritesMode&&!trashMode)
            reviewHistory.show(current>=0&&current<photos.size()?photos.get(current).id:ReviewHistory.END);
        ((ToolCapsule)overviewButton.getParent()).setMode(trashMode?2:favoritesMode?1:0);
        photoAvailable = false;
        preparePreviews();
        renderActions();
        Photo photo = currentPhoto();
        photoAvailable = false;
        summary();int done = scopeReviewed;
        boolean reviewing = !favoritesMode && !trashMode;
        String scope = reviewAlbumName == null ? "全部相册" : reviewAlbumName;
        albumDial.setVisibility(reviewing ? View.VISIBLE : View.GONE);
        if (!stackedHeader()) {
            View heading = (View) albumDial.getParent();
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) heading.getLayoutParams();
            int margin = reviewing ? -dp(44) : 0;
            if (params.getMarginEnd() != margin) {
                params.setMarginEnd(margin);
                heading.setLayoutParams(params);
            }
        }
        albumDial.setContentDescription("切换相册，" + scope);
        albumDial.update(done, scopeTotal);
        scopeLabel.setText(scope);
        scopeLabel.setVisibility(reviewing ? View.VISIBLE : View.GONE);
        favoritesButton.setContentDescription(favoritesMode ? "返回整理" : "收藏夹");
        favoritesButton.setTooltipText(favoritesMode ? "返回整理" : "收藏夹");
        favoritesButton.setActivated(favoritesMode);
        trashButton.setContentDescription(trashMode ? "返回整理" : "待回收 " + queuedPhotos().size());
        trashButton.setTooltipText(trashMode ? "返回整理" : "待回收");
        trashButton.setActivated(trashMode);
        int queuedCount = queuedPhotos().size();
        String badge=queuedCount>99?"99+":Integer.toString(queuedCount);
        if(!badge.contentEquals(trashCount.getText())){
            trashCount.setText(badge);trashCount.animate().cancel();
            if(queuedCount>0&&android.animation.ValueAnimator.areAnimatorsEnabled()){trashCount.setScaleX(.82f);trashCount.setScaleY(.82f);trashCount.animate().scaleX(1).scaleY(1).setDuration(220).setInterpolator(new android.view.animation.OvershootInterpolator(1.5f)).start();}
            else{trashCount.setScaleX(1);trashCount.setScaleY(1);}
        }
        trashCount.setVisibility(!trashMode && queuedCount > 0 ? View.VISIBLE : View.GONE);
        screenTitle.setText(trashMode ? "待回收" : favoritesMode ? "收藏夹" : "");
        screenTitle.setVisibility(trashMode || favoritesMode ? View.VISIBLE : View.GONE);
        counter.setTextColor(trashMode || favoritesMode ? MUTED : WHITE);
        String count = Integer.toString(trashMode ? queuedCount : favoritesMode ? favoritePhotos().size() : done);
        String suffix = trashMode || favoritesMode ? " 张照片" : " / " + scopeTotal;
        SpannableString progress = new SpannableString(count + suffix);
        if (reviewing) {
            float width = Math.max(dp(80), counter.getWidth());
            if (counter.getWidth() == 0) width = dp(stackedHeader() ? 240 : 124);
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
        if (photo == null) {
            hidePreview();
            displayedImage = null; image.setImageDrawable(null); canvas.setVisibility(View.INVISIBLE);
            fitCard(canvas, null);
            image.setVisibility(View.GONE);
            emptyMessage.setVisibility(View.VISIBLE);
            emptyMessage.setText(trashMode ? "没有待回收的照片" : favoritesMode ? "没有收藏的照片" :
                    scopeTotal==0 ? "没有可访问的照片" : done == scopeTotal ? "本轮已整理完成" : "已到最后一张");
            detail.setText(""); albumDetail.setText("");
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
        String date = photo.takenAt > 0 ? photoDate.format(new Date(photo.takenAt)) : "未知日期";
        detail.setText(date); albumDetail.setText(photo.album);
        if (!favoritesMode && !trashMode) getPreferences(MODE_PRIVATE).edit().putLong("current_photo", photo.id).apply();
        int generation = imageGeneration;
        boolean entering = canvas.isTransitioning();
        Bitmap cached = thumbnails.get(photo.id);
        if (cached != null) displayPhoto(cached, entering, generation);
        else {
            if(!entering){hidePreview();if(!pageChanging){displayedImage=null;image.setImageDrawable(null);}canvas.setVisibility(View.INVISIBLE);}
            images.execute(() -> {
            Bitmap result = thumbnail(photo);
            runOnUiThread(() -> {
                if (isDestroyed() || generation != imageGeneration) return;
                displayPhoto(result, entering, generation);
            });
            });
        }
        prefetch(nextPreview);
        prefetch(previousPreview);
    }

    private void swipe(String direction) {
        if (pendingSwipe != null) {
            pendingSwipe.animationFinished = true;
            finishPreparedSwipe();
            return;
        }
        if (busy) return;
        updateActionFeedback("", 0);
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
        MotionLayer.changeLabel((View)albumDial.getParent(), dp(favoritesMode || trashMode ? -9 : 9));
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
        emptyMessage.setAlpha(0);
    }

    private void finishPageChange() {
        if (!pageChanging) return;
        stopPageMotion();
        if (!android.animation.ValueAnimator.areAnimatorsEnabled() || pageGhost == null) {
            cancelPageChange();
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
            emptyMessage.setAlpha(PlatterMotion.ease((t-.07f)/.18f));
            if (preview) backCard.setAlpha(peekAlpha * PlatterMotion.ease((t-.245f)/.11f));
        });
        pageMotion.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (animation == pageMotion) cancelPageChange();
            }
        });
        pageMotion.start();
    }

    private void cancelPageChange() {
        stopPageMotion();
        if (pageGhost != null) pageGhost.remove();
        pageGhost = null;
        pageChanging = false;
        if (canvas != null) {
            canvas.setAlpha(1);
            canvas.setTranslationY(0);
            canvas.setScaleX(1);
            canvas.setScaleY(1);
            metadata.setAlpha(1);
            metadata.setTranslationY(0);
            palette.setEnabled(true);
            emptyMessage.setAlpha(1);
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
        for(PhotoActionButton button:actionButtons)if(button.direction.equals(direction)){
            button.confirm();
        }
        prefetch(previewPhoto(direction));
        Photo photo = currentPhoto();
        if (busy || photo == null) return;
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
            try { PhotoFavorites.saveStatus(database, getContentResolver(), decision.photo, decision.status, systemFavorite); }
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
            canvas.revealInPlace();
            Toast.makeText(this, decision.errorMessage, Toast.LENGTH_SHORT).show();
            render();
            return;
        }
        applySavedStatus(decision.photo, decision.status);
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
