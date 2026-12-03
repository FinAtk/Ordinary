package org.relay.home;
import android.content.*;
/** Private receiver; OS boot/time changes re-plan future reminders. */
public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        String action=i.getAction();
        if(ReminderAlerts.FIRE.equals(action))ReminderAlerts.fire(c,i.getLongExtra("token",-1));
        else if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action))ReminderAlerts.reconcile(c,true);
    }
}
