package org.relay.home;
/** Official Google Home handoff only. No account access or device commands. */
final class DomesticLinks {
    static final String PACKAGE="com.google.android.apps.chromecast.app";
    static final String STORE="https://play.google.com/store/apps/details?id="+PACKAGE;
    static String status(boolean installed){return installed?"Open official Google Home app":"Google Home not available";}
    private DomesticLinks(){}
}
