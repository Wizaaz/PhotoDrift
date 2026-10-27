package com.wizaaa.photodrift;

import android.content.ContentUris;
import android.net.Uri;
import android.provider.MediaStore;

final class Photo {
    final long id;
    final String name;
    final String album;
    final String albumId;
    final long takenAt;
    double order;
    int status;
    boolean pending = true;
    long generation;

    Photo(long id, String name, String album, long takenAt) {
        this(id,name,album,takenAt,null);
    }

    Photo(long id, String name, String album, long takenAt,String albumId) {
        this.id = id;
        this.name = name == null ? "照片" : name;
        this.album = album == null ? "相册" : album;
        this.albumId=albumId==null?"name:"+this.album:albumId;
        this.takenAt = takenAt;
    }

    Uri uri() {
        return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
    }
}
