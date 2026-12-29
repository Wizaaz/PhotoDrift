package com.wizaaa.photodrift;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import android.util.Size;
import androidx.exifinterface.media.ExifInterface;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;

/** Screen-sized source decoding. Provider thumbnails are a recovery path, never the quality target. */
final class PhotoPreview {
    static Bitmap load(ContentResolver resolver, Uri uri, Size viewport) {
        if (Thread.currentThread().isInterrupted()) return null;
        try {
            return decode(resolver, uri, viewport);
        } catch (IOException | RuntimeException | OutOfMemoryError failure) {
            if (shouldStop(failure)) return null;
            return thumbnail(resolver, uri, viewport, null, incomplete(failure));
        }
    }

    static Bitmap thumbnail(ContentResolver resolver, Uri uri, Size size, CancellationSignal signal) {
        return thumbnail(resolver, uri, size, signal, false);
    }

    private static Bitmap thumbnail(ContentResolver resolver, Uri uri, Size viewport,
                                    CancellationSignal signal, boolean truncated) {
        if (Thread.currentThread().isInterrupted() || (signal != null && signal.isCanceled())) return null;
        try {
            Bitmap thumbnail = resolver.loadThumbnail(uri, viewport, signal);
            if (thumbnail != null) {
                thumbnail.prepareToDraw();
                return thumbnail;
            }
        } catch (IOException | RuntimeException | OutOfMemoryError failure) {
            if (shouldStop(failure) || incomplete(failure)) return null;
        }
        // BitmapFactory may silently fill missing rows on a truncated source.
        if (truncated || Thread.currentThread().isInterrupted() || (signal != null && signal.isCanceled())) return null;
        try {
            return decodeStream(resolver, uri, viewport);
        } catch (InterruptedIOException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException | RuntimeException | OutOfMemoryError failure) {
            return null;
        }
    }

    private static boolean incomplete(Throwable failure) {
        return failure instanceof ImageDecoder.DecodeException error
                && error.getError() == ImageDecoder.DecodeException.SOURCE_INCOMPLETE;
    }

    private static boolean shouldStop(Throwable failure) {
        if (failure instanceof InterruptedIOException || failure.getCause() instanceof InterruptedIOException)
            Thread.currentThread().interrupt();
        return Thread.currentThread().isInterrupted() || failure instanceof OperationCanceledException
                || failure instanceof SecurityException;
    }

    private static double scaleToFit(int width, int height, Size viewport) {
        double scale = Math.min(1, Math.min(viewport.getWidth() / (double) width,
                viewport.getHeight() / (double) height));
        double budget = Math.min(6_000_000, Runtime.getRuntime().maxMemory() / 40.0);
        return Math.min(scale, Math.sqrt(budget / ((double) width * height)));
    }

    static Bitmap decode(ContentResolver resolver, Uri uri, Size viewport) throws IOException {
        Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri), (decoder, info, source) -> {
            Size original = info.getSize();
            double scale = scaleToFit(original.getWidth(), original.getHeight(), viewport);
            decoder.setTargetSize(Math.max(1, (int) Math.ceil(original.getWidth() * scale)),
                    Math.max(1, (int) Math.ceil(original.getHeight() * scale)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        bitmap.prepareToDraw();
        return bitmap;
    }

    // Some providers can stream the original even when typed image and thumbnail requests fail.
    // Reopen for each pass because a provider may return a non-seekable pipe.
    static Bitmap decodeStream(ContentResolver resolver, Uri uri, Size viewport) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, options);
        }
        if (options.outWidth <= 0 || options.outHeight <= 0 || Thread.currentThread().isInterrupted()) return null;

        int rotation = 0;
        boolean flipped = false;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in != null) {
                ExifInterface exif = new ExifInterface(in);
                rotation = exif.getRotationDegrees();
                flipped = exif.isFlipped();
            }
        } catch (IOException | RuntimeException failure) {
            if (shouldStop(failure)) return null;
            // Unsupported metadata should not prevent decoding valid pixels.
        }
        if (Thread.currentThread().isInterrupted()) return null;
        boolean swap = rotation % 180 != 0;
        double scale = scaleToFit(swap ? options.outHeight : options.outWidth,
                swap ? options.outWidth : options.outHeight, viewport);
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (options.inSampleSize * scale < 1 && options.inSampleSize < (1 << 30)) options.inSampleSize *= 2;
        Bitmap bitmap;
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) return null;
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) return null;
        if (flipped || rotation != 0) {
            Matrix transform = new Matrix();
            if (flipped) transform.setScale(-1, 1);
            transform.postRotate(rotation);
            Bitmap oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), transform, true);
            if (oriented != bitmap) bitmap.recycle();
            bitmap = oriented;
        }
        bitmap.prepareToDraw();
        return bitmap;
    }
}
