package com.wizaaa.photodrift;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class AlbumGroupsTest {
    @Test public void sameNameInDifferentBucketsStaysSeparate(){
        List<AlbumGroups.Album> albums=AlbumGroups.from(List.of(new Photo(1,"a","Camera",0,"1"),new Photo(2,"b","Camera",0,"2")));
        assertEquals(2,albums.size());assertNotEquals(albums.get(0).id,albums.get(1).id);
    }
    @Test public void favoritesCanBeReviewedButRecycleStatesCannot(){
        Photo favorite=new Photo(1,"a","Screenshots",0,"1");favorite.status=2;favorite.pending=false;
        Photo queued=new Photo(2,"b","Screenshots",0,"1");queued.status=5;
        Photo trashed=new Photo(3,"c","Screenshots",0,"1");trashed.status=3;
        List<AlbumGroups.Album> albums=AlbumGroups.from(List.of(favorite,queued,trashed));
        assertEquals(List.of(1L),albums.get(0).ids);assertEquals(2,favorite.status);assertFalse(favorite.pending);
    }
    @Test public void largestAlbumComesFirstAndFallbackNameIsStable(){
        List<AlbumGroups.Album> albums=AlbumGroups.from(List.of(new Photo(1,"a",null,0),new Photo(2,"b","Camera",0,"2"),new Photo(3,"c","Camera",0,"2")));
        assertEquals("2",albums.get(0).id);assertEquals("相册",albums.get(1).name);assertEquals("name:相册",albums.get(1).id);
    }
}
