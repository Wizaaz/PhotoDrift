package com.wizaaa.photodrift;

import android.app.Activity;
import android.animation.ValueAnimator;

final class PageMotion {
    private PageMotion() { }
    static void configure(Activity activity,boolean detail){
        if(!ValueAnimator.areAnimatorsEnabled()){
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,0,0);
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,0,0);return;
        }
        activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,detail?R.anim.detail_enter:R.anim.page_enter,R.anim.page_hold);
        activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,R.anim.page_return,detail?R.anim.detail_exit:R.anim.page_exit);
    }
}
