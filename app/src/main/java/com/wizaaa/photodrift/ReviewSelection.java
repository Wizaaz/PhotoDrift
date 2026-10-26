package com.wizaaa.photodrift;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** A date range includes the entire end date; queueing never erases favorite/recycle state. */
final class ReviewSelection {
    private final Set<Long> ids;
    private final long start,endExclusive;
    ReviewSelection(long start,long endExclusive){this.start=start;this.endExclusive=endExclusive;ids=null;}
    ReviewSelection(Collection<Long> ids){this.ids=new HashSet<>(ids);start=endExclusive=0;}
    boolean includes(Photo photo){return photo.status!=3&&!SwipeDecision.queued(photo.status)
            &&(ids!=null?ids.contains(photo.id):photo.takenAt>=start&&photo.takenAt<endExclusive);}
}
