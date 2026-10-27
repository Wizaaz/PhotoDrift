package com.wizaaa.photodrift;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Album identities come from MediaStore buckets, not display names. */
final class AlbumGroups {
    static final class Album {
        final String id,name;
        final List<Long> ids=new ArrayList<>();
        Album(String id,String name){this.id=id;this.name=name;}
    }
    static List<Album> from(List<Photo> photos){
        Map<String,Album> grouped=new LinkedHashMap<>();
        for(Photo photo:photos){
            if(photo.status==3||SwipeDecision.queued(photo.status))continue;
            Album album=grouped.get(photo.albumId);
            if(album==null){album=new Album(photo.albumId,photo.album);grouped.put(photo.albumId,album);}
            album.ids.add(photo.id);
        }
        List<Album> result=new ArrayList<>(grouped.values());Collator order=Collator.getInstance(Locale.CHINA);
        result.sort((a,b)->{int count=Integer.compare(b.ids.size(),a.ids.size());return count!=0?count:order.compare(a.name,b.name);});return result;
    }
}
