package com.wizaaa.photodrift;

import android.graphics.Path;
import android.graphics.RectF;

/** Rounded-superellipse corners shared by every PhotoDrift surface. */
final class ContinuousCorner {
    static final int PHOTO_RADIUS_DP = 56;
    private static final int STEPS = 24;
    private static final double POWER = .74;
    private static final float[] SINE = new float[STEPS+1];
    private static final float[] COSINE = new float[STEPS+1];
    static {
        for(int i=1;i<STEPS;i++){
            double angle=Math.PI*.5*i/STEPS;
            SINE[i]=(float)Math.pow(Math.sin(angle),POWER);
            COSINE[i]=(float)Math.pow(Math.cos(angle),POWER);
        }
        COSINE[0]=SINE[STEPS]=1;
    }
    private ContinuousCorner() { }

    static void set(Path path, RectF rect, float requestedRadius) {
        path.reset();
        float radius=Math.max(0,Math.min(requestedRadius,Math.min(rect.width(),rect.height())/2f));
        if(radius<=0){path.addRect(rect,Path.Direction.CW);return;}
        // Let the ends become truly round as the radius approaches half the short side.
        float half=Math.min(rect.width(),rect.height())/2f;
        float roundness=Math.max(0,(radius/half-.75f)*4);
        if(roundness>=1){path.addRoundRect(rect,radius,radius,Path.Direction.CW);return;}
        path.moveTo(rect.left+radius,rect.top);
        path.lineTo(rect.right-radius,rect.top);
        corner(path,rect.right-radius,rect.top+radius,radius,0,roundness);
        path.lineTo(rect.right,rect.bottom-radius);
        corner(path,rect.right-radius,rect.bottom-radius,radius,1,roundness);
        path.lineTo(rect.left+radius,rect.bottom);
        corner(path,rect.left+radius,rect.bottom-radius,radius,2,roundness);
        path.lineTo(rect.left,rect.top+radius);
        corner(path,rect.left+radius,rect.top+radius,radius,3,roundness);
        path.close();
    }

    private static void corner(Path path,float cx,float cy,float radius,int quarter,float roundness){
        for(int i=1;i<=STEPS;i++){
            float s=SINE[i],c=COSINE[i];
            if(roundness>0){
                double a=Math.PI*.5*i/STEPS;
                s+=(float)(Math.sin(a)-s)*roundness;
                c+=(float)(Math.cos(a)-c)*roundness;
            }
            float x,y;
            if(quarter==0){x=cx+radius*s;y=cy-radius*c;}
            else if(quarter==1){x=cx+radius*c;y=cy+radius*s;}
            else if(quarter==2){x=cx-radius*s;y=cy+radius*c;}
            else{x=cx-radius*c;y=cy-radius*s;}
            path.lineTo(x,y);
        }
    }
}
