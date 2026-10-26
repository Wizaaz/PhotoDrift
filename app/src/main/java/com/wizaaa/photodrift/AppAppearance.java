package com.wizaaa.photodrift;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

final class AppAppearance {
    private AppAppearance() { }
    static SharedPreferences preferences(Context context) { return context.getSharedPreferences("appearance",Context.MODE_PRIVATE); }
    static Context wrap(Context base) {
        int mode=preferences(base).getInt("mode",0);
        if(mode==0)return base;
        Configuration configuration=new Configuration(base.getResources().getConfiguration());
        configuration.uiMode=(configuration.uiMode&~Configuration.UI_MODE_NIGHT_MASK)
                |(mode==2?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(configuration);
    }
    static int accent(Context context) { return accent(context,preferences(context).getInt("accent",0)); }
    static int accent(Context context,int selection) {
        boolean dark=(context.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        return switch(selection) {
            case 1 -> dark?0xFF86DBBF:0xFF12745D;
            case 2 -> dark?0xFFC4ACFF:0xFF7044CF;
            default -> dark?0xFF8EBBFF:0xFF1764DB;
        };
    }
    static void save(Context context,int mode,int accent) { preferences(context).edit().putInt("mode",mode).putInt("accent",accent).apply(); }
}
