package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowInsets;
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
                test.runOnMainSync(()->laidOut[0]=view(target,"canvas").getWidth()>0&&view(target,"root").getRootWindowInsets()!=null);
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
            test.runOnMainSync(()->{
                View card=view(target,"canvas");
                ((ImageView)view(target,"image")).setImageDrawable(null);
                card.setBackgroundColor(probe);card.setVisibility(View.VISIBLE);
                card.setAlpha(1);card.setScaleX(1);card.setScaleY(1);card.setTranslationZ(30);
                int[] position=new int[2];card.getLocationOnScreen(position);
                card.setTranslationY(card.getTranslationY()+size[1]-navigation[0]/2f-position[1]-card.getHeight()/2f);
            });
            test.waitForIdleSync();SystemClock.sleep(150);
            Bitmap crossing=test.getUiAutomation().takeScreenshot();
            try {
                if(navigation[1]==0)require(near(crossing.getPixel(size[0]/2-100,size[1]-navigation[0]/2),probe),"photo pixels render behind the gesture handle without a fixed bottom strip");
                save(test,crossing,"navigation-photo-crossing.png");
            } finally {crossing.recycle();}
            result.putString("stream","system bar checks passed; navigationInset="+navigation[0]+"; threeButton="+(navigation[1]>0)+"\n");code=Activity.RESULT_OK;
        } catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally {if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}}
        test.finish(code,result);
    }
    private static View view(Activity activity,String name){try{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return (View)field.get(activity);}catch(Exception e){throw new RuntimeException(e);}}
    private static boolean near(int actual,int expected){return Math.abs(((actual>>16)&255)-((expected>>16)&255))<3&&Math.abs(((actual>>8)&255)-((expected>>8)&255))<3&&Math.abs((actual&255)-(expected&255))<3;}
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void save(Instrumentation test,Bitmap bitmap,String name)throws Exception{try(FileOutputStream out=new FileOutputStream(new File(test.getTargetContext().getExternalFilesDir(null),name))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}}
}
