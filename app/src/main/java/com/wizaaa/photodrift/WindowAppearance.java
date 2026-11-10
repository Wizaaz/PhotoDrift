package com.wizaaa.photodrift;

import android.graphics.Color;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/** Transparent gesture navigation, with a contrast scrim only for three-button navigation. */
final class WindowAppearance {
    private WindowAppearance() { }

    static void edgeToEdge(Window window, boolean dark) {
        window.setDecorFitsSystemWindows(false);
        systemBars(window, dark);
    }

    @SuppressWarnings("deprecation") // Also supplies the transparent colors used by OEM navigation bars.
    static void systemBars(Window window, boolean dark) {
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setNavigationBarDividerColor(Color.TRANSPARENT);
        window.setStatusBarContrastEnforced(false);
        window.setNavigationBarContrastEnforced(true);
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        window.getInsetsController().setSystemBarsAppearance(dark ? 0 : light, light);
    }
}
