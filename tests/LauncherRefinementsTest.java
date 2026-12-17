package org.relay.home;
import java.util.*;

public final class LauncherRefinementsTest {
    private static int count;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        count++;
    }
    private static boolean invalid(String value) {
        try { LauncherRefinements.cleanAlias(value); return false; }
        catch (IllegalArgumentException expected) { return true; }
    }
    public static void main(String[] args) {
        check(LauncherRefinements.TOOLS.size()==30,"existing tool count");
        check(new HashSet<>(LauncherRefinements.TOOLS).size()==30,"unique tool identities");
        check(LauncherRefinements.cleanAlias("  tram  ").equals("tram"),"trim");
        check(LauncherRefinements.cleanAlias("").isEmpty(),"clear alias");
        check(LauncherRefinements.cleanAlias("a".repeat(80)).length()==80,"inclusive limit");
        check(invalid("a".repeat(81)),"over limit");
        check(invalid("one\ntwo"),"control character");
        check(invalid("one\u202Etwo"),"bidi control");
        check(invalid(null),"null");
        check(LauncherRefinements.storedAlias(null).isEmpty(),"missing preference");
        check(LauncherRefinements.storedAlias(42).isEmpty(),"wrong preference type");
        check(LauncherRefinements.storedAlias("a".repeat(81)).isEmpty(),"oversized stored preference");
        check(LauncherRefinements.storedAlias("x\ny").isEmpty(),"invalid stored preference");
        check(LauncherRefinements.storedAlias("  tram  ").equals("tram"),"valid stored preference");
        check(LauncherRefinements.keywords("Travel","myki").contains("myki"),"personal alias");
        check(LauncherRefinements.keywords("Travel", "").contains("tram"),"default alias retained");
        check(LauncherRefinements.keywords("Travel", "x\ny").contains("tram"),"invalid preference fallback");
        check(LauncherRefinements.keywords("Travel", "x\ny").indexOf('\n')<0,"invalid preference ignored");
        check(LauncherRefinements.keywords("unknown", "test").isEmpty(),"no unknown capability");
        List<LocalFind.Item> tools=new ArrayList<>();
        for(String tool:LauncherRefinements.TOOLS) tools.add(new LocalFind.Item("Tool",tool,tool,"Essential function",LauncherRefinements.keywords(tool,tool.equals("Travel")?"myki":"")));
        check(LocalFind.find(tools,"myki").get(0).id().equals("Travel"),"alias resolves canonical tool");
        check(LocalFind.find(tools,"public transport").get(0).id().equals("Travel"),"multiword alias");
        check(LocalFind.find(tools,"gmail").get(0).id().equals("Mail"),"mail alias");
        check(LocalFind.find(tools,"Wallet").get(0).id().equals("Wallet"),"existing title ranking");
        check(LocalFind.find(tools,"  ").isEmpty(),"empty search");
        check(LauncherRefinements.bucket("Élan").equals("E"),"accented label");
        check(LauncherRefinements.bucket("  Google Maps").equals("G"),"leading spaces");
        check(LauncherRefinements.bucket("123").equals("#"),"digit bucket");
        check(LauncherRefinements.bucket("東京").equals("#"),"non-Latin bucket");
        check(LauncherRefinements.bucket("").equals("#"),"empty bucket");
        check(LauncherRefinements.inBucket("東京", ""),"all includes non-Latin");
        check(LauncherRefinements.inBucket("Élan", "E"),"selected bucket");
        check(!LauncherRefinements.inBucket("Google", "E"),"other bucket excluded");
        check(LauncherRefinements.buckets(Arrays.asList("Zed","Élan","123","Apple","Zebra")).equals(Arrays.asList("A","E","Z","#")),"ordered unique buckets");
        check(LauncherRefinements.buckets(Collections.emptyList()).isEmpty(),"no applications");
        System.out.println("PASS: "+count+" assertions");
    }
}
