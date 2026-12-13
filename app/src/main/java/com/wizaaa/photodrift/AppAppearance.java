package com.wizaaa.photodrift;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

final class AppAppearance {
    private static final String[] NAMES={"蓝色","薄荷","紫色","樱粉","珊瑚","杏黄","湖青","青柠","莓果","纯黑","纯白"};
    private static final int[] LIGHT_SURFACES={0xFF4166E8,0xFF6AD6BA,0xFF8054D3,0xFFF3AEC9,0xFFF4A08C,0xFFF2CF84,0xFF71D0DE,0xFFC1DA85,0xFFAA4775,0xFF000000,0xFFFFFFFF};
    private static final int[] DARK_SURFACES={0xFF3F64E5,0xFF5BC6AA,0xFF7C50CE,0xFFECA1BE,0xFFEC927F,0xFFE8C277,0xFF63C4D3,0xFFB4CE78,0xFFA33F6D,0xFF000000,0xFFFFFFFF};
    private static final int[] LIGHT_ACCENTS={0xFF3457D5,0xFF146B58,0xFF7442C5,0xFF9B3C65,0xFF9B4230,0xFF86601B,0xFF176A7A,0xFF556B19,0xFF9D3A65,0xFF202020,0xFF202020};
    private static final int[] DARK_ACCENTS={0xFFAFC5FF,0xFF9AE7D2,0xFFCBB0FF,0xFFFFCBDD,0xFFFFC5B7,0xFFFFE0A1,0xFFA4E8F1,0xFFDCE9A8,0xFFF1B5D0,0xFFEEEEEE,0xFFEEEEEE};
    private AppAppearance() { }
    static int themeCount(){return NAMES.length;}
    static String themeName(int selection){return NAMES[valid(selection)];}
    static int selection(Context context){return valid(preferences(context).getInt("accent",0));}
    private static int valid(int selection){return selection>=0&&selection<NAMES.length?selection:0;}
    private static boolean dark(Context context){return(context.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;}
    static SharedPreferences preferences(Context context) { return context.getSharedPreferences("appearance",Context.MODE_PRIVATE); }
    static Context wrap(Context base) {
        int mode=preferences(base).getInt("mode",0);
        if(mode==0)return base;
        Configuration configuration=new Configuration(base.getResources().getConfiguration());
        configuration.uiMode=(configuration.uiMode&~Configuration.UI_MODE_NIGHT_MASK)
                |(mode==2?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(configuration);
    }
    static int accent(Context context) { return accent(context,selection(context)); }
    static int accent(Context context,int selection) {
        return (dark(context)?DARK_ACCENTS:LIGHT_ACCENTS)[valid(selection)];
    }
    static int surface(Context context) { return surface(context,selection(context)); }
    static int surface(Context context,int selection) {
        return (dark(context)?DARK_SURFACES:LIGHT_SURFACES)[valid(selection)];
    }
    static int onSurface(Context context){return onSurface(context,selection(context));}
    static int onSurface(Context context,int selection){int color=surface(context,selection);return color==0xFFFFFFFF?0xFF000000:android.graphics.Color.luminance(color)<.18?0xFFFFFFFF:0xFF182D31;}
    static int edge(Context context) { return (onSurface(context)&0xFFFFFF)|0x24000000; }
    static void save(Context context,int mode,int accent) { preferences(context).edit().putInt("mode",mode>=0&&mode<=2?mode:0).putInt("accent",valid(accent)).apply(); }
}
