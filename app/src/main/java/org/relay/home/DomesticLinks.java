package org.relay.home;
import java.util.*;
/** Explicit official app handoffs. No account access, device state or commands. */
final class DomesticLinks {
    static final String PACKAGE="com.google.android.apps.chromecast.app";
    static final String STORE="https://play.google.com/store/apps/details?id="+PACKAGE;
    record Provider(String id,String name,String packageName){
        String store(){return "https://play.google.com/store/apps/details?id="+packageName;}
        String status(boolean installed){return installed?"Open app · connection not checked":"App unavailable";}
    }
    static final List<Provider> PROVIDERS=Collections.unmodifiableList(Arrays.asList(
        new Provider("google","Google Home",PACKAGE),
        new Provider("ha","Home Assistant","io.homeassistant.companion.android"),
        new Provider("smartthings","SmartThings","com.samsung.android.oneconnect"),
        new Provider("alexa","Amazon Alexa","com.amazon.dee.app"),
        new Provider("hue","Philips Hue","com.philips.lighting.hue2"),
        new Provider("ikea","IKEA Home smart","com.ikea.inter.homesmart.system2"),
        new Provider("tradfri","IKEA Home smart 1","com.ikea.tradfri.lighting")
    ));
    static Provider preferred(String id){for(Provider p:PROVIDERS)if(p.id().equals(id))return p;return PROVIDERS.get(0);}
    static List<Provider> ordered(String id){List<Provider> list=new ArrayList<>(PROVIDERS);Provider p=preferred(id);list.remove(p);list.add(0,p);return list;}
    static String keywords(){StringBuilder s=new StringBuilder("lights devices speakers smart home");for(Provider p:PROVIDERS)s.append(" ").append(p.name());return s.toString();}
    static String status(boolean installed){return installed?"Open official Google Home app":"Google Home not available";}
    private DomesticLinks(){}
}
