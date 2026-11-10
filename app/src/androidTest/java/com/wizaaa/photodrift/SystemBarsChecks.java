package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;

/** Render a photo across the navigation area, rather than just checking window flags. */
final class SystemBarsChecks {
    static void run(Instrumentation test) {
        Activity activity=null;Bundle result=new Bundle();int code=Activity.RESULT_CANCELED;
        try {
            activity=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity target=activity;
            long deadline=SystemClock.uptimeMillis()+30000;
            boolean[] laidOut={false};
            while(!laidOut[0]&&SystemClock.uptimeMillis()<deadline){
                test.runOnMainSync(()->laidOut[0]=!flag(target,"busy")&&view(target,"canvas").getWidth()>0&&view(target,"root").getRootWindowInsets()!=null);
                SystemClock.sleep(30);
            }
            require(laidOut[0],"review stage laid out");
            int[] navigation=new int[2],size=new int[2];
            test.runOnMainSync(()->{
                View root=view(target,"root"),deck=view(target,"deck"),controls=view(target,"actionBar");
                Insets bars=root.getRootWindowInsets().getInsets(WindowInsets.Type.navigationBars());
                navigation[0]=bars.bottom;
                navigation[1]=root.getRootWindowInsets().getInsets(WindowInsets.Type.tappableElement()).bottom;
                size[0]=root.getRootView().getWidth();size[1]=root.getRootView().getHeight();
                int[] position=new int[2];deck.getLocationOnScreen(position);
                require(position[1]+deck.getHeight()==size[1],"photo stage extends through the system navigation area");
                controls.getLocationOnScreen(position);
                require(position[1]+controls.getHeight()<=size[1]-bars.bottom,"buttons remain above the system gesture area");
            });
            require(navigation[0]>0,"system navigation bar is visible");
            test.waitForIdleSync();
            Bitmap resting=test.getUiAutomation().takeScreenshot();
            try {
                if(navigation[1]==0)require(near(resting.getPixel(resting.getWidth()/4,resting.getHeight()-4),0xFFFFFFFF),"light page remains pure white through the gesture area");
                save(test,resting,"navigation-resting.png");
            } finally {resting.recycle();}
            final int probe=0xFF21789C;
            SwipeCard[] sampleCard={null};
            test.runOnMainSync(()->{
                // An independent photo in the real stage keeps the probe deterministic even
                // when the existing review batch is complete or a thumbnail finishes loading.
                FrameLayout deck=(FrameLayout)view(target,"deck");
                SwipeCard card=new SwipeCard(target);
                ImageView image=new ImageView(target);
                Bitmap sample=Bitmap.createBitmap(400,300,Bitmap.Config.ARGB_8888);
                sample.eraseColor(probe);
                image.setImageBitmap(sample);
                image.setScaleType(ImageView.ScaleType.FIT_XY);
                card.addView(image,new FrameLayout.LayoutParams(-1,-1));
                int width=deck.getWidth()*2/3,height=width*3/4;
                deck.addView(card,new FrameLayout.LayoutParams(width,height,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
                card.setTranslationZ(30);
                sampleCard[0]=card;
            });
            boolean[] positioned={false};
            long layoutDeadline=SystemClock.uptimeMillis()+5000;
            while(!positioned[0]&&SystemClock.uptimeMillis()<layoutDeadline) {
                test.runOnMainSync(()->{
                    SwipeCard card=sampleCard[0];
                    if(card.getHeight()==0)return;
                    int[] position=new int[2];card.getLocationOnScreen(position);
                    card.setTranslationY(size[1]-navigation[0]/2f-position[1]-card.getHeight()/2f);
                    view(target,"root").invalidate();
                    positioned[0]=true;
                });
                SystemClock.sleep(30);
            }
            require(positioned[0],"sample photo laid out");
            Bitmap crossing=null;
            long frameDeadline=SystemClock.uptimeMillis()+2500;
            do {
                if(crossing!=null)crossing.recycle();
                crossing=test.getUiAutomation().takeScreenshot();
                if(navigation[1]>0||near(crossing.getPixel(size[0]/2,size[1]-4),probe))break;
                SystemClock.sleep(60);
            } while(SystemClock.uptimeMillis()<frameDeadline);
            try {
                save(test,crossing,"navigation-photo-crossing.png");
                // Sample below the system-drawn handle; its width varies with display density.
                int actual=crossing.getPixel(size[0]/2,size[1]-4);
                if(navigation[1]==0)require(near(actual,probe),"photo pixels render through the gesture area; pixel="+Integer.toHexString(actual));
            } finally {crossing.recycle();}
            result.putString("stream","system bar checks passed; navigationInset="+navigation[0]+"; threeButton="+(navigation[1]>0)+"\n");code=Activity.RESULT_OK;
        } catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally {if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}}
        test.finish(code,result);
    }
    private static View view(Activity activity,String name){try{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return (View)field.get(activity);}catch(Exception e){throw new RuntimeException(e);}}
    private static boolean flag(Activity activity,String name){try{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return field.getBoolean(activity);}catch(Exception e){throw new RuntimeException(e);}}
    private static boolean near(int actual,int expected){return Math.abs(((actual>>16)&255)-((expected>>16)&255))<3&&Math.abs(((actual>>8)&255)-((expected>>8)&255))<3&&Math.abs((actual&255)-(expected&255))<3;}
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void save(Instrumentation test,Bitmap bitmap,String name)throws Exception{try(FileOutputStream out=new FileOutputStream(new File(test.getTargetContext().getExternalFilesDir(null),name))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}}
}
