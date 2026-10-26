package com.wizaaa.photodrift;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.util.Size;
import java.io.IOException;

/** Screen-sized source decoding. Provider thumbnails are a recovery path, never the quality target. */
final class PhotoPreview {
    static Bitmap decode(ContentResolver resolver, Uri uri, Size viewport) throws IOException {
        Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri), (decoder, info, source) -> {
            Size original = info.getSize();
            double scale = Math.min(1, Math.min(viewport.getWidth() / (double) original.getWidth(),
                    viewport.getHeight() / (double) original.getHeight()));
            double pixels = (double) original.getWidth() * original.getHeight();
            double budget = Math.min(6_000_000, Runtime.getRuntime().maxMemory() / 40.0);
            scale = Math.min(scale, Math.sqrt(budget / pixels));
            decoder.setTargetSize(Math.max(1, (int) Math.ceil(original.getWidth() * scale)),
                    Math.max(1, (int) Math.ceil(original.getHeight() * scale)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        bitmap.prepareToDraw();
        return bitmap;
    }
}
