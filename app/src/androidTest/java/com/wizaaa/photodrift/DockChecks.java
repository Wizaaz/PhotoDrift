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

/** Regression checks for continuous photo space and the shared spring-driven tool layer. */
final class DockChecks {
    static void run(Instrumentation test){
        Activity activity=null;Bundle result=new Bundle();int code=Activity.RESULT_CANCELED;int checks=0;
        try{
            activity=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity target=activity;long deadline=SystemClock.uptimeMillis()+12000;boolean[] ready={false};
            while(!ready[0]&&SystemClock.uptimeMillis()<deadline){test.runOnMainSync(()->{try{ready[0]=!field("busy").getBoolean(target)&&field("displayedImage").get(target)!=null;}catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(40);}
            if(!ready[0])throw new AssertionError("photo not ready");test.waitForIdleSync();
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
            result.putString("stream",checks+" dock checks passed; photo remains visible beyond stage bottom; horizontal decision stays single-photo; selection is continuous and spring-driven\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}}
        test.finish(code,result);
    }
    private static Field field(String name)throws Exception{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return field;}
}
