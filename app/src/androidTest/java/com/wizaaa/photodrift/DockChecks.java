package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;

/** Pixel and layout regressions for continuous photo space and local action contours. */
final class DockChecks {
    static void run(Instrumentation test){
        Activity activity=null;Bundle result=new Bundle();int code=Activity.RESULT_CANCELED;int checks=0;
        try{
            activity=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity target=activity;long deadline=SystemClock.uptimeMillis()+12000;boolean[] ready={false};
            while(!ready[0]&&SystemClock.uptimeMillis()<deadline){test.runOnMainSync(()->{try{ready[0]=!field("busy").getBoolean(target)&&!((java.util.List<?>)field("photos").get(target)).isEmpty();}catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(40);}
            if(!ready[0])throw new AssertionError("library not ready");
            test.runOnMainSync(()->{try{
                @SuppressWarnings("unchecked") java.util.List<Photo> library=(java.util.List<Photo>)field("photos").get(target);int chosen=-1;for(int i=0;i<library.size();i++)if(library.get(i).status!=3&&!SwipeDecision.queued(library.get(i).status)){chosen=i;break;}
                if(chosen<0)throw new AssertionError("no eligible synthetic photo");field("current").setInt(target,chosen);field("favoritesMode").setBoolean(target,false);field("trashMode").setBoolean(target,false);
                java.lang.reflect.Method render=MainActivity.class.getDeclaredMethod("render");render.setAccessible(true);render.invoke(target);
            }catch(Exception e){throw new RuntimeException(e);}});
            ready[0]=false;deadline=SystemClock.uptimeMillis()+12000;
            while(!ready[0]&&SystemClock.uptimeMillis()<deadline){test.runOnMainSync(()->{try{ready[0]=field("photoAvailable").getBoolean(target);}catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(40);}
            if(!ready[0])throw new AssertionError("photo not ready");SystemClock.sleep(400);test.waitForIdleSync();
            ActionDock dock=(ActionDock)field("actions").get(target);SwipeCard card=(SwipeCard)field("canvas").get(target);
            View stage=(View)field("deck").get(target);android.widget.FrameLayout root=(android.widget.FrameLayout)field("root").get(target);ImageView image=(ImageView)field("image").get(target);
            File folder=new File(test.getTargetContext().getExternalFilesDir(null),"qa");if(!folder.isDirectory()&&!folder.mkdirs())throw new AssertionError("export directory");
            int[] pixel={0};Bitmap[] captured={null};int[] sample={0,0};
            test.runOnMainSync(()->{
                Drawable original=image.getDrawable();float y=card.getTranslationY();
                Bitmap solid=Bitmap.createBitmap(400,600,Bitmap.Config.ARGB_8888);solid.eraseColor(0xFF18D6B0);
                image.setImageBitmap(solid);sample[0]=root.getWidth()/2;sample[1]=((View)dock.getParent()).getTop()+Math.round(4*target.getResources().getDisplayMetrics().density);
                card.setTranslationY(sample[1]-(stage.getTop()+card.getTop()+card.getHeight()/2f));
                captured[0]=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);root.draw(new Canvas(captured[0]));
                pixel[0]=captured[0].getPixel(sample[0],sample[1]);image.setImageDrawable(original);card.setTranslationY(y);solid.recycle();
            });
            try(FileOutputStream out=new FileOutputStream(new File(folder,"photo-crosses-footer.png"))){captured[0].compress(Bitmap.CompressFormat.PNG,100,out);}captured[0].recycle();
            if(Math.abs(Color.green(pixel[0])-214)>12||Math.abs(Color.red(pixel[0])-24)>12)throw new AssertionError("photo clipped at footer: "+Integer.toHexString(pixel[0]));checks++;
            long start=SystemClock.uptimeMillis();
            test.runOnMainSync(()->{MotionEvent down=MotionEvent.obtain(start,start,MotionEvent.ACTION_DOWN,200,300,0);card.onTouchEvent(down);down.recycle();MotionEvent move=MotionEvent.obtain(start,start+100,MotionEvent.ACTION_MOVE,520,300,0);card.onTouchEvent(move);move.recycle();});
            View preview=(View)field("backCard").get(target);
            if(preview.getVisibility()==View.VISIBLE&&preview.getAlpha()>.05f)throw new AssertionError("horizontal decision reveals an unrelated photo strip");checks++;
            test.runOnMainSync(()->{MotionEvent cancel=MotionEvent.obtain(start,start+150,MotionEvent.ACTION_CANCEL,520,300,0);card.onTouchEvent(cancel);cancel.recycle();});SystemClock.sleep(600);
            test.runOnMainSync(()->{for(int i=0;i<dock.getChildCount();i++)dock.getChildAt(i).setEnabled(true);dock.feedback("down",1);});SystemClock.sleep(500);
            float[] before={0},immediate={0},moving={0};
            Field center=ActionDock.class.getDeclaredField("center");center.setAccessible(true);
            test.runOnMainSync(()->{try{before[0]=center.getFloat(dock);dock.feedback("up",1);immediate[0]=center.getFloat(dock);}catch(Exception e){throw new RuntimeException(e);}});
            if(Math.abs(immediate[0]-before[0])>1)throw new AssertionError("selection teleports on direction change");checks++;
            SystemClock.sleep(150);test.runOnMainSync(()->{try{moving[0]=center.getFloat(dock);}catch(Exception e){throw new RuntimeException(e);}});
            if(moving[0]-before[0]<4)throw new AssertionError("selection did not spring toward the new action");checks++;
            SystemClock.sleep(450);test.runOnMainSync(()->{captured[0]=Bitmap.createBitmap(dock.getWidth(),dock.getHeight(),Bitmap.Config.ARGB_8888);dock.draw(new Canvas(captured[0]));});
            try(FileOutputStream out=new FileOutputStream(new File(folder,"shared-dock.png"))){captured[0].compress(Bitmap.CompressFormat.PNG,100,out);}captured[0].recycle();
            test.runOnMainSync(()->dock.feedback("right",0));SystemClock.sleep(650);
            Bitmap idle=capture(test,dock);PhotoActionButton recycle=null,favorite=null;
            for(int i=0;i<dock.getChildCount();i++){PhotoActionButton item=(PhotoActionButton)dock.getChildAt(i);if(item.direction.equals("right"))recycle=item;if(item.direction.equals("left"))favorite=item;}
            if(recycle==null||favorite==null)throw new AssertionError("decision actions missing");
            int cx=recycle.getLeft()+recycle.getWidth()/2,cy=recycle.getTop()+recycle.getHeight()/2,diagonal=dp(target,24),rim=dp(target,29);
            test.runOnMainSync(()->dock.feedback("right",1));SystemClock.sleep(500);Bitmap active=capture(test,dock);
            for(int x:new int[]{-1,1})for(int y:new int[]{-1,1}){if(Color.alpha(active.getPixel(cx+x*diagonal,cy+y*diagonal))>4)throw new AssertionError("rectangular feedback remains outside the circular contour");checks++;}
            if(Color.alpha(idle.getPixel(cx+rim,cy))>4||Color.alpha(active.getPixel(cx+rim,cy))<200)throw new AssertionError("the circular surface did not expand at its own edge");checks++;
            int fx=favorite.getLeft()+favorite.getWidth()/2,fy=favorite.getTop()+favorite.getHeight()/2;
            if(Color.alpha(active.getPixel(fx+rim,fy))>4)throw new AssertionError("feedback expands an unrelated action");checks++;
            try(FileOutputStream out=new FileOutputStream(new File(folder,"circular-feedback.png"))){active.compress(Bitmap.CompressFormat.PNG,100,out);}idle.recycle();active.recycle();
            test.runOnMainSync(()->dock.feedback("right",0));SystemClock.sleep(650);Bitmap settled=capture(test,dock);
            if(Color.alpha(settled.getPixel(cx+rim,cy))>4)throw new AssertionError("cancel leaves an extra outer contour");checks++;settled.recycle();
            int[] layouts={0};android.view.ViewTreeObserver.OnGlobalLayoutListener observer=()->layouts[0]++;
            test.runOnMainSync(()->dock.getRootView().getViewTreeObserver().addOnGlobalLayoutListener(observer));
            for(String direction:new String[]{"right","left","up","down"}){test.runOnMainSync(()->dock.feedback(direction,1));SystemClock.sleep(90);}
            test.runOnMainSync(()->dock.feedback("",0));SystemClock.sleep(650);test.runOnMainSync(()->dock.getRootView().getViewTreeObserver().removeOnGlobalLayoutListener(observer));
            if(layouts[0]!=0)throw new AssertionError("contour feedback causes layout traversal");checks++;
            result.putString("stream",checks+" dock/contour checks passed; circular expansion; transparent diagonals; cancellation; zero feedback layouts; photo crosses footer\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}}
        test.finish(code,result);
    }
    private static Field field(String name)throws Exception{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return field;}
    private static int dp(Activity activity,float value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private static Bitmap capture(Instrumentation test,View view){Bitmap[] image={null};test.runOnMainSync(()->{image[0]=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);view.draw(new Canvas(image[0]));});return image[0];}
}
