package org.relay.home;

import java.util.*;

public class NavigationRouteTest {
    private static final String[] FIXED = {"Home", "Phone", "Dial", "Device people", "Messages", "Mail", "Capture", "Add person", "Maps", "Notes", "Organiser", "Shopping", "Reminders", "Today", "Find", "Calendar", "Connectivity", "Tools", "Deliveries", "Files", "Passes", "Settings", "Sound & attention", "Sound previews", "Applications", "Home layout", "FaceTime", "Travel", "Home controls", "Camera", "Clock", "Calculator"};
    private static final String[] KINDS = {"HOME", "PHONE", "DIAL", "DEVICE_PEOPLE", "MESSAGES", "MAIL", "CAPTURE", "ADD_PERSON", "MAPS", "NOTES", "ORGANISER", "SHOPPING", "REMINDERS", "TODAY", "FIND", "CALENDAR", "CONNECTIVITY", "TOOLS", "DELIVERIES", "FILES", "PASSES", "SETTINGS", "SOUND_ATTENTION", "SOUND_PREVIEWS", "APPLICATIONS", "HOME_LAYOUT", "FACETIME", "TRAVEL", "HOME_CONTROLS", "CAMERA", "CLOCK", "CALCULATOR"};
    private static int checks;
    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
        checks++;
    }
    // Independent dispatch oracle: original HomeActivity render contract.
    private static List<String> legacy(String name) {
        Objects.requireNonNull(name);
        int index = Arrays.asList(FIXED).indexOf(name);
        if (index >= 0) return List.of(KINDS[index]);
        if (name.startsWith("Person ")) return List.of("PERSON", name.substring(7));
        if (name.startsWith("Compose ")) {
            String[] a = name.substring(8).split(" ");
            return List.of("COMPOSE", a[0], MessageStore.Route.valueOf(a[1]).name());
        }
        if (name.startsWith("Choose ")) return List.of("CHOOSE", name.substring(7));
        return List.of("UNKNOWN");
    }
    private static void compare(String name) {
        List<String> expected;
        try { expected = legacy(name); }
        catch (RuntimeException old) {
            try { NavigationRoute.parse(name); }
            catch (RuntimeException actual) {
                check(actual.getClass() == old.getClass(), "exception parity: " + name);
                return;
            }
            throw new AssertionError("legacy error unexpectedly accepted: " + name);
        }
        NavigationRoute actual = NavigationRoute.parse(name);
        List<String> result = new ArrayList<>();
        result.add(actual.kind.name());
        if (actual.argument != null) result.add(actual.argument);
        if (actual.protocol != null) result.add(actual.protocol.name());
        check(expected.equals(result), "dispatch parity: " + name);
        check(name.equals(actual.legacy()), "exact raw route retention: " + name);
    }
    public static void main(String[] args) {
        for (String name : FIXED) compare(name);
        for (String name : Arrays.asList(null, "", "Unknown", "home", "Home ", "Person", "Person ", "Person a b", "Choose", "Choose ", "Choose Home controls", "Choose slot with spaces", "Compose", "Compose ", "Compose a", "Compose a ", "Compose a UNKNOWN", "Compose a sms", "Compose a  SMS", "Compose  SMS", "Compose a SMS extra", "Compose a SMS ", "Compose a\tSMS")) compare(name);
        for (String id : List.of("550e8400-e29b-41d4-a716-446655440000", "missing", "a", "", "a b", "é")) {
            compare("Person " + id);
            for (MessageStore.Route protocol : MessageStore.Route.values()) compare("Compose " + id + " " + protocol.name());
        }
        for (String slot : HomeLayout.ALLOWED) compare("Choose " + slot);
        System.out.println("PASS navigation route parity: " + checks + " checks");
    }
}
