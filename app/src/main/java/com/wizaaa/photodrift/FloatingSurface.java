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

/** A solid black or white tool surface with a quiet outline. */
final class FloatingSurface extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF body=new RectF();
    private final float density,radius;
    private final int surface,edge;
    FloatingSurface(Context context,float radiusDp){
        density=context.getResources().getDisplayMetrics().density;radius=radiusDp*density;
        surface=context.getColor(R.color.floating_surface);edge=context.getColor(R.color.floating_edge);
    }
    @Override protected void onBoundsChange(Rect bounds){
        body.set(bounds.left+density*.5f,bounds.top+density*.5f,bounds.right-density*.5f,bounds.bottom-density*.5f);
    }
    @Override public void draw(Canvas canvas){
        paint.setStyle(Paint.Style.FILL);paint.setColor(surface);canvas.drawRoundRect(body,radius,radius,paint);
        paint.setColor(edge);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(density*.7f);
        canvas.drawRoundRect(body,radius,radius,paint);
    }
    @Override public void getOutline(Outline outline){outline.setRoundRect(getBounds(),radius);outline.setAlpha(.32f);}
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
