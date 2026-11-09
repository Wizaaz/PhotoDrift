package com.wizaaa.photodrift;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** A solid tool surface with a quiet outline. Primary actions may opt into the theme colour. */
final class FloatingSurface extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path path=new android.graphics.Path();
    private final RectF body=new RectF();
    private final float density,radius;
    private final int surface,edge;
    private float leftInset,compression;
    FloatingSurface(Context context,float radiusDp){this(context,radiusDp,true);}
    FloatingSurface(Context context,float radiusDp,boolean accented){
        this(context,radiusDp,accented?AppAppearance.surface(context):context.getColor(R.color.control_surface),accented?AppAppearance.edge(context):0);
    }
    FloatingSurface(Context context,float radiusDp,int color){this(context,radiusDp,color,0);}
    private FloatingSurface(Context context,float radiusDp,int color,int outline){
        density=context.getResources().getDisplayMetrics().density;radius=radiusDp*density;
        surface=color;edge=outline;
    }
    @Override protected void onBoundsChange(Rect bounds){
        updateBody();
    }
    void setLeftInset(float value){leftInset=value;updateBody();invalidateSelf();}
    void setCompression(float value){compression=value;updateBody();invalidateSelf();}
    float leftInset(){return leftInset;}
    private void updateBody(){Rect bounds=getBounds();float inset=density*(.5f+Math.max(0,compression)*1.2f);body.set(bounds.left+leftInset+density*.5f,bounds.top+inset,bounds.right-density*.5f,bounds.bottom-inset);}
    @Override public void draw(Canvas canvas){
        ContinuousCorner.set(path,body,radius);
        paint.setStyle(Paint.Style.FILL);paint.setColor(surface);canvas.drawPath(path,paint);
        if(android.graphics.Color.alpha(edge)>0){paint.setColor(edge);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(density*.7f);canvas.drawPath(path,paint);}
    }
    @Override public void getOutline(Outline outline){outline.setPath(path);outline.setAlpha(.32f);}
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
