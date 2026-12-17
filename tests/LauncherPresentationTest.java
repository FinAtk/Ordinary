package org.relay.home;
import java.util.*;

public final class LauncherPresentationTest {
    private static int count;
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        count++;
    }
    private static boolean rejects(Collection<String> names) {
        try { LauncherPresentation.checked(names); return false; }
        catch (IllegalArgumentException expected) { return true; }
    }
    public static void main(String[] args) {
        check(LauncherPresentation.secondary("Phone").equals(List.of(LauncherPresentation.Secondary.DIAL, LauncherPresentation.Secondary.DEVICE_PEOPLE, LauncherPresentation.Secondary.NATIVE_PHONE)), "phone actions explicit");
        check(LauncherPresentation.secondary("Organiser").size()==3,"organiser actions bounded");
        check(LauncherPresentation.secondary("Travel").size()==3,"travel actions bounded");
        check(LauncherPresentation.secondary("Messages").isEmpty(),"message indicator unaffected");
        check(LauncherPresentation.secondary("Home").isEmpty(),"no global interception");
        check(LauncherPresentation.secondary(null).isEmpty(),"unknown capability safe");
        for (String name : List.of("Phone","Organiser","Travel")) {
            List<LauncherPresentation.Secondary> actions=LauncherPresentation.secondary(name);
            check(new HashSet<>(actions).size()==actions.size(),"unique actions: "+name);
            check(actions.stream().allMatch(a->!a.label.isBlank()),"visible labels: "+name);
        }
        check(LauncherPresentation.validPackage("com.example.app"),"ordinary package");
        check(LauncherPresentation.validPackage("android"),"system package");
        check(LauncherPresentation.validPackage("com.example.a_2"),"digits and underscore");
        check(!LauncherPresentation.validPackage("com.example/Activity"),"reject component identity");
        check(!LauncherPresentation.validPackage("com.example..app"),"reject empty segment");
        check(!LauncherPresentation.validPackage("com.example.2app"),"reject leading digit");
        check(!LauncherPresentation.validPackage("com.example.\u202eapp"),"reject bidi formatting");
        check(!LauncherPresentation.validPackage("a".repeat(256)),"bound package name");
        check(!LauncherPresentation.validPackage(null),"null invalid");
        Set<String> selected=LauncherPresentation.checked(List.of("com.example.app"));
        check(!LauncherPresentation.visible("com.example.app",selected,false,false),"recessed in default directory");
        check(LauncherPresentation.visible("com.example.app",selected,true,false),"full directory always accessible");
        check(LauncherPresentation.visible("com.example.app",selected,false,true),"provider chooser unaffected");
        check(LauncherPresentation.visible("com.example.other",selected,false,false),"other app unaffected");
        check(LauncherPresentation.visible("com.example.app",LauncherPresentation.read(List.of()),false,false),"reset restores visibility");
        check(LauncherPresentation.visible("com.example.app",LauncherPresentation.read(List.of("com.example.app","invalid/path")),false,false),"corrupt state fails open");
        check(LauncherPresentation.read(null).isEmpty(),"missing state fails open");
        check(LauncherPresentation.read(List.of("com.example.app",42)).isEmpty(),"mixed preference types fail open");
        check(LauncherPresentation.read(Arrays.asList("com.example.app",null)).isEmpty(),"null member fails open");
        List<String> many=new ArrayList<>();for(int i=0;i<128;i++)many.add("com.example.app"+i);
        check(LauncherPresentation.checked(many).size()==128,"inclusive limit");
        many.add("com.example.extra");
        check(rejects(many),"reject over limit on save");
        check(LauncherPresentation.read(many).isEmpty(),"oversize state fails open");
        List<String> mutable=new ArrayList<>(List.of("com.example.app"));Set<String> copy=LauncherPresentation.checked(mutable);mutable.clear();
        check(copy.size()==1,"defensive snapshot");
        try { copy.clear(); throw new AssertionError("mutable snapshot"); } catch(UnsupportedOperationException expected){count++;}
        check(LauncherPresentation.checked(List.of("com.example.app","com.example.app")).size()==1,"deduplicate");
        System.out.println("PASS: "+count+" presentation assertions");
    }
}
