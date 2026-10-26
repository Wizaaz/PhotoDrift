package com.wizaaa.photodrift;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class ReviewSelectionTest {
    @Test public void rangeIncludesStartAndLastMomentButExcludesNextDay(){
        ReviewSelection range=new ReviewSelection(1000,2000);
        assertTrue(range.includes(new Photo(1,"a","b",1000)));
        assertTrue(range.includes(new Photo(1,"a","b",1999)));
        assertFalse(range.includes(new Photo(1,"a","b",999)));
        assertFalse(range.includes(new Photo(1,"a","b",2000)));
    }
    @Test public void dateRequeueKeepsFavoriteAndExcludesRecycling(){
        ReviewSelection range=new ReviewSelection(1000,2000);Photo photo=new Photo(1,"a","b",1500);
        photo.status=2;photo.pending=false;assertTrue(range.includes(photo));assertEquals(2,photo.status);
        for(int status:new int[]{3,4,5}){photo.status=status;assertFalse(range.includes(photo));}
    }
    @Test public void pickerSelectionUsesMediaIdAndDoesNotSelectNeighbors(){
        ReviewSelection chosen=new ReviewSelection(List.of(7L,9L));assertTrue(chosen.includes(new Photo(7,"a","b",0)));assertFalse(chosen.includes(new Photo(8,"a","b",0)));
    }
}
