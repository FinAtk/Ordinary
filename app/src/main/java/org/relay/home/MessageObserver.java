package org.relay.home;
import android.service.notification.*;
import android.provider.Telephony;
/** Opt-in observer: no cancellation, forwarding, storage or access to notification content. */
public final class MessageObserver extends NotificationListenerService {
    static volatile int state=-1; // -1 unavailable, 0 none, 1 active matching notification
    static Runnable changed;
    private static MessageObserver connected;
    static void refreshIfConnected(){if(connected!=null)connected.refresh();}

    private void publish(int next){if(state!=next){state=next;if(changed!=null)changed.run();}}
    private void refresh(){if(!getSharedPreferences("relay",MODE_PRIVATE).getBoolean("message_indicator",false)){publish(-1);return;}try{StatusBarNotification[] active=getActiveNotifications();if(active==null){publish(-1);return;}String sms=Telephony.Sms.getDefaultSmsPackage(this);for(StatusBarNotification n:active){if(MessageIndicator.qualifies(n.getPackageName(),sms,n.getNotification().category,n.isOngoing())){publish(1);return;}}publish(0);}catch(RuntimeException ex){publish(-1);}}
    @Override public void onListenerConnected(){super.onListenerConnected();connected=this;refresh();}
    @Override public void onListenerDisconnected(){if(connected==this)connected=null;publish(-1);super.onListenerDisconnected();}
    @Override public void onNotificationPosted(StatusBarNotification n){refresh();}
    @Override public void onNotificationRemoved(StatusBarNotification n){refresh();}
    @Override public void onDestroy(){if(connected==this)connected=null;publish(-1);super.onDestroy();}
}
