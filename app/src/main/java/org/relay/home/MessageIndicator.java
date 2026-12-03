package org.relay.home;
/** Positive evidence only; this is not a read receipt or an unread count. */
final class MessageIndicator {
    static boolean qualifies(String pkg,String defaultSms,String category,boolean ongoing){
        return !ongoing&&"msg".equals(category)&&pkg!=null&&("com.whatsapp".equals(pkg)||"com.google.android.apps.messaging".equals(pkg)||"com.samsung.android.messaging".equals(pkg)||pkg.equals(defaultSms));
    }
}
