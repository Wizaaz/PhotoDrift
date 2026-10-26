package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.LinearLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;

/** Renders the real padded action row and detects a missing top-center stroke in a clipped ring. */
final class FeedbackChecks {
    static void run(Instrumentation test) {
        Activity activity=null;Bundle result=new Bundle();int code=Activity.RESULT_CANCELED;
        try {
            activity=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity target=activity;SystemClock.sleep(1200);test.waitForIdleSync();
            Field field=MainActivity.class.getDeclaredField("actions");field.setAccessible(true);
            LinearLayout row=(LinearLayout)field.get(target);int background=target.getColor(R.color.canvas);
            if(row.getChildCount()!=4)throw new AssertionError("expected four review actions");
            File folder=new File(test.getTargetContext().getExternalFilesDir(null),"qa");
            if(!folder.isDirectory()&&!folder.mkdirs())throw new AssertionError("export directory");
            StringBuilder details=new StringBuilder();
            for(int index=0;index<4;index++) {
                PhotoActionButton button=(PhotoActionButton)row.getChildAt(index);
                Bitmap[] rendered={null};int[] bounds=new int[2];
                test.runOnMainSync(() -> {
                    for(int i=0;i<row.getChildCount();i++){PhotoActionButton control=(PhotoActionButton)row.getChildAt(i);control.setEnabled(true);control.feedback(control==button?1:0);}
                    rendered[0]=Bitmap.createBitmap(row.getWidth(),row.getHeight(),Bitmap.Config.ARGB_8888);
                    Canvas canvas=new Canvas(rendered[0]);canvas.drawColor(background);row.draw(canvas);
                    bounds[0]=button.getLeft();bounds[1]=button.getRight();
                });
                Bitmap image=rendered[0];int first=-1,centerFirst=-1,center=(bounds[0]+bounds[1])/2;
                for(int y=0;y<image.getHeight()/2;y++) {
                    for(int x=bounds[0]+1;x<bounds[1]-1;x++)if(visible(image.getPixel(x,y),background)){if(first<0)first=y;break;}
                    if(centerFirst<0)for(int x=center-1;x<=center+1;x++)if(visible(image.getPixel(x,y),background)){centerFirst=y;break;}
                }
                try(FileOutputStream out=new FileOutputStream(new File(folder,"feedback-"+button.direction+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,out);}
                image.recycle();
                if(first<0||centerFirst<0||centerFirst-first>2)throw new AssertionError(button.direction+" ring top is clipped: edge="+first+", center="+centerFirst);
                details.append(button.direction).append('=').append(first).append('/').append(centerFirst).append(' ');
            }
            result.putString("stream","4 feedback contours passed; edge/center top pixels: "+details+"\n");code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}}
        test.finish(code,result);
    }
    private static boolean visible(int pixel,int background){return Math.max(Math.abs(Color.red(pixel)-Color.red(background)),Math.max(Math.abs(Color.green(pixel)-Color.green(background)),Math.abs(Color.blue(pixel)-Color.blue(background))))>70;}
}
