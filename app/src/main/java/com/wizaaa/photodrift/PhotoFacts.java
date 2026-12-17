package com.wizaaa.photodrift;

import android.content.ContentResolver;
import android.database.Cursor;
import android.provider.MediaStore.Images.Media;
import androidx.exifinterface.media.ExifInterface;
import java.io.IOException;
import java.io.InputStream;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

record PhotoFacts(String date, String camera, String aperture, String shutter, String iso,
                  String resolution, String size) {
    private static final String NONE = "—";

    static PhotoFacts read(ContentResolver resolver, Photo photo) {
        long taken = 0, bytes = 0;
        int width = 0, height = 0;
        String[] projection = {Media.DATE_TAKEN, Media.WIDTH, Media.HEIGHT, Media.SIZE};
        try (Cursor row = resolver.query(photo.uri(), projection, null, null, null)) {
            if (row != null && row.moveToFirst()) {
                taken = row.getLong(0);
                width = row.getInt(1);
                height = row.getInt(2);
                bytes = row.getLong(3);
            }
        } catch (RuntimeException ignored) { /* Metadata access can change independently. */ }
        String camera = NONE;
        int sensitivity = 0;
        double aperture = 0, seconds = 0;
        String original = null;
        try (InputStream stream = resolver.openInputStream(photo.uri())) {
            if (stream != null) {
                ExifInterface exif = new ExifInterface(stream);
                String model = exif.getAttribute(ExifInterface.TAG_MODEL);
                if (model != null && !model.trim().isEmpty()) camera = model.trim();
                sensitivity = exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0);
                aperture = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0);
                seconds = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0);
                original = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
                if (width <= 0) width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0);
                if (height <= 0) height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0);
            }
        } catch (IOException | RuntimeException ignored) { /* Some formats contain no camera data. */ }
        String date = taken > 0 ? new SimpleDateFormat("yyyy.MM.dd   HH:mm", Locale.CHINA)
                .format(new Date(taken)) : NONE;
        if (original != null && original.matches("[1-9]\\d{3}:\\d{2}:\\d{2} \\d{2}:\\d{2}:\\d{2}"))
            date = original.substring(0, 10).replace(':', '.') + "   " + original.substring(11, 16);
        DecimalFormat number = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
        String exposure = NONE;
        if (seconds > 0 && Double.isFinite(seconds)) exposure = seconds < .5
                ? "1/" + Math.round(1 / seconds) + " s" : number.format(seconds) + " s";
        String size = bytes <= 0 ? NONE : bytes >= 1_000_000 ? number.format(bytes / 1e6) + " MB"
                : bytes >= 1000 ? number.format(bytes / 1e3) + " KB" : bytes + " B";
        return new PhotoFacts(date, camera, aperture > 0 && Double.isFinite(aperture)
                ? "ƒ/" + number.format(aperture) : NONE, exposure,
                sensitivity > 0 ? String.valueOf(sensitivity) : NONE,
                width > 0 && height > 0 ? width + " × " + height : NONE, size);
    }
}
