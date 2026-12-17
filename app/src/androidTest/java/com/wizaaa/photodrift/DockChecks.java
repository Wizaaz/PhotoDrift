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
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;

/** Pixel and layout regressions for continuous photo space and the transient swipe cue. */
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
            View cue=(View)field("swipeCue").get(target);SwipeCard card=(SwipeCard)field("canvas").get(target);
            View stage=(View)field("deck").get(target);android.widget.FrameLayout root=(android.widget.FrameLayout)field("root").get(target);ImageView image=(ImageView)field("image").get(target);
            File folder=new File(test.getTargetContext().getExternalFilesDir(null),"qa");if(!folder.isDirectory()&&!folder.mkdirs())throw new AssertionError("export directory");
            int[] pixel={0};Bitmap[] captured={null};int[] sample={0,0};
            test.runOnMainSync(()->{
                Drawable original=image.getDrawable();float y=card.getTranslationY();
                Bitmap solid=Bitmap.createBitmap(400,600,Bitmap.Config.ARGB_8888);solid.eraseColor(0xFF18D6B0);
                image.setImageBitmap(solid);sample[0]=root.getWidth()/2;sample[1]=root.getHeight()-dp(target,64);
                card.setTranslationY(sample[1]-(stage.getTop()+card.getTop()+card.getHeight()/2f));
                captured[0]=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);root.draw(new Canvas(captured[0]));
                pixel[0]=captured[0].getPixel(sample[0],sample[1]);image.setImageDrawable(original);card.setTranslationY(y);solid.recycle();
            });
            try(FileOutputStream out=new FileOutputStream(new File(folder,"photo-crosses-footer.png"))){captured[0].compress(Bitmap.CompressFormat.PNG,100,out);}captured[0].recycle();
            if(Math.abs(Color.green(pixel[0])-214)>12||Math.abs(Color.red(pixel[0])-24)>12)throw new AssertionError("photo clipped at footer: "+Integer.toHexString(pixel[0]));checks++;
            ImageView nextImage=(ImageView)field("backImage").get(target);
            View preview=(View)field("backCard").get(target);
            Drawable stacked=preview.getVisibility()==View.VISIBLE?nextImage.getDrawable():null;
            if(((View)field("actionBar").get(target)).getVisibility()!=View.GONE || field("actions").get(target)!=null)
                throw new AssertionError("review reserves space for a toolbar");
            checks++;
            if(visiblePixels(test,cue)!=0)throw new AssertionError("cue visible before drag");
            checks++;
            View metadata = (View)field("metadata").get(target);
            long start=SystemClock.uptimeMillis();
            pointer(test,card,start,MotionEvent.ACTION_DOWN,0);
            pointer(test,card,start,MotionEvent.ACTION_MOVE,dp(target,18));
            int early=visiblePixels(test,cue);
            if(early==0)throw new AssertionError("missing progress ring");
            checks++;
            pointer(test,card,start,MotionEvent.ACTION_MOVE,dp(target,140));
            SystemClock.sleep(330);
            if(stacked!=null && (preview.getVisibility()!=View.VISIBLE || nextImage.getDrawable()!=stacked))
                throw new AssertionError("horizontal decision replaced the next photo");
            checks++;
            if(visiblePixels(test,cue)<=early)throw new AssertionError("cue failed to expand");
            checks++;
            if(metadata.getAlpha()>.01f)throw new AssertionError("caption visible during swipe");
            checks++;
            Bitmap active=capture(test,cue);
            try(FileOutputStream out=new FileOutputStream(new File(folder,"swipe-feedback.png"))){active.compress(Bitmap.CompressFormat.PNG,100,out);}
            active.recycle();
            pointer(test,card,start,MotionEvent.ACTION_CANCEL,dp(target,140));
            SystemClock.sleep(700);
            if(visiblePixels(test,cue)!=0 || metadata.getAlpha()<.99f)throw new AssertionError("cancel left swipe feedback visible");
            checks++;
            if(!card.isShown() || image.getDrawable()==null || card.isTransitioning())throw new AssertionError("cancel lost active card");
            checks++;
            result.putString("stream",checks+" gesture/surface checks passed; unobstructed stage; transient cue; cancellation\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}}
        test.finish(code,result);
    }
    private static Field field(String name)throws Exception{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return field;}
    private static int dp(Activity activity,float value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private static void pointer(Instrumentation test, View card, long start, int action, int dx) {
        test.runOnMainSync(() -> {
            MotionEvent event = MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,200+dx,300,0);
            card.onTouchEvent(event);
            event.recycle();
        });
    }
    private static int visiblePixels(Instrumentation test,View cue) {
        Bitmap bitmap = capture(test,cue);
        int[] row = new int[bitmap.getWidth()];
        int count = 0;
        for(int y=0;y<bitmap.getHeight();y+=3) {
            bitmap.getPixels(row,0,row.length,0,y,row.length,1);
            for(int x=0;x<row.length;x+=3) if(Color.alpha(row[x])>8)count++;
        }
        bitmap.recycle();
        return count;
    }
    private static Bitmap capture(Instrumentation test,View view){Bitmap[] image={null};test.runOnMainSync(()->{image[0]=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);view.draw(new Canvas(image[0]));});return image[0];}
}
