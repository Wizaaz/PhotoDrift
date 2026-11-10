package com.wizaaa.photodrift;

import java.util.ArrayList;
import java.util.OptionalLong;
import java.util.function.LongPredicate;

/** Actual review visits, independent of whether a photo is still in the pending queue. */
final class ReviewHistory {
    static final long END = -1;
    private final ArrayList<Long> visits = new ArrayList<>();
    private int position = -1;

    void clear() { visits.clear(); position = -1; }

    boolean isCurrent(long id) {
        return position >= 0 && visits.get(position) == id;
    }

    void show(long id) {
        if (isCurrent(id)) return;
        clear(); visits.add(id); position = 0;
    }

    OptionalLong neighbor(int direction, LongPredicate available) {
        for (int i = position + direction; i >= 0 && i < visits.size(); i += direction) {
            long id = visits.get(i);
            if (id == END) {
                if (direction > 0 && i == visits.size() - 1) return OptionalLong.of(END);
            } else if (available.test(id)) return OptionalLong.of(id);
        }
        return OptionalLong.empty();
    }

    void backTo(long id) {
        for (int i = position - 1; i >= 0; i--) {
            if (visits.get(i) == id) { position = i; return; }
        }
        // Browsing older photos for the first time inserts them before the current visit.
        if (position < 0) { show(id); return; }
        visits.add(position, id);
    }

    void forwardTo(long id) {
        for (int i = position + 1; i < visits.size(); i++) {
            if (visits.get(i) == id) { position = i; return; }
        }
        while (visits.size() > position + 1) visits.remove(visits.size() - 1);
        visits.add(id); position = visits.size() - 1;
    }

    long[] snapshot() {
        long[] result = new long[visits.size()];
        for (int i = 0; i < result.length; i++) result[i] = visits.get(i);
        return result;
    }

    int position() { return position; }

    void restore(long[] ids, int cursor) {
        clear();
        if (ids == null || cursor < 0 || cursor >= ids.length) return;
        for (long id : ids) visits.add(id);
        position = cursor;
    }
}
