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
            default -> dark?0xFF8EBBFF:0xFF1556C1;
        };
    }
    static int surface(Context context) { return surface(context,preferences(context).getInt("accent",0)); }
    static int surface(Context context,int selection) {
        boolean dark=(context.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        return switch(selection) {
            case 1 -> dark?0xFF104F40:0xFFCFF2E2;
            case 2 -> dark?0xFF412879:0xFFE4D7FF;
            default -> dark?0xFF153F7B:0xFFCFE3FF;
        };
    }
    static int edge(Context context) { return (accent(context)&0xFFFFFF)|0x38000000; }
    static void save(Context context,int mode,int accent) { preferences(context).edit().putInt("mode",mode).putInt("accent",accent).apply(); }
}
