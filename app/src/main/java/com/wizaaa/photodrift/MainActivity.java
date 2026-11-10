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
import android.graphics.drawable.GradientDrawable;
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
    private PhotoDatabase database;
    private FrameLayout root;
    private FrameLayout actionBar;
    private int navigationInset;
    private LinearLayout metadata;
    private ActionDock actions;
    private FlutterDockHost flutterDock;
    private View nativeDockSurface;
    private final List<PhotoActionButton> actionButtons = new ArrayList<>();
    private int actionMode = -1;
    private boolean actionBatchLarge;
    private final java.util.Map<Integer,ActionRow> actionRows=new java.util.HashMap<>();
    private int activeActionKey=-1;
    private static final class ActionRow {final ActionDock dock;final List<PhotoActionButton> buttons;ActionRow(ActionDock dock,List<PhotoActionButton> buttons){this.dock=dock;this.buttons=buttons;}}
    private SwipeCard canvas;
    private ImageView image;
    private FrameLayout deck;
    private SwipeCard backCard;
    private ImageView backImage;

    private Bitmap displayedImage;
    private Photo nextPreview, previousPreview;
    private String dragDirection = "up";
    private boolean backdropDeferred;
    private float dragProgress;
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
    private boolean returningFromSettings;
    private boolean mediaManagementAllowed;
    private boolean photoAvailable;
    private boolean detailsOpened;
    private PendingSwipe pendingSwipe;
    private long pendingOverviewId = -1;
    private ArrayList<String> pendingSelectionUris = new ArrayList<>();
    private RoundedFrame pageGhost;
    private boolean pageChanging;
    private android.animation.ValueAnimator pageMotion;

    private static final class PendingSwipe {
        final Photo photo;
        final int status;
        boolean animationFinished;
        Boolean saved;
        String errorMessage;
        PendingSwipe(Photo photo, int status) { this.photo = photo; this.status = status; }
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
            returningFromSettings = state.getBoolean("returningFromSettings");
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
        out.putBoolean("returningFromSettings", returningFromSettings);
        out.putLong("pendingOverviewId",pendingOverviewId);
        out.putStringArrayList("pendingSelectionUris",pendingSelectionUris);
        super.onSaveInstanceState(out);
    }

    @Override protected void onResume() {
        super.onResume();
        if (flutterDock != null) flutterDock.resumeDock();
        updateMediaAccess();
        if (!hasAccess() && !photos.isEmpty()) showPermission();
        if (returningFromSettings) {
            returningFromSettings = false;
            if (hasAccess()) scan(); else showPermission();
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

    @Override protected void onPause() {
        if (flutterDock != null) flutterDock.pauseDock();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (flutterDock != null) flutterDock.destroyDock();
        for(ActionRow row:actionRows.values())row.dock.animate().setListener(null).cancel();
        cancelPageChange();
        imageGeneration++;
        worker.execute(database::close);
        worker.shutdown();
        images.shutdown();
        super.onDestroy();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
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
        View navigationBackdrop = new View(this);
        navigationBackdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams backdropParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM);
        root.setOnApplyWindowInsetsListener((v,insets) -> {
            android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            // Keep the full-height stage for gestures and reserve the system area for controls.
            root.setPadding(bars.left,bars.top,bars.right,0);
            int systemBarHeight = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            int fadeHeight = systemBarHeight == 0 ? 0 : dp(8);
            int backdropHeight = systemBarHeight + fadeHeight;
            if (backdropParams.height != backdropHeight) {
                backdropParams.height = backdropHeight;
                navigationBackdrop.setLayoutParams(backdropParams);
                if (backdropHeight == 0) {
                    navigationBackdrop.setBackground(null);
                } else {
                    // Let the photo and dock shadow fade into the same page color behind the handle.
                    GradientDrawable backdrop = new GradientDrawable();
                    backdrop.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
                    backdrop.setColors(new int[]{BG & 0x00ffffff, BG, BG},
                            new float[]{0, (float) fadeHeight / backdropHeight, 1});
                    navigationBackdrop.setBackground(backdrop);
                }
            }
            if(navigationInset!=bars.bottom){
                navigationInset=bars.bottom;
                if(actionBar!=null){
                    FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)actionBar.getLayoutParams();
                    lp.bottomMargin=navigationInset;actionBar.setLayoutParams(lp);
                }
                if(deck!=null&&canvas!=null)fitCard(canvas,displayedImage);
            }
            return insets;
        });
        setContentView(root);
        boolean largeHeader=getResources().getConfiguration().fontScale>1.3f;
        LinearLayout header=new LinearLayout(this);header.setOrientation(largeHeader?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        header.setGravity(largeHeader?Gravity.END:Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams headerLp=new FrameLayout.LayoutParams(-1,headerHeight()-dp(6),Gravity.TOP);
        headerLp.setMargins(dp(16),dp(6),dp(16),0);
        root.addView(header,headerLp);
        counter=label("读取照片中…",16,WHITE,true);counter.setId(R.id.review_progress);
        counter.setSingleLine(true);counter.setEllipsize(android.text.TextUtils.TruncateAt.END);counter.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams progressLp=new LinearLayout.LayoutParams(largeHeader?-1:0,largeHeader?-2:-1,largeHeader?0:1);if(!largeHeader)progressLp.setMarginEnd(dp(12));
        LinearLayout progressGroup=new LinearLayout(this);progressGroup.setOrientation(LinearLayout.VERTICAL);progressGroup.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(progressGroup,progressLp);
        screenTitle=label("",largeHeader?18:20,WHITE,true);
        screenTitle.setSingleLine(true);screenTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        screenTitle.setAccessibilityHeading(true);
        screenTitle.setVisibility(View.GONE);
        progressGroup.addView(screenTitle,new LinearLayout.LayoutParams(-1,-2));
        progressGroup.addView(counter,new LinearLayout.LayoutParams(-1,-2));
        scopeLabel=label("",12,MUTED,false);scopeLabel.setSingleLine(true);scopeLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        progressGroup.addView(scopeLabel,new LinearLayout.LayoutParams(-1,-2));scopeLabel.setVisibility(View.GONE);
        overviewButton=iconButton(R.drawable.ic_grid,"总览",WHITE,Color.TRANSPARENT,48);
        overviewButton.setId(R.id.open_overview);overviewButton.setOnClickListener(v->openOverview());
        overviewButton.setVisibility(View.INVISIBLE);
        ToolCapsule tools=new ToolCapsule(this);
        header.addView(tools,new LinearLayout.LayoutParams(dp(184),dp(44)));
        tools.addView(overviewButton,new LinearLayout.LayoutParams(dp(46),dp(44)));
        favoritesButton=iconButton(R.drawable.ic_favorite,"收藏夹",WHITE,Color.TRANSPARENT,48);
        favoritesButton.setOnClickListener(v -> {if(!canvas.isTransitioning())toggleFavorites();});
        tools.addView(favoritesButton,new LinearLayout.LayoutParams(dp(46),dp(44)));
        FrameLayout trashControl=new FrameLayout(this);tools.addView(trashControl,new LinearLayout.LayoutParams(dp(46),dp(44)));
        trashButton=iconButton(R.drawable.ic_trash,"待回收 0",WHITE,Color.TRANSPARENT,48);trashButton.setOnClickListener(v -> toggleTrash());
        trashControl.addView(trashButton,new FrameLayout.LayoutParams(-1,-1));
        trashCount=label("",10,BG,true);trashCount.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,10);trashCount.setGravity(Gravity.CENTER);trashCount.setMinWidth(dp(15));
        trashCount.setPadding(dp(3),0,dp(3),0);trashCount.setBackground(shape(CORAL,8));
        trashCount.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams countLp=new FrameLayout.LayoutParams(-2,dp(15),Gravity.TOP|Gravity.END);countLp.topMargin=dp(3);countLp.setMarginEnd(dp(2));
        trashControl.addView(trashCount,countLp);
        ImageButton more=iconButton(R.drawable.ic_more,"更多",WHITE,Color.TRANSPARENT,48);more.setOnClickListener(v -> showMenu(more));
        tools.addView(more,new LinearLayout.LayoutParams(dp(46),dp(44)));
        tools.setMode(0);
        deck=new PhotoStage(this);((PhotoStage)deck).setForegroundCard(()->canvas);deck.setClipChildren(true);deck.setClipToPadding(true);
        root.addView(deck,0,new FrameLayout.LayoutParams(-1,-1));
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
                if (favoritesMode) return "right".equals(direction) ? trashCaption() :
                        "left".equals(direction) ? "已收藏" : "up".equals(direction) ? "下一张" : "上一张";
                switch (direction) {
                    case "left": return "收藏";
                    case "down": return previousAvailable ? "上一张" : "第一张";
                    case "right": return trashCaption();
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
            @Override public android.graphics.PointF destination(String direction) { return actionDestination(direction); }
            @Override public void onRelease(String direction,long duration,android.animation.TimeInterpolator easing) { releasePreview(direction,duration,easing); }
            @Override public void onCommit(String direction) { prepareSwipe(direction); }
            @Override public void onSwipe(String direction) { if("left".equals(direction))pulseFavorite();swipe(direction); }
        };
        canvas.setListener(gestures); backCard.setListener(gestures);


        boolean largeText=getResources().getConfiguration().fontScale>1.3f;
        metadata=new LinearLayout(this);metadata.setOrientation(largeText?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        metadata.setGravity(Gravity.CENTER_VERTICAL);
        metadata.setPadding(dp(18),dp(6),dp(18),dp(6));
        metadata.setBackground(shape(SURFACE,28));
        metadata.setOutlineProvider(null);
        metadata.setMinimumHeight(dp(48));
        metadata.setTranslationZ(dp(2));
        metadata.setVisibility(View.INVISIBLE);
        deck.addView(metadata,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        detail=label("",15,WHITE,true);detail.setId(R.id.photo_date);detail.setSingleLine(true);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);detail.setMinHeight(dp(28));
        metadata.addView(detail,new LinearLayout.LayoutParams(largeText?-1:0,-2,largeText?0:1));
        albumDetail=label("",12,MUTED,false);albumDetail.setId(R.id.photo_album);albumDetail.setSingleLine(true);albumDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(!largeText){albumDetail.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);}
        LinearLayout.LayoutParams albumLp=new LinearLayout.LayoutParams(largeText?-1:-2,-2);if(!largeText)albumLp.setMarginStart(dp(12));
        albumDetail.setMinHeight(dp(24));metadata.addView(albumDetail,albumLp);
        metadata.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(b-t!=ob-ot&&metadata.getParent()==deck)fitCard(canvas,displayedImage);});
        updateMediaAccess();
        actionBar=new FrameLayout(this);actionBar.setClipChildren(false);actionBar.setClipToPadding(false);
        boolean landscape=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int dockWidth=dp(landscape?312:ActionDock.MAX_WIDTH_DP);
        int dockHeight=actionHeight()+dp(2*ActionDock.PADDING_DP);
        int dockGravity=landscape?Gravity.CENTER_VERTICAL|Gravity.END:Gravity.CENTER;
        View dockSurface=new View(this);
        nativeDockSurface=dockSurface;
        dockSurface.setBackground(shape(getColor(R.color.dock_surface),100));
        dockSurface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams surfaceParams=new FrameLayout.LayoutParams(dockWidth,dockHeight,dockGravity);
        if(landscape)surfaceParams.setMarginEnd(dp(20));
        actionBar.addView(dockSurface,surfaceParams);
        for(int key=0;key<5;key++){
            actions=new ActionDock(this);actionButtons.clear();populateActions(key);
            if(key==0)actions.useNavigationStyle(dockSurface);
            actionRows.put(key,new ActionRow(actions,new ArrayList<>(actionButtons)));
            FrameLayout.LayoutParams row=new FrameLayout.LayoutParams(dockWidth,dockHeight,dockGravity);
            if(landscape)row.setMarginEnd(dp(20));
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
                flutterWidth, dockHeight + dp(29),
                Gravity.BOTTOM | (landscape ? Gravity.END : Gravity.CENTER_HORIZONTAL));
        flutterDock.setTranslationY(dp(13));
        actionBar.addView(flutterDock, flutterParams);
        FrameLayout.LayoutParams actionBarParams=new FrameLayout.LayoutParams(-1,dockHeight+dp(16),Gravity.BOTTOM);
        actionBarParams.bottomMargin=navigationInset;
        root.addView(actionBar,actionBarParams);renderActions();
        if(landscape){
            deck.removeView(metadata);
            metadata.setOrientation(LinearLayout.VERTICAL);metadata.setGravity(Gravity.START);metadata.setPadding(dp(18),dp(12),dp(18),dp(12));
            detail.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));albumDetail.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
            albumDetail.setMaxWidth(dp(288));albumDetail.setGravity(Gravity.START);albumDetail.setSingleLine(false);albumDetail.setMaxLines(2);
            FrameLayout.LayoutParams caption=new FrameLayout.LayoutParams(dp(312),-2,Gravity.CENTER_VERTICAL|Gravity.END);caption.setMarginEnd(dp(20));root.addView(metadata,caption);
        }
        root.addView(navigationBackdrop, backdropParams);
    }

    private ImageButton iconButton(int icon, String caption, int tint, int background, int size) {
        HeaderIconButton button = new HeaderIconButton(this);
        button.setIcon(icon);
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
        if (busy || canvas.isTransitioning() || pendingTrashIds.length != 0) return;
        PhotoMenu.show(this, anchor, MediaStore.canManageMedia(this), action -> {
            if (action == 4) AppearanceDialog.show(this);
            else if(action==6){if(hasAccess())AlbumDialog.show(this,photos,reviewAlbumId,this::selectAlbum);else requestAccess();}
            else if(action==5){if(hasAccess())DateRangeDialog.show(this,(start,end)->{setAlbumScope(null);scan(new ReviewSelection(start,end));});else requestAccess();}
            else if (action == 3) requestMediaAccess();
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

    private int headerHeight() {
        float scale = getResources().getConfiguration().fontScale;
        return dp(scale > 1.3f ? 152 : scale > 1.15f ? 64 : 56);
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
        boolean compact=text.equals("上一张")||text.equals("下一张")||text.equals("回收")||text.equals("收藏");
        String direction=text.equals("上一张")?"down":text.equals("下一张")?"up":text.equals("回收")?"right":text.equals("收藏")?"left":"";
        PhotoActionButton button=new PhotoActionButton(this,icon,text,direction,compact);
        button.setOnClickListener(v -> {if(button.isEnabled()&&actionButtons.contains(button)&&!busy&&!canvas.isTransitioning()&&pendingTrashIds.length==0)run.run();});
        actionButtons.add(button);
        float weight=compact?1f:(text.equals("取消收藏")||text.contains("回收")||text.equals("选择照片")?1.8f:1f);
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
        if (activeActionKey == 0 && flutterDock != null) {
            int mask = 0;
            for (int i = 0; i < actionButtons.size(); i++) {
                if (actionButtons.get(i).isEnabled()) mask |= 1 << i;
            }
            flutterDock.setEnabledActions(mask);
        }
    }

    private boolean runFlutterDockAction(int index) {
        if (activeActionKey != 0 || busy || canvas.isTransitioning() || pendingTrashIds.length != 0
                || index >= actionButtons.size()) return false;
        PhotoActionButton button = actionButtons.get(index);
        if (!button.isEnabled()) return false;
        flutterDock.selectAction(index);
        return button.performClick();
    }

    private void updateDockSurface() {
        if (flutterDock == null || isDestroyed()) return;
        boolean review = activeActionKey == 0;
        if (!review) flutterDock.previewAction(-1, 0);
        boolean useFlutter = review && flutterDock.isReady();
        flutterDock.setVisibility(review ? View.VISIBLE : View.INVISIBLE);
        flutterDock.setAlpha(useFlutter ? 1 : 0);
        flutterDock.setImportantForAccessibility(useFlutter ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        nativeDockSurface.setVisibility(useFlutter ? View.INVISIBLE : View.VISIBLE);
        if (useFlutter) {
            ActionDock nativeReview = actionRows.get(0).dock;
            nativeReview.animate().setListener(null).cancel();
            nativeReview.setVisibility(View.INVISIBLE);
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
        if(metadata!=null) {
            metadata.animate().cancel();
            float alpha=1-Math.min(1,progress*4);
            if(progress==0&&!canvas.isDragging()&&metadata.getAlpha()<.999f&&android.animation.ValueAnimator.areAnimatorsEnabled())metadata.animate().alpha(1).setDuration(140).start();
            else metadata.setAlpha(alpha);
        }
    }

    private void selectActionRow(int key){
        if(activeActionKey==key)return;
        ActionRow previous=actionRows.get(activeActionKey);ActionDock outgoing=previous==null?null:previous.dock;ActionRow target=actionRows.get(key);activeActionKey=key;
        actions=target.dock;actionButtons.clear();actionButtons.addAll(target.buttons);
        for(PhotoActionButton button:actionButtons)updateActionEnabled(button);
        for(ActionRow row:actionRows.values())if(row.dock!=actions&&row.dock!=outgoing){row.dock.animate().setListener(null).cancel();row.dock.setVisibility(View.INVISIBLE);}
        actions.animate().setListener(null).cancel();boolean visible=actions.getVisibility()==View.VISIBLE;
        actions.setVisibility(View.VISIBLE);actions.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if(outgoing==null||!android.animation.ValueAnimator.areAnimatorsEnabled()){
            if(outgoing!=null){outgoing.animate().setListener(null).cancel();outgoing.setVisibility(View.INVISIBLE);}
            actions.setAlpha(1);actions.setTranslationY(0);return;
        }
        for(PhotoActionButton button:previous.buttons)button.setEnabled(false);
        outgoing.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);outgoing.feedback("",0);
        outgoing.animate().setListener(null).cancel();outgoing.animate().alpha(0).setDuration(100).setInterpolator(new android.view.animation.AccelerateInterpolator()).setListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator animation){if(actions!=outgoing)outgoing.setVisibility(View.INVISIBLE);}}).start();
        if(!visible)actions.setAlpha(0);
        actions.animate().alpha(1).setDuration(160).setInterpolator(new android.view.animation.PathInterpolator(.2f,0,0,1)).start();
    }

    private void renderActions() {
        if (actions == null) return;
        int mode = trashMode ? 2 : favoritesMode ? 1 : 0;
        ((View)actions.getParent()).setVisibility(mode!=0&&currentPhoto()==null?View.GONE:View.VISIBLE);
        boolean large = trashMode && queuedPhotos().size() > 1000;
        if (actionMode == mode && actionBatchLarge == large) {
            for (PhotoActionButton button : actionButtons) updateActionEnabled(button);
            return;
        }
        actionMode=mode;actionBatchLarge=large;selectActionRow(mode==2&&large?3:mode);
        for(PhotoActionButton button:actionButtons)updateActionEnabled(button);
        updateDockSurface();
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
        emptyMessage.setVisibility(View.VISIBLE);
        emptyMessage.setText("正在读取照片…");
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
        int insetTop=headerHeight()+dp(portrait?8:4),insetBottom=navigationInset+(portrait?actionHeight()+dp(30):dp(12));
        int contentHeight=Math.max(1,deck.getHeight()-insetTop-insetBottom);
        int availableWidth = Math.max(1,deck.getWidth()-dp(portrait?32:368)), availableHeight = Math.max(1,contentHeight-metaHeight-dp(24));
        int width = availableWidth, height = availableHeight;
        if (bitmap != null) {
            float factor = Math.min(availableWidth / (float) bitmap.getWidth(), availableHeight / (float) bitmap.getHeight());
            width = Math.round(bitmap.getWidth() * factor); height = Math.round(bitmap.getHeight() * factor);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
        int slack=Math.max(0,contentHeight-height-metaHeight-(captionInDeck?dp(8):0));
        int top=insetTop+Math.max(dp(4),portrait?(int)(slack*.30f):slack/2);
        int gravity=Gravity.TOP|(portrait?Gravity.CENTER_HORIZONTAL:Gravity.START),start=portrait?0:dp(16)+(availableWidth-width)/2;
        if (lp.width != width || lp.height != height || lp.topMargin!=top || lp.getMarginStart()!=start || lp.gravity!=gravity) {
            lp.width = width; lp.height = height; lp.gravity = gravity;lp.topMargin=top;lp.setMarginStart(start);card.setLayoutParams(lp);
        }
        if(card==canvas)positionMetadata(width,top+height+dp(8));
    }

    private void positionMetadata(int width,int top) {
        if(metadata==null||metadata.getParent()!=deck)return;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)metadata.getLayoutParams();
        int targetWidth=Math.min(Math.max(width,dp(304)),Math.max(1,deck.getWidth()-dp(32)));
        boolean stacked=getResources().getConfiguration().fontScale>1.3f
                || detail.getPaint().measureText(detail.getText().toString())
                + albumDetail.getPaint().measureText(albumDetail.getText().toString())
                + metadata.getPaddingLeft() + metadata.getPaddingRight() + dp(12) > targetWidth;
        int orientation=stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL;
        if(metadata.getOrientation()!=orientation){metadata.setOrientation(orientation);detail.setLayoutParams(new LinearLayout.LayoutParams(stacked?-1:0,-2,stacked?0:1));LinearLayout.LayoutParams album=new LinearLayout.LayoutParams(stacked?-1:-2,-2);if(!stacked)album.setMarginStart(dp(12));albumDetail.setLayoutParams(album);}
        albumDetail.setGravity(Gravity.CENTER_VERTICAL|(stacked?Gravity.START:Gravity.END));
        albumDetail.setSingleLine(!stacked);
        albumDetail.setMaxLines(stacked?2:1);
        albumDetail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(lp.width!=targetWidth||lp.topMargin!=top){lp.width=targetWidth;lp.topMargin=top;metadata.setLayoutParams(lp);}
    }

    private android.graphics.RectF photoViewport() {
        int[] stage=new int[2],frame=new int[2];deck.getLocationOnScreen(stage);root.getLocationOnScreen(frame);
        return new android.graphics.RectF(frame[0]+root.getPaddingLeft()-stage[0],frame[1]+root.getPaddingTop()-stage[1],
                frame[0]+root.getWidth()-root.getPaddingRight()-stage[0],frame[1]+root.getHeight()-root.getPaddingBottom()-stage[1]);
    }

    private android.graphics.PointF actionDestination(String direction) {
        // Horizontal decisions continue in the gesture direction, with no detour into the toolbar.
        return null;
    }

    private void pulseFavorite(){
        ((HeaderIconButton)favoritesButton).pulse();
    }

    private boolean bindPreview(String direction) {
        Photo target="down".equals(direction)?previousPreview:nextPreview;
        Bitmap bitmap=target==null?null:thumbnails.get(target.id);
        if(bitmap==null){backCard.setVisibility(View.INVISIBLE);return false;}
        if(!(backImage.getDrawable() instanceof BitmapDrawable)||((BitmapDrawable)backImage.getDrawable()).getBitmap()!=bitmap)backImage.setImageBitmap(bitmap);
        backImage.setVisibility(View.VISIBLE);fitCard(backCard,bitmap);return true;
    }

    private float previewOrigin(String direction) {
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)backCard.getLayoutParams();
        float currentCenter=canvas.getTop()+canvas.getHeight()/2f;
        float previewCenter=lp.topMargin+lp.height/2f;
        float separation=(canvas.getHeight()+lp.height)/2f+dp(24);
        return currentCenter-previewCenter+("down".equals(direction)?-separation:separation);
    }

    private void updateBackdrop(String direction,float progress) {
        if(backdropDeferred)return;
        String previousDirection=dragDirection;float previousProgress=dragProgress;
        dragDirection=direction;dragProgress=progress;
        boolean browsing="up".equals(direction)||"down".equals(direction);
        boolean wasBrowsing="up".equals(previousDirection)||"down".equals(previousDirection);
        if(!browsing||progress==0){
            if(previousProgress>0&&wasBrowsing&&backCard.getVisibility()==View.VISIBLE){
                backCard.animate().cancel();backCard.animate().translationY(previewOrigin(previousDirection)).alpha(0)
                        .setDuration(210).setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f)).start();
            }else if(previousProgress==0){backCard.setVisibility(View.INVISIBLE);}
            return;
        }
        if(!bindPreview(direction))return;
        backCard.animate().cancel();backCard.animate().setStartDelay(0);backCard.setVisibility(View.VISIBLE);
        setPreviewScale(.94f + .04f * progress);
        backCard.setRotation(0);backCard.setTranslationX(0);backCard.setAlpha(Math.min(1,progress*2.5f));
        backCard.setTranslationY(previewOrigin(direction)+canvas.getTranslationY());
    }

    private void releasePreview(String direction,long duration,android.animation.TimeInterpolator easing) {
        boolean browsing="up".equals(direction)||"down".equals(direction);
        updateActionFeedback(direction,1);
        boolean ready=bindPreview(direction);backdropDeferred=true;
        if(!ready)return;
        backCard.animate().cancel();backCard.setVisibility(View.VISIBLE);backCard.setRotation(0);
        if(browsing){
            backCard.setTranslationY(previewOrigin(direction)+canvas.getTranslationY());
            backCard.setTranslationX(0);setPreviewScale(.94f + .04f * dragProgress);backCard.setAlpha(Math.min(1,dragProgress*2.5f));
        }else{
            backCard.setTranslationX(0);backCard.setTranslationY(dp(14));setPreviewScale(.93f);backCard.setAlpha(0);
        }
        if(duration==0||!android.animation.ValueAnimator.areAnimatorsEnabled()){
            backCard.setTranslationX(0);backCard.setTranslationY(0);backCard.setScaleX(1);backCard.setScaleY(1);backCard.setAlpha(1);return;
        }
        long delay=browsing?0:Math.min(40,duration/5);
        backCard.springArrivalScale();
        backCard.animate().translationX(0).translationY(0).alpha(1).setStartDelay(delay)
                .setDuration(duration-delay).setInterpolator(browsing?easing:new android.view.animation.PathInterpolator(.2f,.86f,.3f,1)).withEndAction(null).start();
    }

    private void setPreviewScale(float scale) {
        backCard.setScaleX(scale);
        backCard.setScaleY(scale);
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
        positionMetadata(promoted.width,promoted.topMargin+promoted.height+dp(8));
        backdropDeferred = false; dragProgress = 0; dragDirection = "up";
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
        scopeLabel.setText(reviewAlbumName);scopeLabel.setVisibility(!favoritesMode&&!trashMode&&reviewAlbumName!=null?View.VISIBLE:View.GONE);
        favoritesButton.setContentDescription(favoritesMode ? "返回整理" : "收藏夹");
        favoritesButton.setTooltipText(favoritesMode ? "返回整理" : "收藏夹");
        ((HeaderIconButton)favoritesButton).setIcon(favoritesMode ? R.drawable.ic_back : R.drawable.ic_favorite);
        trashButton.setContentDescription(trashMode ? "返回整理" : "待回收 " + queuedPhotos().size());
        trashButton.setTooltipText(trashMode ? "返回整理" : "待回收");
        ((HeaderIconButton)trashButton).setIcon(trashMode ? R.drawable.ic_back : R.drawable.ic_trash);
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
        counter.setText(trashMode ? queuedCount + " 张照片" :
                favoritesMode ? favoritePhotos().size() + " 张照片" : done + " / " + scopeTotal);
        imageGeneration++;
        if (photo == null) {
            displayedImage = null; image.setImageDrawable(null); canvas.setVisibility(View.INVISIBLE);backCard.setVisibility(View.INVISIBLE);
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
            if(!entering){if(!pageChanging){displayedImage=null;image.setImageDrawable(null);}canvas.setVisibility(View.INVISIBLE);}
            images.execute(() -> {
            Bitmap result = thumbnail(photo);
            runOnUiThread(() -> {
                if (isDestroyed() || generation != imageGeneration) return;
                displayPhoto(result, entering, generation);
            });
            });
        }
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
                case "right": requestTrash(); break;
                default: nextFavorite(); break;
            }
        } else {
            switch (direction) {
                case "down": previous(); break;
                case "left": updateCurrent(2); break;
                case "right": requestTrash(); break;
                default: updateCurrent(1); break;
            }
        }
    }

    private void previous() {
        int previous=previousReview();
        if(previous>=0){reviewHistory.backTo(photos.get(previous).id);current=previous;render();return;}
        Toast.makeText(this, "已经是这一轮的第一张", Toast.LENGTH_SHORT).show();
        render();
    }

    private void beginPageChange(){
        if(pageGhost!=null&&!photoAvailable){stopPageMotion();pageChanging=true;metadata.setAlpha(0);return;}
        cancelPageChange();pageChanging=true;
        if(displayedImage!=null&&canvas.getVisibility()==View.VISIBLE){
            pageGhost=new RoundedFrame(this,ContinuousCorner.PHOTO_RADIUS_DP);ImageView held=new ImageView(this);held.setScaleType(ImageView.ScaleType.FIT_CENTER);held.setImageBitmap(displayedImage);
            pageGhost.addView(held,new FrameLayout.LayoutParams(-1,-1));pageGhost.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(canvas.getWidth(),canvas.getHeight(),Gravity.TOP|Gravity.START);lp.setMarginStart(deck.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL?deck.getWidth()-canvas.getRight():canvas.getLeft());lp.topMargin=canvas.getTop();
            pageGhost.setTranslationX(canvas.getTranslationX());pageGhost.setTranslationY(canvas.getTranslationY());pageGhost.setScaleX(canvas.getScaleX());pageGhost.setScaleY(canvas.getScaleY());pageGhost.setRotation(canvas.getRotation());pageGhost.setTranslationZ(dp(1.5f));deck.addView(pageGhost,lp);
        }
        canvas.revealInPlace();metadata.animate().cancel();metadata.setAlpha(0);
    }

    private void finishPageChange(){
        if(!pageChanging)return;
        stopPageMotion();
        if(!android.animation.ValueAnimator.areAnimatorsEnabled()){cancelPageChange();return;}
        float ghostAlpha=pageGhost==null?0:pageGhost.getAlpha();
        pageMotion=android.animation.ValueAnimator.ofFloat(0,1);pageMotion.setDuration(200);pageMotion.setInterpolator(new android.view.animation.PathInterpolator(.2f,0,0,1));
        pageMotion.addUpdateListener(a->{float value=(float)a.getAnimatedValue();if(pageGhost!=null)pageGhost.setAlpha(ghostAlpha*(1-value));canvas.setAlpha(value);canvas.setTranslationY(dp(6)*(1-value));metadata.setAlpha(value);emptyMessage.setAlpha(value);});
        pageMotion.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator animation){if(animation==pageMotion)cancelPageChange();}});pageMotion.start();
    }

    private void cancelPageChange(){
        stopPageMotion();
        if(pageGhost!=null){deck.removeView(pageGhost);pageGhost=null;}
        pageChanging=false;
        if(canvas!=null){canvas.setAlpha(1);canvas.setTranslationY(0);metadata.setAlpha(1);emptyMessage.setAlpha(1);for(PhotoActionButton button:actionButtons)updateActionEnabled(button);}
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
            actions.select(button);
            if (activeActionKey == 0 && flutterDock != null) {
                flutterDock.selectAction(actionButtons.indexOf(button));
            }
            button.confirm();
        }
        prefetch("down".equals(direction) ? previousPreview : nextPreview, imageGeneration);
        Photo photo = currentPhoto();
        if (busy || photo == null) return;
        int status;
        if ("right".equals(direction) && !trashMode && !mediaManagementAllowed) status = SwipeDecision.queueStatus(photo.status);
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
        if (!decision.saved) {
            canvas.revealInPlace(); updateActionFeedback("",0);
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
