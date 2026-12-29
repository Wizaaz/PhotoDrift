package com.wizaaa.photodrift;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Virtualized, read-only index. Choosing a tile returns to the existing review actions. */
public final class OverviewActivity extends Activity {
    private final ExecutorService loader=Executors.newFixedThreadPool(2);
    private final List<Photo> photos=new ArrayList<>();
    private final LruCache<Long,Bitmap> cache=new LruCache<>((int)Math.min(16L*1024*1024,Runtime.getRuntime().maxMemory()/16)){
        @Override protected int sizeOf(Long key,Bitmap bitmap){return bitmap.getAllocationByteCount();}
    };
    private GridView grid;
    private TextView count,empty;
    private boolean trash;
    private int restoredPosition;
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(AppAppearance.wrap(base));}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);PageMotion.configure(this,false);trash=getIntent().getBooleanExtra("trash",false);restoredPosition=state==null?0:state.getInt("position");
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(getColor(R.color.canvas));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            root.setPadding(bars.left,bars.top,bars.right,0);
            if(grid!=null)grid.setPadding(dp(12),dp(4),dp(12),dp(12)+bars.bottom);
            return insets;
        });
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(12),0,dp(20),0);
        ImageButton back=new HeaderIconButton(this);back.setImageResource(R.drawable.ic_back);back.setImageTintList(ColorStateList.valueOf(AppAppearance.accent(this)));back.setBackground(new ContinuousCornerDrawable(getColor(R.color.header_controls),dp(ContinuousCorner.FULL)));back.setPadding(dp(12),dp(12),dp(12),dp(12));back.setContentDescription("返回");back.setOnClickListener(v->finish());header.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView title=new TextView(this);title.setText(trash?"待回收":"收藏");title.setPadding(dp(12),0,0,0);title.setTextSize(22);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);title.setTextColor(getColor(R.color.ink));header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        count=new TextView(this);count.setTextSize(14);count.setTextColor(getColor(R.color.secondary_ink));header.addView(count);root.addView(header,new LinearLayout.LayoutParams(-1,dp(64)));
        FrameLayout stage=new FrameLayout(this);root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));grid=new GridView(this);grid.setId(R.id.overview_grid);grid.setNumColumns(GridView.AUTO_FIT);grid.setColumnWidth(dp(104));grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);grid.setHorizontalSpacing(dp(6));grid.setVerticalSpacing(dp(6));grid.setPadding(dp(12),dp(4),dp(12),dp(12));grid.setClipToPadding(false);grid.setVerticalScrollBarEnabled(false);stage.addView(grid,new FrameLayout.LayoutParams(-1,-1));
        empty=new TextView(this);empty.setText("读取照片中…");empty.setTextSize(16);empty.setTextColor(getColor(R.color.secondary_ink));empty.setGravity(Gravity.CENTER);stage.addView(empty,new FrameLayout.LayoutParams(-1,-1));
        grid.setAdapter(new Tiles());grid.setOnItemClickListener((parent,view,position,id)->{setResult(RESULT_OK,new Intent().putExtra("photo_id",id).putExtra("trash",trash));finish();});setContentView(root);
        boolean dark=(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        WindowAppearance.edgeToEdge(getWindow(),dark);
        loader.execute(this::load);
    }
    private void load(){
        List<Photo> found=new ArrayList<>();String error=null;
        try(PhotoDatabase db=new PhotoDatabase(this)){
            Map<Long,Photo> available=new HashMap<>();
            String[] columns={MediaStore.Images.Media._ID,MediaStore.Images.Media.DISPLAY_NAME,MediaStore.Images.Media.BUCKET_DISPLAY_NAME,MediaStore.Images.Media.DATE_TAKEN};
            try(Cursor cursor=getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,columns,null,null,null)){
                if(cursor==null)throw new IllegalStateException("Media unavailable");
                while(cursor.moveToNext())available.put(cursor.getLong(0),new Photo(cursor.getLong(0),cursor.getString(1),cursor.getString(2),cursor.getLong(3)));
            }
            try(Cursor cursor=db.getReadableDatabase().rawQuery("SELECT media_id,status FROM photos WHERE "+(trash?"status IN (4,5)":"status=2")+" ORDER BY random_order,media_id",null)){
                while(cursor.moveToNext()){Photo photo=available.get(cursor.getLong(0));if(photo!=null){photo.status=cursor.getInt(1);found.add(photo);}}
            }
        }catch(Exception failure){error="读取失败，请重试";}
        String message=error;runOnUiThread(()->{if(isDestroyed()||isFinishing())return;photos.addAll(found);count.setText(java.text.NumberFormat.getIntegerInstance().format(photos.size()));((BaseAdapter)grid.getAdapter()).notifyDataSetChanged();grid.setSelection(restoredPosition);empty.setText(message!=null?message:trash?"没有待回收的照片":"没有收藏的照片");empty.setVisibility(photos.isEmpty()?View.VISIBLE:View.GONE);});
    }
    private final class Tiles extends BaseAdapter {
        @Override public int getCount(){return photos.size();}
        @Override public Photo getItem(int position){return photos.get(position);}
        @Override public long getItemId(int position){return getItem(position).id;}
        @Override public boolean hasStableIds(){return true;}
        @Override public View getView(int position,View convert,ViewGroup parent){
            Tile tile=convert instanceof Tile?(Tile)convert:new Tile();Photo photo=getItem(position);tile.bind(photo);return tile;
        }
    }
    private final class Tile extends RoundedFrame {
        final ImageView image;Future<?> task;CancellationSignal signal;
        Tile(){super(OverviewActivity.this,ContinuousCorner.LARGE);setClipToOutline(true);setBackgroundColor(getColor(R.color.control_surface));image=new ImageView(OverviewActivity.this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);addView(image,new FrameLayout.LayoutParams(-1,-1));}
        @Override protected void onMeasure(int widthSpec,int heightSpec){int size=View.MeasureSpec.getSize(widthSpec);super.onMeasure(widthSpec,View.MeasureSpec.makeMeasureSpec(size,View.MeasureSpec.EXACTLY));}
        void bind(Photo photo){
            if(task!=null)task.cancel(true);if(signal!=null)signal.cancel();setTag(photo.id);setContentDescription(photo.name);
            Bitmap saved=cache.get(photo.id);image.setImageBitmap(saved);if(saved!=null)return;
            CancellationSignal cancellation=new CancellationSignal();signal=cancellation;
            task = loader.submit(() -> {
                Bitmap bitmap = PhotoPreview.thumbnail(getContentResolver(), photo.uri(),
                        new Size(dp(140), dp(140)), cancellation);
                if (bitmap == null || cancellation.isCanceled()) return;
                cache.put(photo.id, bitmap);
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing() && Long.valueOf(photo.id).equals(getTag()))
                        image.setImageBitmap(bitmap);
                });
            });
        }
        @Override protected void onDetachedFromWindow(){if(task!=null)task.cancel(true);if(signal!=null)signal.cancel();super.onDetachedFromWindow();}
    }
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    @Override protected void onSaveInstanceState(Bundle out){out.putInt("position",grid.getFirstVisiblePosition());super.onSaveInstanceState(out);}
    @Override protected void onDestroy(){loader.shutdownNow();cache.evictAll();super.onDestroy();}
}
