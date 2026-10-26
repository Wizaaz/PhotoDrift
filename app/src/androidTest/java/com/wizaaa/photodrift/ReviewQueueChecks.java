package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.List;

/** Upgrade real SQLite history, add only two new photos, and explicitly requeue a date range. */
final class ReviewQueueChecks {
    static void run(Instrumentation test){
        String name="review-queue-test.db";PhotoDatabase db=null;Bundle result=new Bundle();int code=Activity.RESULT_CANCELED,checks=0;
        try{
            test.getTargetContext().deleteDatabase(name);
            try(SQLiteDatabase old=test.getTargetContext().openOrCreateDatabase(name,0,null)){
                old.execSQL("CREATE TABLE photos(media_id INTEGER PRIMARY KEY,random_order REAL NOT NULL,status INTEGER NOT NULL DEFAULT 0)");
                int[] statuses={0,1,2,3,4,5};for(int i=0;i<6;i++)old.execSQL("INSERT INTO photos VALUES(?,?,?)",new Object[]{(long)i,i/10.0,statuses[i]});old.setVersion(1);
            }
            db=new PhotoDatabase(test.getTargetContext(),name);List<Photo> photos=library(false);db.merge(photos);
            require(photos.get(0).pending&&!photos.get(1).pending&&!photos.get(2).pending,"migration only queues unfinished history");checks++;
            require(photos.get(2).status==2&&photos.get(4).status==4&&photos.get(5).status==5&&photos.get(2).order==.2,"upgrade preserves favorites, recycling and random order");checks++;
            db.setStatus(0,1);photos=library(true);db.merge(photos);
            require(pending(photos).equals(java.util.Set.of(100L,101L)),"adding two photos queues only those two");checks++;
            db.setStatus(100,1);db.setStatus(101,2);photos=library(true);db.merge(photos);
            require(pending(photos).isEmpty(),"refresh does not reopen already handled photos");checks++;
            ReviewSelection range=new ReviewSelection(1000,2000);List<Long> selected=new ArrayList<>();for(Photo photo:photos)if(range.includes(photo))selected.add(photo.id);
            db.enqueue(selected);photos=library(true);db.merge(photos);
            require(pending(photos).equals(java.util.Set.of(1L,2L)),"date range requeues only matching eligible photos");checks++;
            require(photos.stream().filter(p->p.id==2).findFirst().get().status==2,"requeue preserves favorite state");checks++;
            db.close();db=new PhotoDatabase(test.getTargetContext(),name);photos=library(true);db.merge(photos);
            require(pending(photos).equals(java.util.Set.of(1L,2L)),"requeued work survives reopening the database");checks++;
            db.getWritableDatabase().execSQL("PRAGMA query_only=ON");boolean failed=false;try{db.enqueue(List.of(100L));}catch(RuntimeException expected){failed=true;}
            db.getWritableDatabase().execSQL("PRAGMA query_only=OFF");photos=library(true);db.merge(photos);
            require(failed&&pending(photos).equals(java.util.Set.of(1L,2L)),"failed enqueue leaves the previous work queue unchanged");checks++;
            result.putString("stream",checks+" review-queue checks passed; v1 upgrade; two new photos; explicit date requeue; persistence; real SQLite failure\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{if(db!=null)db.close();test.getTargetContext().deleteDatabase(name);}
        test.finish(code,result);
    }
    private static List<Photo> library(boolean twoNew){List<Photo> photos=new ArrayList<>();for(int i=0;i<6;i++)photos.add(new Photo(i,"old","QA",i==1||i==2||i>=3?1500:500));if(twoNew){photos.add(new Photo(100,"new1","QA",3000));photos.add(new Photo(101,"new2","QA",3000));}return photos;}
    private static java.util.Set<Long> pending(List<Photo> photos){java.util.Set<Long> ids=new java.util.HashSet<>();for(Photo photo:photos)if(photo.pending)ids.add(photo.id);return ids;}
    private static void require(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
