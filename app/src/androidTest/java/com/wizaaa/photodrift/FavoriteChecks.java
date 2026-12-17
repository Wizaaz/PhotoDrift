package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.MotionEvent;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Real system favorites on a shell-owned photo, four-way input, and failed-save recovery. */
final class FavoriteChecks {
    private final Instrumentation test;
    private MainActivity activity;
    private PhotoDatabase database;
    private ExecutorService worker;
    private Photo fixture;
    private int originalStatus, checks;
    private boolean originalFavorite, captured;
    private FavoriteChecks(Instrumentation test) { this.test=test; }
    static void run(Instrumentation test) { new FavoriteChecks(test).run(); }

    private void run() {
        Bundle result=new Bundle(); int code=Activity.RESULT_CANCELED;
        try {
            activity=(MainActivity)test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(()->!bool("busy")&&!((List<?>)get("photos")).isEmpty(),"library loaded");
            if(current()==null)test.runOnMainSync(()->invoke("previous"));
            ready();
            database=(PhotoDatabase)get("database"); worker=(ExecutorService)get("worker");
            @SuppressWarnings("unchecked") List<Photo> photos=(List<Photo>)get("photos");
            require(photos.size()>=5,"requires shell-seeded photos");
            test.runOnMainSync(()->{for(Photo photo:photos)photo.pending=true;});
            fixture=photos.get(0); originalStatus=fixture.status;
            originalFavorite=PhotoFavorites.isFavorite(activity.getContentResolver(),fixture.uri()); captured=true;
            try(Cursor cursor=activity.getContentResolver().query(fixture.uri(),new String[]{MediaStore.MediaColumns.OWNER_PACKAGE_NAME},null,null,null)) {
                require(cursor!=null&&cursor.moveToFirst()&&!activity.getPackageName().equals(cursor.getString(0)),"fixture is not owned by the app");
            }
            worker.submit(()->PhotoFavorites.saveStatus(database,activity.getContentResolver(),fixture,0,false)).get(5,TimeUnit.SECONDS);
            selectFixture(); fixture.status=0;
            drag(0,-440); ready();
            require(current()!=fixture&&fixture.status==1&&!favorite(),"up advances without favoriting");
            drag(0,440); ready(); require(current()==fixture,"down returns to previous photo");
            drag(-400,0); ready();
            require(current()!=fixture&&fixture.status==2&&favorite(),"left writes real IS_FAVORITE and advances without a prompt");
            undo();
            require(current()==fixture&&fixture.status==1&&!favorite(),"undo restores the photo and removes only the new system favorite");
            worker.submit(()->PhotoFavorites.saveStatus(database,activity.getContentResolver(),fixture,1,true)).get(5,TimeUnit.SECONDS);
            drag(-400,0); ready(); undo();
            require(current()==fixture&&fixture.status==1&&favorite(),"undo keeps an existing system favorite");
            drag(-400,0); ready();
            drag(0,440); ready(); drag(0,-440); ready();
            require(fixture.status==2&&favorite(),"browsing a favorite preserves its system flag");
            selectFixture();
            test.runOnMainSync(()->invoke("toggleFavorites")); ready();
            test.runOnMainSync(()->{
                try {
                    @SuppressWarnings("unchecked") List<PhotoActionButton> buttons=(List<PhotoActionButton>)get("actionButtons");
                    for(PhotoActionButton button:buttons)if("取消收藏".contentEquals(button.getContentDescription()))button.performClick();
                } catch(Exception error) { throw new RuntimeException(error); }
            });
            await(()->!bool("busy")&&fixture.status==1,"cancel favorite");
            require(!favorite(),"cancel favorite clears the system flag");
            selectFixture();
            worker.submit(()->database.getWritableDatabase().execSQL("PRAGMA query_only=ON")).get(3,TimeUnit.SECONDS);
            drag(-400,0); ready();
            require(current()==fixture&&fixture.status==1&&!favorite(),"SQLite failure restores the photo and leaves system favorite unchanged");
            worker.submit(()->database.getWritableDatabase().execSQL("PRAGMA query_only=OFF")).get(3,TimeUnit.SECONDS);
            boolean missingRejected=false;
            try { PhotoFavorites.saveStatus(database,activity.getContentResolver(),new Photo(Long.MAX_VALUE,"missing","QA",0),2,true); }
            catch(IllegalStateException expected) { missingRejected=true; }
            require(missingRejected&&current()==fixture&&fixture.status==1&&!favorite(),"missing media is rejected without changing another photo");
            drag(400,0); ready();
            require(SwipeDecision.queued(fixture.status)&&!favorite(),"right queues recycling without changing system favorites");
            undo();
            require(current()==fixture&&fixture.status==1&&!favorite(),"undo returns the queued photo without changing favorites");
            result.putString("stream",checks+" system-favorite/feed checks passed; shell-owned media; real touch input; no MANAGE_MEDIA required\n");code=Activity.RESULT_OK;
        } catch(Throwable error) { result.putString("stream",android.util.Log.getStackTraceString(error)); }
        finally {
            try {
                shell("appops set "+test.getTargetContext().getPackageName()+" READ_MEDIA_IMAGES allow");
                if(captured&&worker!=null)worker.submit(()->{
                    database.getWritableDatabase().execSQL("PRAGMA query_only=OFF");
                    PhotoFavorites.saveStatus(database,activity.getContentResolver(),fixture,originalStatus,originalFavorite);
                }).get(5,TimeUnit.SECONDS);
            } catch(Exception error) { result.putString("cleanup",error.toString());code=Activity.RESULT_CANCELED; }
            if(activity!=null)test.runOnMainSync(activity::finish);
        }
        test.finish(code,result);
    }
    private void undo() throws Exception {
        View button=(View)get("menuButton");
        test.runOnMainSync(button::performClick);
        SystemClock.sleep(500);
        test.runOnMainSync(()->{
            View undo=PhotoSheet.create(activity).findViewById(R.id.menu_undo);
            require(undo!=null&&undo.isShown(),"latest decision has an undo row");
            undo.performClick();
        });
        await(()->!bool("busy")&&!bool("pageChanging")&&get("lastDecision")==null,"undo finished");
        ready();
    }

    private void selectFixture() throws Exception {
        test.runOnMainSync(()->{
            try {
                field("favoritesMode").setBoolean(activity,false);field("trashMode").setBoolean(activity,false);
                @SuppressWarnings("unchecked") List<Photo> photos=(List<Photo>)get("photos");
                field("current").setInt(activity,photos.indexOf(fixture));invoke("render");
            }catch(Exception error){throw new RuntimeException(error);}
        }); ready();
    }
    private boolean favorite(){return PhotoFavorites.isFavorite(activity.getContentResolver(),fixture.uri());}
    private void ready() throws Exception { await(()->!bool("busy")&&!((SwipeCard)get("canvas")).isTransitioning()&&get("displayedImage")!=null,"photo ready");SystemClock.sleep(350); }
    private void drag(float dx,float dy) throws Exception {
        SwipeCard card=(SwipeCard)get("canvas");int[] location=new int[2];test.runOnMainSync(()->card.getLocationOnScreen(location));
        float x=location[0]+card.getWidth()/2f,y=location[1]+card.getHeight()/2f;long start=SystemClock.uptimeMillis();
        pointer(start,MotionEvent.ACTION_DOWN,x,y);
        for(int i=1;i<=12;i++){SystemClock.sleep(20);pointer(start,MotionEvent.ACTION_MOVE,x+dx*i/12,y+dy*i/12);}
        pointer(start,MotionEvent.ACTION_UP,x+dx,y+dy);SystemClock.sleep(450);
    }
    private void pointer(long start,int action,float x,float y){MotionEvent e=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x,y,0);test.sendPointerSync(e);e.recycle();}
    private void shell(String command)throws Exception{try(ParcelFileDescriptor fd=test.getUiAutomation().executeShellCommand(command);java.io.InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){in.readAllBytes();}}
    private Object get(String name)throws Exception{return field(name).get(activity);}
    private boolean bool(String name)throws Exception{return field(name).getBoolean(activity);}
    private static Field field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
    private void invoke(String name){try{Method m=MainActivity.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(activity);}catch(Exception e){throw new RuntimeException(e);}}
    private Photo current()throws Exception{Method m=MainActivity.class.getDeclaredMethod("currentPhoto");m.setAccessible(true);return (Photo)m.invoke(activity);}
    private interface Condition{boolean ready()throws Exception;}
    private void await(Condition condition,String message)throws Exception{long end=SystemClock.uptimeMillis()+12000;while(SystemClock.uptimeMillis()<end){boolean[] ready={false};Throwable[] failure={null};test.runOnMainSync(()->{try{ready[0]=condition.ready();}catch(Throwable e){failure[0]=e;}});if(failure[0]!=null)throw new RuntimeException(failure[0]);if(ready[0])return;SystemClock.sleep(30);}throw new AssertionError(message);}
    private void require(boolean condition,String message){if(!condition)throw new AssertionError(message);checks++;}
}
