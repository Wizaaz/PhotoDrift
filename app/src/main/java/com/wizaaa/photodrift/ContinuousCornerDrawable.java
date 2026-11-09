package com.wizaaa.photodrift;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Solid continuous-corner surface used by cards, pills and ripple masks. */
final class ContinuousCornerDrawable extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final RectF body=new RectF();
    private int color,strokeColor,opacity=255;
    private float radius,strokeWidth;

    ContinuousCornerDrawable(int color,float radius){this.color=color;this.radius=radius;}
    void setColor(int value){color=value;invalidateSelf();}
    void setStroke(float width,int value){strokeWidth=width;strokeColor=value;updatePath();invalidateSelf();}
    @Override protected void onBoundsChange(Rect bounds){updatePath();}
    private void updatePath(){Rect bounds=getBounds();float inset=strokeWidth/2f;body.set(bounds.left+inset,bounds.top+inset,bounds.right-inset,bounds.bottom-inset);ContinuousCorner.set(path,body,Math.max(0,radius-inset));}
    @Override public void draw(Canvas canvas){
        paint.setStyle(Paint.Style.FILL);paint.setColor(color);paint.setAlpha(Math.round(android.graphics.Color.alpha(color)*opacity/255f));canvas.drawPath(path,paint);
        if(strokeWidth>0&&android.graphics.Color.alpha(strokeColor)>0){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(strokeWidth);paint.setColor(strokeColor);paint.setAlpha(Math.round(android.graphics.Color.alpha(strokeColor)*opacity/255f));canvas.drawPath(path,paint);}
    }
    @Override public void getOutline(Outline outline){if(getBounds().isEmpty())outline.setEmpty();else outline.setPath(path);outline.setAlpha(android.graphics.Color.alpha(color)/255f);}
    @Override public void setAlpha(int alpha){opacity=alpha;invalidateSelf();}
    @Override public int getAlpha(){return opacity;}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
