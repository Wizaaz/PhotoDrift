package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Size;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** Detects thumbnail magnification on the real review surface, and exports the Android-rendered icon. */
final class PreviewChecks {
    static void run(Instrumentation test) {
        Bundle result=new Bundle(); int code=Activity.RESULT_CANCELED; Uri fixture=null; Activity activity=null;
        try {
            Bitmap source=Bitmap.createBitmap(1800,2400,Bitmap.Config.ARGB_8888);
            Canvas painter=new Canvas(source);Paint ink=new Paint();
            for(int x=0;x<1800;x+=6){ink.setColor((x/6)%2==0?Color.BLACK:Color.WHITE);painter.drawRect(x,0,x+6,2400,ink);}
            ink.setColor(0xFF008577);painter.drawRect(180,200,1620,550,ink);
            ink.setColor(Color.WHITE);ink.setTextSize(120);ink.setAntiAlias(true);painter.drawText("SOURCE 1800 x 2400",230,415,ink);
            ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,"photodrift-clarity.png");
            values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/PhotoDrift-QA");
            values.put(MediaStore.Images.Media.DATE_TAKEN,System.currentTimeMillis()+86400000);
            fixture=test.getTargetContext().getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
            if(fixture==null)throw new AssertionError("fixture insert failed");
            try(OutputStream out=test.getTargetContext().getContentResolver().openOutputStream(fixture)){source.compress(Bitmap.CompressFormat.PNG,100,out);}
            source.recycle();
            Bitmap decoded=PhotoPreview.decode(test.getTargetContext().getContentResolver(),fixture,new Size(1080,1440));
            if(decoded.getWidth()!=1080||decoded.getHeight()!=1440)throw new AssertionError("preview is not screen-sized");
            double contrast=0;int samples=0;
            for(int x=1;x<decoded.getWidth();x++){contrast+=Math.abs(Color.red(decoded.getPixel(x,900))-Color.red(decoded.getPixel(x-1,900)));samples++;}
            if(contrast/samples<55)throw new AssertionError("fine source detail was lost: "+contrast/samples);
            decoded.recycle();
            activity=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity target=activity;long id=android.content.ContentUris.parseId(fixture);boolean[] ready={false};
            long deadline=SystemClock.uptimeMillis()+15000;
            while(!ready[0]&&SystemClock.uptimeMillis()<deadline){test.runOnMainSync(() -> {try{ready[0]=!field("busy").getBoolean(target)&&field("displayedImage").get(target)!=null;}catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(40);}
            if(!ready[0])throw new AssertionError("review did not load");
            @SuppressWarnings("unchecked") List<Photo> photos=(List<Photo>)field("photos").get(target);
            int found=-1;for(int i=0;i<photos.size();i++)if(photos.get(i).id==id)found=i;
            if(found<0)throw new AssertionError("fixture not scanned");int index=found;
            test.runOnMainSync(() -> {try{field("current").setInt(target,index);Method render=MainActivity.class.getDeclaredMethod("render");render.setAccessible(true);render.invoke(target);}catch(Exception e){throw new RuntimeException(e);}});
            Bitmap[] main={null};int[] width={0};boolean[] fixtureVisible={false};deadline=SystemClock.uptimeMillis()+12000;
            do{test.runOnMainSync(() -> {try{main[0]=(Bitmap)field("displayedImage").get(target);width[0]=((android.view.View)field("canvas").get(target)).getWidth();
                @SuppressWarnings("unchecked") android.util.LruCache<Long,Bitmap> cache=(android.util.LruCache<Long,Bitmap>)field("thumbnails").get(target);
                fixtureVisible[0]=main[0]!=null&&main[0]==cache.get(id);
            }catch(Exception e){throw new RuntimeException(e);}});SystemClock.sleep(40);}while((!fixtureVisible[0]||main[0].getWidth()<width[0])&&SystemClock.uptimeMillis()<deadline);
            if(!fixtureVisible[0])throw new AssertionError("review did not bind the source fixture");
            if(main[0]==null||width[0]==0||main[0].getWidth()<width[0])throw new AssertionError("main review magnifies thumbnail");
            File folder=new File(test.getTargetContext().getExternalFilesDir(null),"qa");if(!folder.isDirectory()&&!folder.mkdirs())throw new AssertionError("export directory");
            try(OutputStream out=new FileOutputStream(new File(folder,"clarity-bitmap.png"))){main[0].compress(Bitmap.CompressFormat.PNG,100,out);}
            Drawable icon=test.getTargetContext().getPackageManager().getApplicationIcon(test.getTargetContext().getPackageName());
            for(int size:new int[]{48,192}){Bitmap bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);icon.setBounds(0,0,size,size);icon.draw(canvas);try(OutputStream out=new FileOutputStream(new File(folder,"icon-"+size+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}bitmap.recycle();}
            result.putString("stream","preview passed; source=1800x2400; decode=1080x1440; fine-detail contrast="+Math.round(contrast/samples)+"; review="+main[0].getWidth()+"x"+main[0].getHeight()+"; surfaceWidth="+width[0]+"; icon 48/192 exported\n");
            code=Activity.RESULT_OK;
        }catch(Throwable error){result.putString("stream",android.util.Log.getStackTraceString(error));}
        finally{if(activity!=null){Activity target=activity;test.runOnMainSync(target::finish);}if(fixture!=null)test.getTargetContext().getContentResolver().delete(fixture,null,null);}
        test.finish(code,result);
    }
    private static Field field(String name)throws Exception{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
}
