package com.wizaaa.photodrift;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

final class PhotoDatabase extends SQLiteOpenHelper {
    private static final int VERSION = 2;
    private final Random random = new Random();

    PhotoDatabase(Context context) {
        this(context,"photo_drift.db");
    }
    PhotoDatabase(Context context,String name){super(context,name,null,VERSION);}

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE photos (media_id INTEGER PRIMARY KEY, random_order REAL NOT NULL, status INTEGER NOT NULL DEFAULT 0, review_pending INTEGER NOT NULL DEFAULT 1)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if(oldVersion<2){
            db.execSQL("ALTER TABLE photos ADD COLUMN review_pending INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE photos SET review_pending=1 WHERE status=0");
        }
    }

    synchronized void merge(List<Photo> photos) {
        SQLiteDatabase db = getWritableDatabase();
        Map<Long, double[]> saved = new HashMap<>();
        try (Cursor cursor = db.rawQuery("SELECT media_id, random_order, status, review_pending FROM photos", null)) {
            while (cursor.moveToNext()) {
                saved.put(cursor.getLong(0), new double[]{cursor.getDouble(1), cursor.getInt(2),cursor.getInt(3)});
            }
        }
        db.beginTransaction();
        try {
            for (Photo photo : photos) {
                double[] row = saved.get(photo.id);
                if (row != null) {
                    photo.order = row[0];
                    photo.status = (int) row[1];
                    photo.pending = row[2] != 0;
                } else {
                    photo.order = random.nextDouble();
                    ContentValues values = new ContentValues();
                    values.put("media_id", photo.id);
                    values.put("random_order", photo.order);
                    values.put("status", 0);
                    values.put("review_pending", 1);
                    db.insertWithOnConflict("photos", null, values, SQLiteDatabase.CONFLICT_IGNORE);
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        photos.sort((a, b) -> {
            int result = Double.compare(a.order, b.order);
            return result == 0 ? Long.compare(a.id, b.id) : result;
        });
    }

    void setStatus(long id, int status) {
        setStatus(id, status, status == 0);
    }

    synchronized void setStatus(long id, int status, boolean pending) {
        ContentValues values = new ContentValues();
        values.put("status", status);
        values.put("review_pending",pending?1:0);
        getWritableDatabase().update("photos", values, "media_id=?", new String[]{Long.toString(id)});
    }

    synchronized java.util.Set<Long> enqueue(java.util.Collection<Long> ids) {
        java.util.Set<Long> accepted=new java.util.HashSet<>();SQLiteDatabase db=getWritableDatabase();
        ContentValues values=new ContentValues();values.put("review_pending",1);db.beginTransaction();
        try{
            for(long id:ids)if(db.update("photos",values,"media_id=? AND status IN (0,1,2)",new String[]{Long.toString(id)})>0)accepted.add(id);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        return accepted;
    }

    synchronized void markTrashed(long[] ids) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (long id : ids) setStatus(id, 3);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
}
