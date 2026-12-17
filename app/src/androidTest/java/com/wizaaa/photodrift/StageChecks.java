package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentValues;
import android.content.Intent;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Real blank-space input on extreme aspect ratios; grouped tools and rendered theme materials. */
final class StageChecks {
    private final Instrumentation test;
    private MainActivity activity;
    private final List<Uri> fixtures=new ArrayList<>();
    private int checks;
    private StageChecks(Instrumentation test){this.test=test;}
    static void run(Instrumentation test){new StageChecks(test).run();}

    private void run(){
        Bundle result=new Bundle();int code=Activity.RESULT_CANCELED;
        try{
            palette();
            long wide=create("wide",2000,240,0xFF257F6C),tall=create("tall",240,2000,0xFF8554B4),last=create("next",600,900,0xFFD49748);
            activity=(MainActivity)test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(()->!bool("busy")&&((List<?>)get("photos")).size()>=3,"library loaded");
            test.runOnMainSync(()->{try{
                @SuppressWarnings("unchecked") List<Photo> photos=(List<Photo>)get("photos");List<Photo> selected=new ArrayList<>();
                for(long id:new long[]{wide,tall,last})for(Photo photo:photos)if(photo.id==id)selected.add(photo);
                if(selected.size()!=3)throw new IllegalStateException("fixtures were not scanned");photos.clear();photos.addAll(selected);
                field("reviewAlbumId").set(activity,null);
                field("current").setInt(activity,0);field("favoritesMode").setBoolean(activity,false);field("trashMode").setBoolean(activity,false);render();
            }catch(Exception error){throw new RuntimeException(error);}});ready(wide);
            Instrumentation.ActivityMonitor details=test.addMonitor(PhotoViewerActivity.class.getName(),null,false);
            checkImmersion(wide, details);
            checkFilmstrip(wide, details);
            checkFlip(wide, details);
            float[] point=blank(true);tap(point[0],point[1]);
            require(details.getHits()==0&&current().id==wide,"tapping blank space does not open details");
            drag(point[0],point[1],0,-dp(180));ready(tall);
            require(current().id==tall,"blank below an ultra-wide photo goes to next");
            point=blank(false);dragPreviousFromTop(point[0],point[1]);ready(wide);
            require(current().id==wide,"blank beside an ultra-tall photo goes to previous");
            int before=current().status;point=blank(true);
            previewHorizontal(point[0], point[1], 1);ready(wide);
            previewHorizontal(point[0], point[1], -1);ready(wide);
            require(current().status==before,"cancelling a horizontal blank-space drag leaves the photo unchanged");
            long start=SystemClock.uptimeMillis();pointer(start,MotionEvent.ACTION_DOWN,point[0],point[1]);
            pointer(start,MotionEvent.ACTION_MOVE,point[0]+dp(8),point[1]-dp(140));SystemClock.sleep(80);
            pointer(start,MotionEvent.ACTION_MOVE,point[0],point[1]);SystemClock.sleep(40);
            SwipeCard card=(SwipeCard)get("canvas");float[] pose={0};test.runOnMainSync(()->pose[0]=Math.abs(card.getTranslationX())+Math.abs(card.getTranslationY()));
            require(pose[0]<1,"blank-space drag follows back to center without jumping");
            pointer(start,MotionEvent.ACTION_UP,point[0],point[1]);ready(wide);
            require(current().id==wide&&details.getHits()==0,"out-and-back neither advances nor opens details");
            point=blank(false);drag(point[0],point[1],0,dp(180));ready(wide);
            require(current().id==wide,"first-photo boundary still rebounds from blank space");
            point=blank(true);drag(point[0],point[1],0,-dp(180));ready(tall);
            point=blank(true);drag(point[0],point[1],0,-dp(180));ready(last);
            require(current().id==last,"consecutive blank gestures follow the promoted foreground card");
            Rect photo=bounds((View)get("canvas"));tap(photo.centerX(),photo.centerY());
            Activity viewer=test.waitForMonitorWithTimeout(details,5000);
            require(viewer!=null,"photo tap still opens details");test.removeMonitor(details);
            test.runOnMainSync(viewer::finish);ready(last);
            Photo widePhoto = ((List<Photo>)get("photos")).get(0);
            Photo tallPhoto = ((List<Photo>)get("photos")).get(1);
            test.runOnMainSync(() -> {
                try {
                    for (Photo item : (List<Photo>) get("photos")) item.pending = true;
                    field("current").setInt(activity, 0);
                    render();
                } catch (Exception error) { throw new RuntimeException(error); }
            });
            ready(wide);
            point=blank(true);drag(point[0],point[1],-dp(180),0);ready(tall);
            require(widePhoto.status==2,"left swipe from blank space favorites the photo and advances");
            Rect stage=bounds((View)get("deck")), tallBounds=bounds((View)get("canvas"));
            drag((stage.left+tallBounds.left)/2f,stage.centerY(),dp(180),0);ready(last);
            require(SwipeDecision.queued(tallPhoto.status),"right swipe from blank space queues the photo and advances");
            test.runOnMainSync(()->{try{field("favoritesMode").setBoolean(activity,true);((List<Photo>)get("photos")).get(0).status=2;render();}catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(400);
            View overview=(View)get("overviewButton"),back=(View)get("backButton");ViewGroup tools=(ViewGroup)overview.getParent();
            require(tools==back.getParent()&&tools.getBackground() instanceof FloatingSurface,"overview shares the same capsule and parent as other tools");
            Rect group=bounds(tools);
            for(int i=0;i<tools.getChildCount();i++){View child=tools.getChildAt(i);if(child.getVisibility()==View.VISIBLE)require(group.contains(bounds(child))&&child.getWidth()>=dp(48),"both leading tools stay inside the capsule with full touch targets");}
            Instrumentation.ActivityMonitor overviewMonitor=test.addMonitor(OverviewActivity.class.getName(),null,false);
            Rect button=bounds(overview);tap(button.centerX(),button.centerY());Activity opened=test.waitForMonitorWithTimeout(overviewMonitor,5000);
            require(opened!=null,"overview button keeps its click behavior instead of starting a stage gesture");test.removeMonitor(overviewMonitor);test.runOnMainSync(opened::finish);
            result.putString("stream",checks+" stage/material checks passed; extreme aspect ratios; real blank gestures; grouped tools; theme fills="+(AppAppearance.themeCount()*2)+"\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{
            if(activity!=null){try{PhotoDatabase db=(PhotoDatabase)get("database");((ExecutorService)get("worker")).submit(()->{for(Uri uri:fixtures)db.getWritableDatabase().delete("photos","media_id=?",new String[]{uri.getLastPathSegment()});}).get(5,TimeUnit.SECONDS);}catch(Exception ignored){}test.runOnMainSync(activity::finish);}
            for(Uri uri:fixtures)test.getTargetContext().getContentResolver().delete(uri,null,null);
        }
        test.finish(code,result);
    }

    private void palette(){
        Context base=test.getTargetContext();int oldMode=AppAppearance.preferences(base).getInt("mode",0),oldAccent=AppAppearance.preferences(base).getInt("accent",0);HashSet<Integer> fills=new HashSet<>();
        try{for(int mode=1;mode<=2;mode++)for(int accent=0;accent<AppAppearance.themeCount();accent++){
            AppAppearance.save(base,mode,accent);Context context=AppAppearance.wrap(base);Bitmap bitmap=Bitmap.createBitmap(160,80,Bitmap.Config.ARGB_8888);
            FloatingSurface surface=new FloatingSurface(context,24);surface.setBounds(0,0,160,80);surface.draw(new Canvas(bitmap));int color=bitmap.getPixel(80,40);
            int max=Math.max(Color.red(color),Math.max(Color.green(color),Color.blue(color))),min=Math.min(Color.red(color),Math.min(Color.green(color),Color.blue(color)));
            boolean monochrome=AppAppearance.themeName(accent).equals("纯黑")||AppAppearance.themeName(accent).equals("纯白");
            require((monochrome?(color==Color.BLACK||color==Color.WHITE):max-min>=30&&fills.add(color))&&bitmap.getPixel(60,40)==bitmap.getPixel(100,40),"each theme paints a solid colored or pure monochrome capsule");
            require(contrast(color,AppAppearance.onSurface(context))>=4.5&&contrast(context.getColor(R.color.canvas),AppAppearance.accent(context))>=4.5,"capsule labels and canvas actions retain 4.5:1 contrast");bitmap.recycle();
        }}finally{AppAppearance.save(base,oldMode,oldAccent);}
    }
    private static double contrast(int a,int b){double x=Color.luminance(a),y=Color.luminance(b);return(Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
    private long create(String label,int width,int height,int color)throws Exception{
        ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,"photodrift-stage-"+label+".jpg");values.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/PhotoDrift-QA");
        Uri uri=test.getTargetContext().getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);fixtures.add(uri);Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);bitmap.eraseColor(color);
        try(OutputStream out=test.getTargetContext().getContentResolver().openOutputStream(uri)){bitmap.compress(Bitmap.CompressFormat.JPEG,90,out);}bitmap.recycle();return android.content.ContentUris.parseId(uri);
    }
    private float[] blank(boolean below)throws Exception{
        Rect stage=bounds((View)get("deck")),card=bounds((View)get("canvas")),metadata=bounds((View)get("metadata"));
        int safeBottom = stage.bottom - (int)get("navigationInset");
        int bottom=Math.max(card.bottom,metadata.bottom);
        if(below&&safeBottom-bottom>dp(16))return new float[]{stage.centerX(),(bottom+safeBottom)/2f};
        return new float[]{stage.left+dp(4),stage.centerY()};
    }
    private Rect bounds(View view){Rect rect=new Rect();test.runOnMainSync(()->view.getGlobalVisibleRect(rect));return rect;}

    private void checkFlip(long id, Instrumentation.ActivityMonitor details) throws Exception {
        View card = (View) get("canvas");
        PhotoFlip flip = (PhotoFlip) get("flip");
        Rect photo = bounds(card);
        boolean pending = current().pending;
        for (boolean turnOver : new boolean[]{true, false}) {
            for (int i = 0; i < 2; i++) {
                long start = SystemClock.uptimeMillis();
                pointer(start, MotionEvent.ACTION_DOWN, photo.centerX(), photo.centerY());
                SystemClock.sleep(35);
                pointer(start, MotionEvent.ACTION_UP, photo.centerX(), photo.centerY());
                SystemClock.sleep(65);
            }
            await(() -> flip.active() == turnOver && card.getTransitionAlpha() == (turnOver ? 0 : 1),
                    "double tap changes photo face");
            if (turnOver) test.runOnMainSync(() -> {
                require(flip.getOutlineProvider() == null && flip.getChildAt(0).getZ() == 0,
                        "flip container and paper must not project a system shadow");
                for (View face : new View[]{card, flip.getChildAt(0)}) {
                    android.graphics.Outline outline = new android.graphics.Outline();
                    face.getOutlineProvider().getOutline(face, outline);
                    require(!outline.isEmpty() && outline.getAlpha() == 0 && face.getClipToOutline(),
                            "both faces keep their rounded clips without a moving shadow");
                }
            });
            SystemClock.sleep(500);
        }
        require(details.getHits() == 0 && current().id == id && current().pending == pending,
                "flipping a photo must not open the viewer or change its status");
    }

    private void checkFilmstrip(long id, Instrumentation.ActivityMonitor details) throws Exception {
        View card = (View) get("canvas");
        Filmstrip strip = (Filmstrip) get("filmstrip");
        Rect bounds = bounds(card);
        int x = bounds.centerX(), y = bounds.centerY(), span = Math.round(bounds.width() * .7f);
        boolean pending = current().pending;
        pinchAt(x, y, span, span * .50f);
        await(strip::active, "pinching the photo opens the filmstrip");
        SystemClock.sleep(300);
        Rect frame = bounds(strip);
        // Keep the original photo as the anchor when opening the wall, then
        // expand from the first cell to the strip using a second pinch.
        int wideSpan = Math.round(frame.width() * .66f);
        pinchAt(frame.centerX(), frame.centerY(), wideSpan, wideSpan * .45f);
        SystemClock.sleep(300);
        Field wall = Filmstrip.class.getDeclaredField("wall");
        wall.setAccessible(true);
        require(strip.active() && wall.getFloat(strip) == 1, "a second pinch opens the photo wall");
        FilmGrid grid = new FilmGrid(3, frame.width(), frame.height(), strip.getResources().getDisplayMetrics().density);
        float f = Math.min(grid.side * .65f, wideSpan * .3f);
        pinchAt(frame.left + grid.x(0), frame.top + grid.y(0, 0), f, f * 2);
        SystemClock.sleep(300);
        require(strip.active() && wall.getFloat(strip) == 0, "expanding one level returns to the strip");
        tap(frame.centerX(), frame.centerY());
        await(() -> !strip.active() && card.getTransitionAlpha() == 1, "filmstrip returns to the photo");
        require(current().id == id && current().pending == pending && details.getHits() == 0,
                "pinch and selection leave review status untouched");
    }

    private void pinchAt(float x, float y, float from, float to) {
        long start = SystemClock.uptimeMillis();
        pointer(start, MotionEvent.ACTION_DOWN, x - from / 2, y);
        pair(start, MotionEvent.ACTION_POINTER_DOWN, x, y, from);
        for (int i = 1; i <= 8; i++) {
            SystemClock.sleep(16);
            pair(start, MotionEvent.ACTION_MOVE, x, y, from + (to - from) * i / 8);
        }
        pair(start, MotionEvent.ACTION_POINTER_UP, x, y, to);
        pointer(start, MotionEvent.ACTION_UP, x - to / 2, y);
    }

    private void pair(long start, int action, float x, float y, float span) {
        MotionEvent.PointerProperties[] ids = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] points = new MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            ids[i] = new MotionEvent.PointerProperties();
            ids[i].id = i;
            ids[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            points[i] = new MotionEvent.PointerCoords();
            points[i].x = x + (i - .5f) * span;
            points[i].y = y;
            points[i].pressure = points[i].size = 1;
        }
        if (action != MotionEvent.ACTION_MOVE) action |= 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        MotionEvent event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, 2, ids, points,
                0, 0, 1, 1, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0);
        test.sendPointerSync(event);
        event.recycle();
    }

    private void checkImmersion(long id, Instrumentation.ActivityMonitor details) throws Exception {
        View card = (View) get("canvas"), caption = (View) get("metadata");
        Rect rect = bounds(card);
        int x = rect.centerX(), y = rect.centerY(), before = current().status;
        for (int exit : new int[]{MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL}) {
            long start = SystemClock.uptimeMillis();
            pointer(start, MotionEvent.ACTION_DOWN, x, y);
            SystemClock.sleep(android.view.ViewConfiguration.getLongPressTimeout());
            await(() -> caption.getTransitionAlpha() == 0 && card.getScaleX() > 1, "immersive photo");
            pointer(start, MotionEvent.ACTION_MOVE, x + dp(135), y);
            pointer(start, exit, x + dp(135), y);
            await(() -> caption.getTransitionAlpha() == 1 && card.getScaleX() == 1, "restored caption");
            require(details.getHits() == 0 && current().id == id && current().status == before
                    && !bool("busy") && !((SwipeCard) card).isTransitioning(), "long press must not act on the photo");
        }
    }

    private void dragPreviousFromTop(float x, float y) throws Exception {
        View front = (View) get("canvas"), preview = (View) get("backCard");
        long start = SystemClock.uptimeMillis();
        pointer(start, MotionEvent.ACTION_DOWN, x, y);
        pointer(start, MotionEvent.ACTION_MOVE, x, y + dp(48));
        test.waitForIdleSync();
        float[] near = {0};
        test.runOnMainSync(() -> near[0] = preview.getTranslationY());
        pointer(start, MotionEvent.ACTION_MOVE, x, y + dp(180));
        test.runOnMainSync(() -> {
            if (near[0] >= 0 || preview.getTranslationY() <= near[0] || preview.getZ() <= front.getZ()) {
                throw new AssertionError("previous photo must descend from above the current photo");
            }
        });
        checks++;
        pointer(start, MotionEvent.ACTION_UP, x, y + dp(180));
    }

    private void previewHorizontal(float x, float y, int sign) throws Exception {
        long start = SystemClock.uptimeMillis();
        pointer(start, MotionEvent.ACTION_DOWN, x, y);
        pointer(start, MotionEvent.ACTION_MOVE, x + sign * dp(48), y);
        boolean[] tracked = {false};
        test.runOnMainSync(() -> {
            try {
                View card = (View) get("canvas");
                tracked[0] = card.getTranslationX() * sign >= dp(47) && (Float)get("dragProgress") > 0
                        && (sign > 0 ? "right" : "left").equals(get("dragDirection"));
            } catch (Exception error) { throw new RuntimeException(error); }
        });
        pointer(start, MotionEvent.ACTION_CANCEL, x + sign * dp(48), y);
        require(tracked[0], "horizontal blank-space drag moves the card and sets action feedback");
    }

    private void drag(float x,float y,float dx,float dy){long start=SystemClock.uptimeMillis();pointer(start,MotionEvent.ACTION_DOWN,x,y);for(int i=1;i<=12;i++){SystemClock.sleep(20);pointer(start,MotionEvent.ACTION_MOVE,x+dx*i/12,y+dy*i/12);}pointer(start,MotionEvent.ACTION_UP,x+dx,y+dy);SystemClock.sleep(450);}
    private void tap(float x,float y){long start=SystemClock.uptimeMillis();pointer(start,MotionEvent.ACTION_DOWN,x,y);SystemClock.sleep(30);pointer(start,MotionEvent.ACTION_UP,x,y);SystemClock.sleep(400);}
    private void pointer(long start,int action,float x,float y){MotionEvent event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x,y,0);test.sendPointerSync(event);event.recycle();}
    private void ready(long id)throws Exception{await(()->{SwipeCard card=(SwipeCard)get("canvas");return !bool("busy")&&current()!=null&&current().id==id&&get("displayedImage")!=null&&((LruCache<?,?>)get("thumbnails")).snapshot().get(id)==get("displayedImage")&&!card.isTransitioning()&&!card.isLayoutRequested();},"photo ready: "+id);SystemClock.sleep(350);}
    private int dp(float value){return Math.round(value*test.getTargetContext().getResources().getDisplayMetrics().density);}
    private Object get(String name)throws Exception{return field(name).get(activity);}
    private boolean bool(String name)throws Exception{return field(name).getBoolean(activity);}
    private static Field field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
    private Photo current()throws Exception{Method method=MainActivity.class.getDeclaredMethod("currentPhoto");method.setAccessible(true);return(Photo)method.invoke(activity);}
    private void render()throws Exception{for(String name:new String[]{"invalidatePhotoSummary","render"}){Method method=MainActivity.class.getDeclaredMethod(name);method.setAccessible(true);method.invoke(activity);}}
    private interface Condition{boolean ready()throws Exception;}
    private void await(Condition condition,String message)throws Exception{long end=SystemClock.uptimeMillis()+12000;while(SystemClock.uptimeMillis()<end){boolean[] ready={false};Throwable[] error={null};test.runOnMainSync(()->{try{ready[0]=condition.ready();}catch(Throwable e){error[0]=e;}});if(error[0]!=null)throw new RuntimeException(error[0]);if(ready[0])return;SystemClock.sleep(30);}throw new AssertionError(message);}
    private void require(boolean condition,String message){if(!condition)throw new AssertionError(message);checks++;}
}
