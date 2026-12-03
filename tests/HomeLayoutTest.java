package org.relay.home;
import java.util.*;
public class HomeLayoutTest {
    static int checks;
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    public static void main(String[] args){
        check(HomeLayout.defaults(false,false).equals(Arrays.asList("Phone","Messages","Mail","Travel","Wallet","Organiser","Connectivity")),"legacy default shortcuts");
        check(HomeLayout.decode(null,true,true).equals(Arrays.asList("Phone","Messages","Mail","Travel","Wallet","Organiser","Connectivity","Home controls","Camera")),"legacy optional shortcuts migrate");
        check(HomeLayout.decode("",true,true).isEmpty(),"intentional empty layout retained");
        check(HomeLayout.decode("Camera|Phone|Camera|UNKNOWN|Tools|Applications",false,false).equals(Arrays.asList("Camera","Phone")),"whitelist and deduplication");
        List<String> items=HomeLayout.decode("Notes|Camera|Phone",false,false);
        check(HomeLayout.move(items,"Camera",-1)&&items.equals(Arrays.asList("Camera","Notes","Phone")),"move up");
        check(HomeLayout.move(items,"Camera",1)&&items.equals(Arrays.asList("Notes","Camera","Phone")),"move down");
        check(!HomeLayout.move(items,"Notes",-1)&&!HomeLayout.move(items,"Phone",1),"bounds preserved");
        check(!HomeLayout.move(items,"Missing",1)&&!HomeLayout.move(items,"Camera",9),"invalid moves rejected");
        check(HomeLayout.decode(HomeLayout.encode(items),true,true).equals(items),"round trip ordering");
        check(!HomeLayout.ALLOWED.contains("Tools")&&!HomeLayout.ALLOWED.contains("Applications")&&!HomeLayout.ALLOWED.contains("Find")&&!HomeLayout.ALLOWED.contains("Today"),"fixed navigation cannot be removed");
        System.out.println("Home layout checks: "+checks);
    }
}
