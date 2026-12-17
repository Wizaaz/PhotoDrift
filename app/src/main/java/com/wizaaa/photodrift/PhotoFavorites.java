package com.wizaaa.photodrift;

import android.content.ContentResolver;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.MediaStore;
import java.util.Collections;

/** Runs on the storage worker; never prompts for access or blocks the animation thread. */
final class PhotoFavorites {
    private PhotoFavorites() { }

    static boolean isFavorite(ContentResolver resolver, Uri uri) {
        try (Cursor cursor = resolver.query(uri, new String[]{MediaStore.MediaColumns.IS_FAVORITE}, null, null, null)) {
            if (cursor == null || !cursor.moveToFirst()) throw new IllegalStateException("Photo is no longer available");
            return cursor.getInt(0) != 0;
        }
    }

    // Only report a system change we actually made. A pre-existing favorite
    // must survive an undo, even when the local collection didn't contain it.
    static boolean saveStatus(PhotoDatabase database, ContentResolver resolver, Photo photo, int status,
                              Boolean favorite) {
        return saveStatus(database, resolver, photo, status, status == 0, favorite);
    }

    static boolean saveStatus(PhotoDatabase database, ContentResolver resolver, Photo photo, int status,
                              boolean pending, Boolean favorite) {
        if (favorite == null) { database.setStatus(photo.id, status, pending); return false; }
        synchronized (database) {
            boolean previous = isFavorite(resolver, photo.uri());
            boolean attempted = false;
            SQLiteDatabase db = database.getWritableDatabase();
            db.beginTransaction();
            try {
                try {
                    database.setStatus(photo.id, status, pending);
                    if (previous != favorite) {
                        attempted = true;
                        mark(resolver, photo.uri(), favorite);
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            } catch (RuntimeException error) {
                // SQLite and MediaStore cannot share a transaction. Restore the original system
                // flag if the provider or local commit fails, rather than advance on a false save.
                if (attempted) {
                    try { mark(resolver, photo.uri(), previous); }
                    catch (RuntimeException rollback) { error.addSuppressed(rollback); }
                }
                throw error;
            }
            return attempted;
        }
    }

    private static void mark(ContentResolver resolver, Uri uri, boolean favorite) {
        MediaStore.markIsFavoriteStatus(resolver, Collections.singletonList(uri), favorite);
        // Providers may reject an update without throwing. Never report that as a completed sync.
        if (isFavorite(resolver, uri) != favorite) throw new IllegalStateException("Favorite flag was not saved");
    }
}
