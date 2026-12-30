package cn.nearby.todo.demo;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

/** Open settings for this application, with an app-scoped fallback on other ROMs. */
final class BatterySettings {
    static boolean vivo(){return Build.MANUFACTURER.equalsIgnoreCase("vivo")||Build.BRAND.equalsIgnoreCase("iqoo");}

    static String instructions(){
        return vivo()?"将打开顺手的应用耗电详情，请点“后台耗电管理”，再选择“允许后台高耗电”。如果系统打开应用信息，请先点“电量”。持续定位会增加耗电，可随时暂停。"
            :"将打开顺手的应用信息，请进入“电池”或“电量”，允许后台运行或选择不限制电池用量。持续定位会增加耗电，可随时暂停。";
    }

    static void open(Activity activity){
        if(vivo()){
            // The inner ExcessivePowerDescriptionActivity requires a vendor signature
            // permission. This public app-specific page exposes its supported user entry.
            Intent usage=new Intent().setClassName("com.iqoo.powersaving","com.iqoo.powersaving.fuelgauge.PowerUsageSummaryActivity")
                .putExtra("package_name",activity.getPackageName());
            if(launch(activity,usage))return;
        }
        Intent details=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+activity.getPackageName()));
        if(launch(activity,details)){
            Toast.makeText(activity,"顺手 → 电量/电池 → 后台耗电管理",Toast.LENGTH_LONG).show();
        }else Toast.makeText(activity,"请在系统设置中搜索顺手，进入应用信息 → 电量/电池",Toast.LENGTH_LONG).show();
    }

    private static boolean launch(Activity activity,Intent intent){
        try{activity.startActivity(intent);return true;}
        catch(ActivityNotFoundException|SecurityException unavailable){return false;}
    }
}
