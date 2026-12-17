package org.relay.home;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.StatFs;
import android.text.format.Formatter;

/** An explicitly requested, non-persistent snapshot. No receiver is registered. */
final class DeviceInspection {
    static String summary(Context context){
        String battery="Not reported";
        try{
            Intent state=context.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if(state!=null){
                int level=state.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=state.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
                if(level>=0&&scale>0&&level<=scale)battery=Math.round(100.0*level/scale)+"%";
            }
        }catch(RuntimeException ignored){}
        String storage="Not reported";
        try{storage=Formatter.formatFileSize(context,new StatFs(context.getFilesDir().getAbsolutePath()).getAvailableBytes())+" available on local storage";}
        catch(RuntimeException ignored){}
        String patch=Build.VERSION.SECURITY_PATCH;
        if(patch==null||!patch.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))patch="Not reported";
        return "Battery charge: "+battery+"\nBattery condition: Not assessed\nStorage: "+storage+
            "\nAndroid API: "+Build.VERSION.SDK_INT+"\nReported security patch: "+patch+
            "\n\nPatch date is not a guarantee that the device is up to date. Check Android settings."+
            "\n\nOrganiser export includes local organiser records, not all messages, files or settings. Keep independent copies before repair or migration.";
    }
    private DeviceInspection(){}
}
