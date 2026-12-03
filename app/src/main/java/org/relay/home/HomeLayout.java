package org.relay.home;
import java.util.*;
/** Version-independent shortcut ordering. Navigation/recovery links are not configurable. */
final class HomeLayout {
    static final List<String> ALLOWED=Collections.unmodifiableList(Arrays.asList("Phone","Messages","Mail","Travel","Wallet","Organiser","Connectivity","Camera","Home controls","Calendar","Notes","Shopping","Reminders","Clock","Gallery","Calculator"));
    static List<String> defaults(boolean camera,boolean domestic){
        List<String> result=new ArrayList<>(ALLOWED.subList(0,7));
        if(domestic)result.add("Home controls");
        if(camera)result.add("Camera");
        return result;
    }
    static List<String> decode(String value,boolean camera,boolean domestic){
        if(value==null)return defaults(camera,domestic);
        List<String> result=new ArrayList<>();
        for(String item:value.split("\\|",-1))if(ALLOWED.contains(item)&&!result.contains(item))result.add(item);
        return result;
    }
    static String encode(List<String> items){return String.join("|",decode(String.join("|",items),false,false));}
    static boolean move(List<String> items,String name,int delta){
        if(delta!=1&&delta!=-1)return false;
        int from=items.indexOf(name),to=from+delta;
        if(from<0||to<0||to>=items.size())return false;
        Collections.swap(items,from,to);return true;
    }
}
