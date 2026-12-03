package org.relay.home;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

/** A single OS-reported snapshot; no network requests and no claim about tether clients. */
final class ConnectionSnapshot {
    final String transport, status, metering;
    private ConnectionSnapshot(String t,String s,String m){transport=t;status=s;metering=m;}
    static ConnectionSnapshot read(Context c){try{
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        if(cm==null)return new ConnectionSnapshot("Unknown","Connection information unavailable","Unknown");
        Network n=cm.getActiveNetwork();if(n==null)return new ConnectionSnapshot("None","No active connection","Unknown");
        NetworkCapabilities cap=cm.getNetworkCapabilities(n);if(cap==null)return new ConnectionSnapshot("Unknown","Connection information unavailable","Unknown");
        String t=cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN)?"VPN":cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"Mobile network":cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)?"Ethernet":"Other";
        String s=cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?"Internet validated by Android":cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)?"Network sign-in may be required":"Internet not validated by Android";
        return new ConnectionSnapshot(t,s,cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)?"Reported unmetered":"May use metered data");
    }catch(RuntimeException e){return new ConnectionSnapshot("Unknown","Connection information unavailable","Unknown");}}
}
