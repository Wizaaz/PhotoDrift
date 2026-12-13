package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Dialog;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.drawable.AnimatedStateListDrawable;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Actual attached controls, held image decoders and mode reversal; no production test flags. */
final class TransitionChecks {
    private final Instrumentation test;private MainActivity activity;private int checks;
    private TransitionChecks(Instrumentation test){this.test=test;}
    static void run(Instrumentation test){new TransitionChecks(test).run();}
    private void run(){Bundle result=new Bundle();int code=Activity.RESULT_CANCELED;CountDownLatch release=new CountDownLatch(1);
        try{
            activity=(MainActivity)test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(()->!flag("busy")&&((List<?>)get("photos")).size()>=3,"library loaded");
            test.runOnMainSync(()->{try{field("favoritesMode").setBoolean(activity,false);field("trashMode").setBoolean(activity,false);field("current").setInt(activity,0);call("render");}catch(Exception e){throw new RuntimeException(e);}});
            await(()->flag("photoAvailable"),"photo displayed");SystemClock.sleep(500);
            ToolCapsule tools=(ToolCapsule)((View)get("overviewButton")).getParent();View last=tools.getChildAt(3);int[] original=new int[2];test.runOnMainSync(()->last.getLocationOnScreen(original));
            int[] layouts={0};ViewTreeObserver.OnGlobalLayoutListener observer=()->layouts[0]++;
            test.runOnMainSync(()->activity.getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(observer));
            test.runOnMainSync(()->tools.setMode(1));SystemClock.sleep(65);float[] edge={0,0};
            test.runOnMainSync(()->{edge[0]=tools.visualLeft();tools.setMode(0);edge[1]=tools.visualLeft();});
            require(Math.abs(edge[0]-edge[1])<1,"capsule reversal starts at its current visual edge");SystemClock.sleep(600);
            test.runOnMainSync(()->activity.getWindow().getDecorView().getViewTreeObserver().removeOnGlobalLayoutListener(observer));
            require(layouts[0]==0,"capsule springs cause no layout traversal");
            int[] settled=new int[2];test.runOnMainSync(()->last.getLocationOnScreen(settled));require(original[0]==settled[0]&&original[1]==settled[1],"rightmost action remains anchored");
            for(int i=0;i<tools.getChildCount();i++)require(tools.getChildAt(i).getWidth()>=dp(44)&&tools.getChildAt(i).getHeight()>=dp(44),"permanent slot retains the 44dp bar target");
            test.runOnMainSync(()->sendCapsuleTouch(tools,MotionEvent.ACTION_DOWN,12));
            SystemClock.sleep(100);
            require(Math.abs(number(tools,"pressAmount"))<.01f,"empty capsule slot cannot lift the shell");
            test.runOnMainSync(()->sendCapsuleTouch(tools,MotionEvent.ACTION_DOWN,69));
            await(()->number(tools,"pressAmount")>.6f,"pressing an action lifts the shared shell");
            checks++;
            test.runOnMainSync(()->sendCapsuleTouch(tools,MotionEvent.ACTION_CANCEL,69));
            await(()->Math.abs(number(tools,"pressAmount"))<.02f,"cancelled press settles the shell");
            checks++;
            HeaderIconButton icon=(HeaderIconButton)tools.getChildAt(1);
            test.runOnMainSync(() -> {
                AnimatedStateListDrawable states = (AnimatedStateListDrawable) icon.getDrawable();
                icon.setActivated(true);
                Drawable morph = states.getCurrent();
                require(morph instanceof AnimatedVectorDrawable, "header changes its outline with a vector animation");
                icon.setActivated(false);
                require(states.getCurrent() == morph, "reversing the header icon keeps the same running vector");
            });
            test.runOnMainSync(()->icon.setPressed(true));SystemClock.sleep(100);
            require(icon.getScaleX()==1&&icon.getScaleY()==1&&number(icon,"glyphScale")<.98f,"only the glyph compresses, not the touch area");test.runOnMainSync(()->icon.setPressed(false));SystemClock.sleep(350);
            @SuppressWarnings("unchecked") List<Photo> photos=(List<Photo>)get("photos");Photo favorite=photos.get(1),trash=photos.get(2);
            test.runOnMainSync(()->{try{for(Photo p:photos){p.status=1;p.pending=false;}favorite.status=2;trash.status=4;call("invalidatePhotoSummary");call("render");}catch(Exception e){throw new RuntimeException(e);}});await(()->flag("photoAvailable"),"review image ready");
            ExecutorService images=(ExecutorService)get("images");CountDownLatch blocked=new CountDownLatch(2);
            for(int i=0;i<2;i++)images.execute(()->{blocked.countDown();try{release.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
            require(blocked.await(5,TimeUnit.SECONDS),"both image decoders are deliberately held");
            test.runOnMainSync(()->{try{((android.util.LruCache<?,?>)get("thumbnails")).evictAll();call("toggleFavorites");}catch(Exception e){throw new RuntimeException(e);}});
            Object held=get("pageGhost");require(held!=null&&flag("pageChanging")&&!flag("photoAvailable"),"cold mode retains the outgoing visible photo");
            ActionDock favoriteRow=(ActionDock)get("actions");SystemClock.sleep(240);
            require(favoriteRow.getVisibility()==View.VISIBLE&&favoriteRow.getAlpha()>.99f&&!flag("photoAvailable"),"footer finishes its own transition while image decoding is blocked");
            @SuppressWarnings("unchecked") List<PhotoActionButton> buttons=(List<PhotoActionButton>)get("actionButtons");
            require(buttons.stream().filter(b->"取消收藏".contentEquals(b.getContentDescription())).noneMatch(View::isEnabled),"cold target cannot be modified through favorite actions");
            test.runOnMainSync(()->{try{call("toggleTrash");}catch(Exception e){throw new RuntimeException(e);}});
            require(held==get("pageGhost"),"rapid cold mode reversal retains the same outgoing photo");
            SystemClock.sleep(220);ActionDock trashRow=(ActionDock)get("actions");
            for(int i=0;i<trashRow.getChildCount();i++)require(trashRow.getChildAt(i).getAlpha()>.99f,"loading does not dim the new footer then flash it bright");
            release.countDown();await(()->!flag("pageChanging")&&flag("photoAvailable"),"latest mode became visible");
            require(flag("trashMode")&&((Photo)invoke("currentPhoto")).id==trash.id,"stale favorite decode cannot replace the final trash photo");
            test.runOnMainSync(()->{try{call("toggleTrash");}catch(Exception e){throw new RuntimeException(e);}});await(()->!flag("pageChanging")&&flag("photoAvailable"),"returned to review");
            test.runOnMainSync(()->{try{call("toggleFavorites");}catch(Exception e){throw new RuntimeException(e);}});await(()->!flag("pageChanging")&&flag("photoAvailable"),"cached favorite mode ready");
            require(favoriteRow==get("actions"),"switching back reuses the same footer and button instances");
            test.runOnMainSync(()->{try{call("toggleFavorites");}catch(Exception e){throw new RuntimeException(e);}});await(()->!flag("pageChanging")&&flag("photoAvailable"),"review restored before detail");
            test.runOnMainSync(() -> {
                try {
                    call("toggleTrash");
                    android.animation.ValueAnimator switcher = (android.animation.ValueAnimator)get("pageMotion");
                    require(switcher != null, "warm trash switch starts immediately");
                    switcher.setCurrentPlayTime(93);
                    Object layer = get("pageGhost");
                    android.graphics.RectF frame = (android.graphics.RectF)member(layer,"frame");
                    require(!frame.isEmpty() && ((View)get("canvas")).getAlpha()==0,
                            "one morphing frame owns the photo during aspect ratio changes");
                    require(!((View)get("flutterDock")).isEnabled(), "outgoing dock stops taking input");
                    call("toggleTrash");
                    require(get("pageGhost")!=null && flag("pageChanging"), "reversal keeps a composite of the in-flight frame");
                } catch (Exception error) { throw new RuntimeException(error); }
            });
            await(() -> !flag("pageChanging") && flag("photoAvailable"), "review settles after fast return");
            require(get("pageGhost")==null && ((View)get("canvas")).getAlpha()==1 &&
                    ((View)get("flutterDock")).isEnabled(), "photo and dock reclaim input after reversal");
            int generation=(int)get("imageGeneration");Object bitmap=get("displayedImage");
            Instrumentation.ActivityMonitor viewer=test.addMonitor(PhotoViewerActivity.class.getName(),null,false);
            test.runOnMainSync(()->{try{call("openDetails");}catch(Exception e){throw new RuntimeException(e);}});Activity opened=test.waitForMonitorWithTimeout(viewer,5000);require(opened!=null,"detail opens from a ready review image");test.removeMonitor(viewer);test.runOnMainSync(opened::finish);SystemClock.sleep(450);
            require(bitmap==get("displayedImage")&&generation==(int)get("imageGeneration"),"returning from details preserves the clear image and generation");
            checkMenu(last);
            Dialog[] dialog={null};View[] host={null};test.runOnMainSync(()->{dialog[0]=PhotoSheet.create(activity);TextView first=new TextView(activity);first.setText("Menu");PhotoSheet.show(activity,dialog[0],first,dp(240));host[0]=(View)first.getParent();
                try {
                    android.graphics.RectF body = (android.graphics.RectF)member(host[0],"body");
                    require(body.top >= activity.getWindowManager().getCurrentWindowMetrics().getBounds().height()-1,
                            "sheet starts below the window even before the first measure");
                } catch (Exception e) { throw new RuntimeException(e); }
            });SystemClock.sleep(300);int windowHeight=dialog[0].getWindow().getAttributes().height;
            require(((View)get("flutterDock")).getAlpha()==0 && ((View)get("actionBar")).getAlpha()==0,
                    "sheet conceals both dock renderers: flutter="+((View)get("flutterDock")).getAlpha()
                    +" native="+((View)get("actionBar")).getAlpha()+" visible="+flag("sheetVisible"));
            test.runOnMainSync(()->{require(dialog[0]==PhotoSheet.create(activity),"menu subpage reuses the same dialog");TextView second=new TextView(activity);second.setText("Settings");PhotoSheet.show(activity,dialog[0],second,dp(400));});SystemClock.sleep(70);
            require(windowHeight==dialog[0].getWindow().getAttributes().height,"sheet morph keeps window geometry and scrim stable");SystemClock.sleep(300);
            require(((ViewGroup)host[0]).getChildCount()==1,"completed sheet transition removes outgoing content");test.runOnMainSync(dialog[0]::dismiss);
            await(() -> ((View)get("actionBar")).getAlpha()==1 && ((View)get("flutterDock")).getAlpha()==1,
                    "dismissing sheet restores the review dock");
            checks++;
            result.putString("stream",checks+" transition checks passed; anchored capsule; zero spring layouts; reversible glyph; cold decode cancellation; detail cache; one sheet window\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{release.countDown();if(activity!=null)test.runOnMainSync(activity::finish);}
        test.finish(code,result);
    }
    private void checkMenu(View anchor) throws Exception {
        Dialog[] popup = {null};
        test.runOnMainSync(() -> {
            anchor.performClick();
            popup[0] = PhotoSheet.create(activity);
            require(popup[0].isShowing(), "more opens a window");
        });
        await(() -> ((ViewGroup) popup[0].findViewById(android.R.id.content)).getChildAt(0).isLaidOut(),
                "popup host laid out");
        test.runOnMainSync(() -> {
            try {
                ViewGroup host = (ViewGroup)((ViewGroup)popup[0].findViewById(android.R.id.content)).getChildAt(0);
                android.animation.ValueAnimator motion = (android.animation.ValueAnimator)member(host,"motion");
                require(motion != null, "popup has an opening spring");
                motion.setCurrentPlayTime(95);
                android.graphics.RectF body = (android.graphics.RectF)member(host,"body");
                android.graphics.RectF origin = (android.graphics.RectF)member(host,"source");
                int[] position = new int[2];
                anchor.getLocationInWindow(position);
                require(Math.abs(origin.centerX()-position[0]-anchor.getWidth()/2f)<1,
                        "popup begins at the ellipsis");
                require(body.width()>origin.width() && body.width()<host.getChildAt(0).getWidth(),
                        "opening has an intermediate size");
                android.graphics.RectF before = new android.graphics.RectF(body);
                popup[0].dismiss();
                require(before.equals(body), "closing mid-expansion preserves both drawn edges");
                require(!flag("sheetVisible"), "top popup leaves the review dock in place");
            } catch(Exception error) { throw new RuntimeException(error); }
        });
        await(() -> !popup[0].isShowing(), "interrupted popup closes");
    }

    private static Object member(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private void sendCapsuleTouch(ToolCapsule tools,int action,int x) {
        long now=SystemClock.uptimeMillis();
        MotionEvent event=MotionEvent.obtain(now,now,action,dp(x),dp(22),0);
        try { tools.dispatchTouchEvent(event); }
        finally { event.recycle(); }
    }
    private void require(boolean value,String message){if(!value)throw new AssertionError(message);checks++;}
    private Object get(String name)throws Exception{return field(name).get(activity);}
    private boolean flag(String name)throws Exception{return field(name).getBoolean(activity);}
    private static Field field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
    private static float number(Object object,String name)throws Exception{Field f=object.getClass().getDeclaredField(name);f.setAccessible(true);return f.getFloat(object);}
    private Object invoke(String name)throws Exception{Method m=MainActivity.class.getDeclaredMethod(name);m.setAccessible(true);return m.invoke(activity);}
    private void call(String name)throws Exception{invoke(name);}
    private int dp(float value){return Math.round(value*test.getTargetContext().getResources().getDisplayMetrics().density);}
    private interface Condition{boolean ready()throws Exception;}
    private void await(Condition condition,String message)throws Exception{long end=SystemClock.uptimeMillis()+12000;while(SystemClock.uptimeMillis()<end){boolean[] ready={false};Throwable[] error={null};test.runOnMainSync(()->{try{ready[0]=condition.ready();}catch(Throwable e){error[0]=e;}});if(error[0]!=null)throw new RuntimeException(error[0]);if(ready[0])return;SystemClock.sleep(30);}throw new AssertionError(message);}
}
