package org.relay.home;
import java.net.URI;
import java.util.List;
public class DesignSystemTest {
    static int checks;
    static void check(boolean pass,String name){if(!pass)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    public static void main(String[] args){
        for(int bg:new int[]{RelayDesign.BG,RelayDesign.SURFACE}){
            for(int fg:new int[]{RelayDesign.FG,RelayDesign.MUTED,RelayDesign.ACCENT,RelayDesign.ATTENTION})check(RelayDesign.contrast(fg,bg)>=4.5,"normal text contrast "+Integer.toHexString(fg)+" on "+Integer.toHexString(bg));
        }
        check(RelayDesign.contrast(0xff000000,0xffffffff)==21,"reference contrast black white");
        check(RelayDesign.contrast(RelayDesign.BG,RelayDesign.BG)==1,"identical colour contrast");
        for(int delta=-RelayDesign.GRAIN;delta<=RelayDesign.GRAIN;delta++){
            int textured=RelayDesign.grainColour(RelayDesign.BG,delta);
            for(int fg:new int[]{RelayDesign.FG,RelayDesign.MUTED,RelayDesign.ACCENT,RelayDesign.ATTENTION})check(RelayDesign.contrast(fg,textured)>=4.5,"grain contrast "+delta+" / "+Integer.toHexString(fg));
        }
        check(RelayDesign.grainColour(RelayDesign.BG,100)==RelayDesign.grainColour(RelayDesign.BG,RelayDesign.GRAIN),"grain amplitude bounded");
        check(RelayDesign.contrast(RelayDesign.BG,RelayDesign.ACCENT)>=4.5,"primary control contrast");
        check(RelayDesign.contrast(RelayDesign.FG,RelayDesign.KEY_TOP)>=4.5&&RelayDesign.contrast(RelayDesign.FG,RelayDesign.KEY_BOTTOM)>=4.5,"key surface contrast");
        check(RelayDesign.TOUCH>=48,"minimum row height");
        check(RelayDesign.FIELD>=48,"minimum field height");
        check(RelayDesign.MARGIN>=16,"content margin");
        check(DomesticLinks.PACKAGE.equals("com.google.android.apps.chromecast.app"),"official package");
        URI uri=URI.create(DomesticLinks.STORE);
        check(uri.getScheme().equals("https")&&uri.getHost().equals("play.google.com"),"official secure store host");
        check(uri.getQuery().equals("id="+DomesticLinks.PACKAGE),"store package matches handoff");
        check(DomesticLinks.status(false).contains("not available"),"missing app state");
        check(DomesticLinks.status(true).equals("Open official Google Home app"),"installed app label does not imply connection");
        var data=List.of(new LocalFind.Item("Tool","Home controls","Home controls","Essential function","Google Home lights devices speakers smart home"));
        check(LocalFind.find(data,"google home").size()==1,"home control discoverable by Google Home");
        check(LocalFind.find(data,"lights").size()==1,"home control discoverable by lighting");
        check(LocalFind.find(data," ").isEmpty(),"no unsolicited search results");
        check(DomesticLinks.PROVIDERS.size()==7,"seven supported app handoffs");
        check(DomesticLinks.preferred("missing").id().equals("google"),"invalid provider defaults to Google");
        check(DomesticLinks.ordered("ha").get(0).id().equals("ha"),"preferred provider first");
        check(DomesticLinks.ordered("ha").size()==7,"provider ordering retains all systems");
        check(DomesticLinks.PROVIDERS.stream().map(DomesticLinks.Provider::packageName).distinct().count()==7,"unique app packages");
        for(DomesticLinks.Provider p:DomesticLinks.PROVIDERS){
            URI store=URI.create(p.store());
            check(store.getScheme().equals("https")&&store.getHost().equals("play.google.com")&&store.getQuery().equals("id="+p.packageName()),"store matches "+p.id());
            check(p.status(true).contains("connection not checked"),"honest installed status "+p.id());
            check(p.status(false).equals("App unavailable"),"missing state "+p.id());
        }
        check(DomesticLinks.keywords().contains("Home Assistant")&&DomesticLinks.keywords().contains("SmartThings"),"provider keywords");
        System.out.println("Design system checks: "+checks);
    }
}
