package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Layout;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** Measures real labels in favorites/trash and verifies empty-state recovery. */
final class ActionLayoutChecks {
    static void run(Instrumentation test){
        Activity activity=null;Bundle result=new Bundle();int code=Activity.RESULT_CANCELED,checks=0;
        try{
            activity=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity target=activity;boolean[] ready={false};long end=SystemClock.uptimeMillis()+12000;
            while(!ready[0]&&SystemClock.uptimeMillis()<end){test.runOnMainSync(()->{try{if(!field("busy").getBoolean(target)&&field("current").getInt(target)<0&&!((List<?>)field("photos").get(target)).isEmpty()){Method previous=MainActivity.class.getDeclaredMethod("previous");previous.setAccessible(true);previous.invoke(target);}
                ready[0]=!field("busy").getBoolean(target)&&field("displayedImage").get(target)!=null;}catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(40);}
            if(!ready[0])throw new AssertionError("photo not ready");
            @SuppressWarnings("unchecked") List<Photo> photos=(List<Photo>)field("photos").get(target);
            int originalCount=photos.size();if(originalCount<2)throw new AssertionError("requires test photos");
            for(int mode=1;mode<=3;mode++){
                int selected=mode;
                test.runOnMainSync(()->{try{
                    for(Photo p:photos)p.status=1;photos.get(0).status=selected==1?2:4;
                    if(selected==3)for(int i=0;i<1001;i++){Photo p=new Photo(2_000_000L+i,"layout-fixture","QA",1);p.status=4;photos.add(p);}
                    field("favoritesMode").setBoolean(target,selected==1);field("trashMode").setBoolean(target,selected!=1);
                    field("favoriteIndex").setInt(target,0);field("trashIndex").setInt(target,0);render(target);
                }catch(Exception e){throw new RuntimeException(e);}});
                SystemClock.sleep(400);test.waitForIdleSync();
                ActionDock dock=(ActionDock)field("actions").get(target);
                for(int i=0;i<dock.getChildCount();i++){
                    PhotoActionButton button=(PhotoActionButton)dock.getChildAt(i);
                    for(int j=0;j<button.getChildCount();j++)if(button.getChildAt(j) instanceof TextView){
                        TextView label=(TextView)button.getChildAt(j);Layout layout=label.getLayout();
                        if(layout==null||layout.getLineCount()==0)throw new AssertionError("label not measured");
                        for(int line=0;line<layout.getLineCount();line++)if(layout.getEllipsisCount(line)>0)throw new AssertionError("ellipsis: "+label.getText());
                        if(layout.getLineEnd(layout.getLineCount()-1)<label.length()||layout.getHeight()>label.getHeight())throw new AssertionError("clipped label: "+label.getText()+"; lines="+layout.getLineCount()+"; layout="+layout.getWidth()+"x"+layout.getHeight()+"; view="+label.getWidth()+"x"+label.getHeight()+"; textSize="+label.getTextSize()+"; button="+button.getWidth()+"x"+button.getHeight());
                        if("取消收藏".contentEquals(button.getContentDescription())&&!"取消收藏".contentEquals(label.getText()))throw new AssertionError("favorite action lost its label");checks++;
                    }
                }
            }
            test.runOnMainSync(()->{try{
                while(photos.size()>originalCount)photos.remove(photos.size()-1);for(Photo p:photos)p.status=1;
                field("favoritesMode").setBoolean(target,true);field("trashMode").setBoolean(target,false);render(target);
            }catch(Exception e){throw new RuntimeException(e);}});test.waitForIdleSync();
            if(((View)field("canvas").get(target)).getVisibility()==View.VISIBLE)throw new AssertionError("empty photo card is visible");checks++;
            if(((View)((View)field("actions").get(target)).getParent()).getVisibility()!=View.GONE)throw new AssertionError("empty favorites retain disabled toolbar");checks++;
            test.runOnMainSync(()->{try{
                field("favoritesMode").setBoolean(target,false);
                field("current").setInt(target,-1);
                render(target);
                View root=(View)field("root").get(target);
                long start=SystemClock.uptimeMillis();
                int[] events={MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP};
                for(int i=0;i<events.length;i++){
                    MotionEvent event=MotionEvent.obtain(start,start+100*i,events[i],
                            root.getWidth()*.5f,root.getHeight()*(.32f+.23f*i),0);
                    root.dispatchTouchEvent(event);
                    event.recycle();
                }
            }catch(Exception e){throw new RuntimeException(e);}});
            ready[0]=false;end=SystemClock.uptimeMillis()+12000;
            while(!ready[0]&&SystemClock.uptimeMillis()<end){test.runOnMainSync(()->{try{SwipeCard card=(SwipeCard)field("canvas").get(target);ready[0]=card.getVisibility()==View.VISIBLE&&!card.isTransitioning()&&field("displayedImage").get(target)!=null;}catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(40);}
            if(!ready[0])throw new AssertionError("previous photo did not return after empty state");checks++;
            result.putString("stream",checks+" action-layout checks passed; fontScale="+target.getResources().getConfiguration().fontScale+"; full labels, empty favorites and previous-photo recovery\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}}
        test.finish(code,result);
    }
    private static void render(Activity target)throws Exception{Method invalidate=MainActivity.class.getDeclaredMethod("invalidatePhotoSummary");invalidate.setAccessible(true);invalidate.invoke(target);Method render=MainActivity.class.getDeclaredMethod("render");render.setAccessible(true);render.invoke(target);}
    private static Field field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
}
