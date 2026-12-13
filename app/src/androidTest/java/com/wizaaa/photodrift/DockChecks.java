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

/** Pixel and layout regressions for continuous photo space and the shared action surface. */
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
            ImageView nextImage=(ImageView)field("backImage").get(target);
            View preview=(View)field("backCard").get(target);
            Drawable stacked=preview.getVisibility()==View.VISIBLE?nextImage.getDrawable():null;
            long start=SystemClock.uptimeMillis();
            test.runOnMainSync(()->{MotionEvent down=MotionEvent.obtain(start,start,MotionEvent.ACTION_DOWN,200,300,0);card.onTouchEvent(down);down.recycle();MotionEvent move=MotionEvent.obtain(start,start+100,MotionEvent.ACTION_MOVE,520,300,0);card.onTouchEvent(move);move.recycle();});
            if(stacked!=null && (preview.getVisibility()!=View.VISIBLE || nextImage.getDrawable()!=stacked))
                throw new AssertionError("horizontal decision replaced the next photo already behind the active one");
            checks++;
            test.runOnMainSync(()->{MotionEvent cancel=MotionEvent.obtain(start,start+150,MotionEvent.ACTION_CANCEL,520,300,0);card.onTouchEvent(cancel);cancel.recycle();});SystemClock.sleep(600);
            test.runOnMainSync(()->{for(int i=0;i<dock.getChildCount();i++)dock.getChildAt(i).setEnabled(true);});
            int firstWidth=dock.getChildAt(0).getWidth();
            for(int i=1;i<dock.getChildCount();i++){
                if(Math.abs(dock.getChildAt(i).getWidth()-firstWidth)>1)throw new AssertionError("review actions are not evenly spaced");
            }
            checks++;
            test.runOnMainSync(()->dock.feedback("down",1));SystemClock.sleep(300);
            Field center=ActionDock.class.getDeclaredField("center");center.setAccessible(true);
            float[] position=new float[3];
            test.runOnMainSync(()->{
                position[0]=readFloat(center,dock);
                dock.feedback("up",1);
                position[1]=readFloat(center,dock);
            });
            SystemClock.sleep(90);
            test.runOnMainSync(()->position[2]=readFloat(center,dock));
            if(position[1]!=position[0]||position[2]<=position[1])
                throw new AssertionError("lens did not travel with a spring");
            checks++;
            test.runOnMainSync(()->dock.feedback("right",0));SystemClock.sleep(650);
            Bitmap idle=capture(test,dock);PhotoActionButton recycle=null,favorite=null;
            for(int i=0;i<dock.getChildCount();i++){PhotoActionButton item=(PhotoActionButton)dock.getChildAt(i);if(item.direction.equals("right"))recycle=item;if(item.direction.equals("left"))favorite=item;}
            if(recycle==null||favorite==null)throw new AssertionError("decision actions missing");
            int cx=recycle.getLeft()+recycle.getWidth()/2,cy=recycle.getTop()+recycle.getHeight()/2,edge=dp(target,24);
            int liftedX=cx+dp(target,16);
            test.runOnMainSync(()->dock.feedback("right",.2f));SystemClock.sleep(350);
            Bitmap low=capture(test,dock);
            test.runOnMainSync(()->dock.feedback("right",1));SystemClock.sleep(500);Bitmap active=capture(test,dock);
            if(distance(idle.getPixel(cx+edge,cy),active.getPixel(cx+edge,cy))<40)throw new AssertionError("selected slot did not gain its semantic surface");checks++;
            if(Color.alpha(low.getPixel(liftedX,1))>8||Color.alpha(active.getPixel(liftedX,1))<180)
                throw new AssertionError("lens did not physically grow as it lifted");
            low.recycle();checks++;
            int fx=favorite.getLeft()+favorite.getWidth()/2,fy=favorite.getTop()+favorite.getHeight()/2;
            if(distance(idle.getPixel(fx+edge,fy),active.getPixel(fx+edge,fy))>18)throw new AssertionError("selection changed an unrelated slot");checks++;
            try(FileOutputStream out=new FileOutputStream(new File(folder,"continuous-dock-feedback.png"))){active.compress(Bitmap.CompressFormat.PNG,100,out);}active.recycle();
            test.runOnMainSync(()->dock.feedback("right",0));SystemClock.sleep(650);Bitmap settled=capture(test,dock);
            if(distance(idle.getPixel(cx+edge,cy),settled.getPixel(cx+edge,cy))>18)throw new AssertionError("cancel leaves a selected surface behind");checks++;idle.recycle();settled.recycle();
            int[] layouts={0};android.view.ViewTreeObserver.OnGlobalLayoutListener observer=()->layouts[0]++;
            test.runOnMainSync(()->dock.getRootView().getViewTreeObserver().addOnGlobalLayoutListener(observer));
            for(String direction:new String[]{"right","left","up","down"}){test.runOnMainSync(()->dock.feedback(direction,1));SystemClock.sleep(90);}
            test.runOnMainSync(()->dock.feedback("",0));SystemClock.sleep(650);test.runOnMainSync(()->dock.getRootView().getViewTreeObserver().removeOnGlobalLayoutListener(observer));
            if(layouts[0]!=0)throw new AssertionError("contour feedback causes layout traversal");checks++;
            result.putString("stream",checks+" dock/surface checks passed; isolated semantic selection; continuous corners; cancellation; zero feedback layouts; photo crosses footer\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}}
        test.finish(code,result);
    }
    private static Field field(String name)throws Exception{Field field=MainActivity.class.getDeclaredField(name);field.setAccessible(true);return field;}
    private static float readFloat(Field field,Object instance){
        try{return field.getFloat(instance);}catch(IllegalAccessException error){throw new AssertionError(error);}
    }
    private static int dp(Activity activity,float value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private static int distance(int a,int b){return Math.abs(Color.red(a)-Color.red(b))+Math.abs(Color.green(a)-Color.green(b))+Math.abs(Color.blue(a)-Color.blue(b));}
    private static Bitmap capture(Instrumentation test,View view){Bitmap[] image={null};test.runOnMainSync(()->{image[0]=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);view.draw(new Canvas(image[0]));});return image[0];}
}
