package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Use the real Activity/MediaStore with an isolated history DB; never overwrite existing QA history. */
final class ReviewNavigationChecks {
    private final Instrumentation test;
    private MainActivity activity;
    private PhotoDatabase original,isolated;
    private final List<Uri> fixtures=new ArrayList<>();
    private int checks;
    private final java.util.concurrent.CountDownLatch releaseImages=new java.util.concurrent.CountDownLatch(1);
    private static final long OLD_DATE=System.currentTimeMillis();
    private ReviewNavigationChecks(Instrumentation test){this.test=test;}
    static void run(Instrumentation test){new ReviewNavigationChecks(test).run();}
    private void run(){
        Bundle result=new Bundle();int code=Activity.RESULT_CANCELED;String name="review-navigation-test.db";
        try{
            long old=create("old",OLD_DATE),favorite=create("favorite",OLD_DATE+1000);
            activity=(MainActivity)test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(()->!busy()&&!photos().isEmpty(),"initial scan");original=(PhotoDatabase)get("database");
            test.getTargetContext().deleteDatabase(name);isolated=new PhotoDatabase(test.getTargetContext(),name);isolated.merge(new ArrayList<>(photos()));
            for(Photo photo:photos())isolated.setStatus(photo.id,photo.id==favorite?2:1);
            test.runOnMainSync(()->{try{field("database").set(activity,isolated);((ReviewHistory)get("reviewHistory")).clear();field("favoritesMode").setBoolean(activity,false);field("trashMode").setBoolean(activity,false);invokeScan(null);}catch(Exception e){throw new RuntimeException(e);}});
            await(()->!busy(),"completed library");require(current()==null&&pending().isEmpty(),"all previously handled photos remain completed");
            long first=create("new1",System.currentTimeMillis()),second=create("new2",System.currentTimeMillis());
            java.util.concurrent.CountDownLatch blocked=new java.util.concurrent.CountDownLatch(2);
            for(int i=0;i<2;i++)((ExecutorService)get("images")).execute(()->{blocked.countDown();try{releaseImages.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
            if(!blocked.await(5,TimeUnit.SECONDS))throw new AssertionError("image loading gate");
            test.runOnMainSync(()->invokeScan(null));await(()->!busy()&&pending().size()==2,"incremental refresh");
            require(pending().equals(Set.of(first,second)),"refresh adds exactly two new photos");long shown=current().id;
            test.runOnMainSync(()->{try{((SwipeCard)get("canvas")).animateAction("up");}catch(Exception e){throw new RuntimeException(e);}});
            require(!busy()&&current().id==shown,"a gesture before a cold photo loads is ignored without trapping the save/animation handoff");releaseImages.countDown();
            next();require(current()!=null&&current().id!=shown&&Set.of(first,second).contains(current().id),"next skips every old handled photo");
            long secondShown=current().id;
            for(int loop=0;loop<3;loop++){
                previous();require(current()!=null&&current().id==shown,"B returns to the actual A photo after A was marked handled");
                next();require(current()!=null&&current().id==secondShown,"A returns to B without skipping the handled photo");
            }
            next();require(current()==null&&pending().isEmpty(),"two actions finish the new photos without resurfacing history");
            test.runOnMainSync(()->invokeScan(null));await(()->!busy(),"repeat refresh");require(current()==null,"refresh after completion stays completed");
            Set<Long> dated=Set.of(old,favorite,first,second);
            long startDate=photos().stream().filter(p->dated.contains(p.id)).mapToLong(p->p.takenAt).min().getAsLong()-2000;
            long endDate=photos().stream().filter(p->dated.contains(p.id)).mapToLong(p->p.takenAt).max().getAsLong()+2000;
            test.runOnMainSync(()->invokeScan(new ReviewSelection(startDate,endDate)));await(()->!busy(),"date requeue");
            require(pending().equals(dated),"date range adds only matching historical photos: "+describe());
            require(photos().stream().filter(p->p.id==favorite).findFirst().get().status==2,"date requeue preserves the historical favorite");
            for(int i=0;i<dated.size();i++)next();require(current()==null&&pending().isEmpty(),"requeued dates can finish as a separate small batch");
            result.putString("stream",checks+" live incremental-review checks passed; actual new MediaStore photos; no old-photo resurfacing; date requeue preserves favorites\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{
            releaseImages.countDown();
            if(activity!=null){try{((ExecutorService)get("worker")).submit(()->{}).get(5,TimeUnit.SECONDS);test.runOnMainSync(()->{try{if(original!=null)field("database").set(activity,original);}catch(Exception e){throw new RuntimeException(e);}});
                if(original!=null)for(Uri uri:fixtures)original.getWritableDatabase().delete("photos","media_id=?",new String[]{uri.getLastPathSegment()});
            }catch(Exception ignored){}test.runOnMainSync(activity::finish);}
            if(isolated!=null)isolated.close();test.getTargetContext().deleteDatabase(name);
            for(Uri uri:fixtures)test.getTargetContext().getContentResolver().delete(uri,null,null);
        }
        test.finish(code,result);
    }
    private long create(String label,long date)throws Exception{ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,"photodrift-review-"+label+".jpg");values.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/PhotoDrift-QA");values.put(MediaStore.Images.Media.DATE_TAKEN,date);Uri uri=test.getTargetContext().getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);fixtures.add(uri);Bitmap bitmap=Bitmap.createBitmap(600,800,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xFF4C817D);try(OutputStream out=test.getTargetContext().getContentResolver().openOutputStream(uri)){bitmap.compress(Bitmap.CompressFormat.JPEG,90,out);}bitmap.recycle();
        return android.content.ContentUris.parseId(uri);}
    private void next()throws Exception{await(()->!busy()&&field("photoAvailable").getBoolean(activity)&&!((SwipeCard)get("canvas")).isTransitioning(),"card ready");test.runOnMainSync(()->{try{((SwipeCard)get("canvas")).animateAction("up");}catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(350);await(()->!busy()&&!((SwipeCard)get("canvas")).isTransitioning(),"decision finished");}
    private void previous()throws Exception{await(()->!busy()&&field("photoAvailable").getBoolean(activity)&&!((SwipeCard)get("canvas")).isTransitioning(),"previous card ready");test.runOnMainSync(()->{try{((SwipeCard)get("canvas")).animateAction("down");}catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(350);await(()->!busy()&&!((SwipeCard)get("canvas")).isTransitioning(),"previous finished");}
    private void invokeScan(ReviewSelection selection){try{Method method=MainActivity.class.getDeclaredMethod("scan",ReviewSelection.class);method.setAccessible(true);method.invoke(activity,selection);}catch(Exception e){throw new RuntimeException(e);}}
    @SuppressWarnings("unchecked")private List<Photo> photos()throws Exception{return(List<Photo>)get("photos");}
    private String describe()throws Exception{StringBuilder out=new StringBuilder();for(Photo photo:photos())out.append(photo.id).append(":date=").append(photo.takenAt).append(",status=").append(photo.status).append(",pending=").append(photo.pending).append(";");return out.toString();}
    private Set<Long> pending()throws Exception{Set<Long> ids=new HashSet<>();for(Photo photo:photos())if(photo.pending)ids.add(photo.id);return ids;}
    private Photo current()throws Exception{Method method=MainActivity.class.getDeclaredMethod("currentPhoto");method.setAccessible(true);return(Photo)method.invoke(activity);}
    private boolean busy()throws Exception{return field("busy").getBoolean(activity);}
    private Object get(String name)throws Exception{return field(name).get(activity);}
    private static Field field(String name)throws Exception{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return field;}
    private interface Condition{boolean ready()throws Exception;}
    private void await(Condition condition,String message)throws Exception{long end=SystemClock.uptimeMillis()+12000;while(SystemClock.uptimeMillis()<end){boolean[] ready={false};Throwable[] error={null};test.runOnMainSync(()->{try{ready[0]=condition.ready();}catch(Throwable e){error[0]=e;}});if(error[0]!=null)throw new RuntimeException(error[0]);if(ready[0])return;SystemClock.sleep(35);}throw new AssertionError(message);}
    private void require(boolean condition,String message){if(!condition)throw new AssertionError(message);checks++;}
}
