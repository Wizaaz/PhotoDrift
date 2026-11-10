package com.wizaaa.photodrift;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

/** Rebuilt only when the library or a photo's status changes, not for every UI lookup. */
final class PhotoSummary {
    final List<Photo> favorites = new ArrayList<>();
    final List<Photo> queued = new ArrayList<>();
    final Map<Long,Photo> byId = new HashMap<>();
    final int reviewed;

    PhotoSummary(List<Photo> photos) {
        int count = 0;
        for (Photo photo : photos) {
            byId.put(photo.id,photo);
            if (!photo.pending) count++;
            if (photo.status == 2) favorites.add(photo);
            if (SwipeDecision.queued(photo.status)) queued.add(photo);
        }
        reviewed = count;
    }
}
