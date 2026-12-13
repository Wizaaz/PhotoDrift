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

/** Check the rendered dock shadow and photo across the system navigation boundary. */
final class SystemBarsChecks {
    static void run(Instrumentation test) {
        Activity activity=null;Bundle result=new Bundle();int code=Activity.RESULT_CANCELED;
        try {
            activity=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity target=activity;
            long deadline=SystemClock.uptimeMillis()+30000;
            boolean[] laidOut={false};
            while(!laidOut[0]&&SystemClock.uptimeMillis()<deadline){
                test.runOnMainSync(()->laidOut[0]=!flag(target,"busy")
                        &&view(target,"canvas").getWidth()>0&&view(target,"root").getRootWindowInsets()!=null
                        &&view(target,"flutterDock").getAlpha()==1);
                SystemClock.sleep(30);
            }
            require(laidOut[0],"review stage laid out");
            int[] navigation=new int[2],size=new int[2],status=new int[1];
            test.runOnMainSync(()->{
                View root=view(target,"root"),deck=view(target,"deck"),controls=view(target,"actionBar");
                Insets bars=root.getRootWindowInsets().getInsets(WindowInsets.Type.navigationBars());
                navigation[0]=bars.bottom;
                navigation[1]=root.getRootWindowInsets().getInsets(WindowInsets.Type.tappableElement()).bottom;
                status[0]=root.getRootWindowInsets().getInsets(WindowInsets.Type.statusBars()|WindowInsets.Type.displayCutout()).top;
                size[0]=root.getRootView().getWidth();size[1]=root.getRootView().getHeight();
                int[] position=new int[2];deck.getLocationOnScreen(position);
                require(position[1]==0,"photo stage starts at the top of the window");
                require(position[1]+deck.getHeight()==size[1],"photo stage extends through the system navigation area");
                controls.getLocationOnScreen(position);
                require(position[1]+controls.getHeight()<=size[1]-bars.bottom,"buttons remain above the system gesture area");
                View dock=view(target,"flutterDock");
                dock.getLocationOnScreen(position);
                require(position[1]+dock.getHeight()==size[1],"Flutter dock can draw through the system navigation area");
            });
            require(navigation[0]>0,"system navigation bar is visible");
            int background=target.getColor(R.color.canvas);
            test.waitForIdleSync();
            Bitmap resting=test.getUiAutomation().takeScreenshot();
            try {
                if(navigation[1]==0)requireContinuousEdge(resting,navigation[0],background);
                save(test,resting,"navigation-resting.png");
            } finally {resting.recycle();}
            final int probe=0xFF21789C;
            SwipeCard[] sampleCard={null};
            int[] probePosition={0,0};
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
                    card.getLocationOnScreen(position);
                    probePosition[0]=position[0]+card.getWidth()/2;
                    probePosition[1]=position[1]+card.getHeight()/16;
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
                if(near(crossing.getPixel(probePosition[0],probePosition[1]),probe))break;
                SystemClock.sleep(60);
            } while(SystemClock.uptimeMillis()<frameDeadline);
            try {
                save(test,crossing,"navigation-photo-crossing.png");
                require(near(crossing.getPixel(probePosition[0],probePosition[1]),probe),
                        "sample photo is visible above the system bar");
                if(navigation[1]==0) {
                    requireContinuousEdge(crossing,navigation[0],background);
                    int pixel=crossing.getPixel(size[0]/2,size[1]-4);
                    require(channelDifference(pixel,probe)<20,
                            "photo still shows below the system handle: "+Integer.toHexString(pixel));
                }
            } finally {crossing.recycle();}
            int[] statusProbe = new int[3];
            test.runOnMainSync(() -> {
                PhotoStage deck = (PhotoStage) view(target, "deck");
                SwipeCard card = sampleCard[0];
                int[] position = new int[2];
                deck.getLocationOnScreen(position);
                card.setTranslationY(status[0] - card.getTop() - card.getHeight() / 2f);
                int edge = position[1] + status[0];
                int margin = Math.round(3 * deck.getResources().getDisplayMetrics().density);
                statusProbe[0] = position[0] + Math.round(deck.getWidth() * .44f);
                statusProbe[1] = edge - margin;
                statusProbe[2] = edge + margin;
            });
            Bitmap topCrossing = null;
            long topDeadline = SystemClock.uptimeMillis() + 2500;
            do {
                if (topCrossing != null) topCrossing.recycle();
                topCrossing = test.getUiAutomation().takeScreenshot();
                if (near(topCrossing.getPixel(statusProbe[0], statusProbe[2]), probe)) break;
                SystemClock.sleep(60);
            } while (SystemClock.uptimeMillis() < topDeadline);
            try {
                save(test, topCrossing, "status-bar-photo-crossing.png");
                require(near(topCrossing.getPixel(statusProbe[0], statusProbe[2]), probe),
                        "moving photo is visible below the status bar");
                require(near(topCrossing.getPixel(statusProbe[0], statusProbe[1]), probe),
                        "moving photo continues behind the status bar without a seam");
            } finally { topCrossing.recycle(); }
            result.putString("stream","status and navigation bar checks passed; navigationInset="+navigation[0]+"; threeButton="+(navigation[1]>0)+"\n");code=Activity.RESULT_OK;
        } catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally {if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}}
        test.finish(code,result);
    }
    private static View view(Activity activity,String name){try{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return (View)field.get(activity);}catch(Exception e){throw new RuntimeException(e);}}
    private static boolean flag(Activity activity,String name){try{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return field.getBoolean(activity);}catch(Exception e){throw new RuntimeException(e);}}
    private static void requireContinuousEdge(Bitmap screenshot,int inset,int background) {
        int width=screenshot.getWidth(),height=screenshot.getHeight();
        int edge=height-inset;
        // Sample beside the pill's rounded ends, where only its shadow crosses the inset.
        for(int x:new int[]{width/12,11*width/12}) {
            int above=screenshot.getPixel(x,edge-1),below=screenshot.getPixel(x,edge+1);
            require(channelDifference(above,below)<=3,
                    "visible seam at x="+x+": "+Integer.toHexString(above)+" / "+Integer.toHexString(below));
        }
        require(near(screenshot.getPixel(width/20,height-4),background),
                "empty area behind the system handle uses the page background");
    }
    private static int channelDifference(int a,int b) {
        return Math.max(Math.abs(((a>>16)&255)-((b>>16)&255)),
                Math.max(Math.abs(((a>>8)&255)-((b>>8)&255)),Math.abs((a&255)-(b&255))));
    }
    private static boolean near(int actual,int expected){return channelDifference(actual,expected)<3;}
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void save(Instrumentation test,Bitmap bitmap,String name)throws Exception{try(FileOutputStream out=new FileOutputStream(new File(test.getTargetContext().getExternalFilesDir(null),name))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}}
}
