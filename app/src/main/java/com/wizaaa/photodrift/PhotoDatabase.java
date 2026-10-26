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
    private static final int VERSION = 1;
    private final Random random = new Random();

    PhotoDatabase(Context context) {
        super(context, "photo_drift.db", null, VERSION);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE photos (media_id INTEGER PRIMARY KEY, random_order REAL NOT NULL, status INTEGER NOT NULL DEFAULT 0)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Future migrations go here; never discard the user's review history.
    }

    synchronized void merge(List<Photo> photos) {
        SQLiteDatabase db = getWritableDatabase();
        Map<Long, double[]> saved = new HashMap<>();
        try (Cursor cursor = db.rawQuery("SELECT media_id, random_order, status FROM photos", null)) {
            while (cursor.moveToNext()) {
                saved.put(cursor.getLong(0), new double[]{cursor.getDouble(1), cursor.getInt(2)});
            }
        }
        db.beginTransaction();
        try {
            for (Photo photo : photos) {
                double[] row = saved.get(photo.id);
                if (row != null) {
                    photo.order = row[0];
                    photo.status = (int) row[1];
                } else {
                    photo.order = random.nextDouble();
                    ContentValues values = new ContentValues();
                    values.put("media_id", photo.id);
                    values.put("random_order", photo.order);
                    values.put("status", 0);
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

    synchronized void setStatus(long id, int status) {
        ContentValues values = new ContentValues();
        values.put("status", status);
        getWritableDatabase().update("photos", values, "media_id=?", new String[]{Long.toString(id)});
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
