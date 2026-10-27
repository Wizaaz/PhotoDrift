package com.wizaaa.photodrift;

import android.graphics.Bitmap;
import android.net.Uri;
import java.lang.ref.WeakReference;

/** In-process handoff only. No bitmap copies, binder payloads or retained full-size photo. */
final class ViewerPreview {
    private static Uri offered;
    private static WeakReference<Bitmap> bitmap=new WeakReference<>(null);
    static void offer(Uri uri,Bitmap value){offered=uri;bitmap=new WeakReference<>(value);}
    static Bitmap take(Uri uri){Bitmap value=uri.equals(offered)?bitmap.get():null;offered=null;bitmap.clear();return value!=null&&!value.isRecycled()?value:null;}
}
