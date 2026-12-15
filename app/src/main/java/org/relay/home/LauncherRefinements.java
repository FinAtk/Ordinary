package org.relay.home;

import java.util.*;

/** Local, explicit launcher vocabulary and alphabet filtering. No usage observation. */
final class LauncherRefinements {
    static final int MAX_ALIAS = 80;
    static final List<String> TOOLS = Collections.unmodifiableList(Arrays.asList(
        "Phone", "Messages", "Mail", "Travel", "Wallet", "Organiser", "Notes",
        "Shopping", "Reminders", "Today", "Calendar", "Deliveries", "Connectivity",
        "Files", "Settings", "Tools", "Clock / alarm", "Weather", "Up banking", "Uber",
        "Digital driver licence", "QR scanner", "Authenticator", "Work roster",
        "Home controls", "Camera", "Applications", "Gallery", "Calculator", "Home layout"));

    static String cleanAlias(String input) {
        if (input == null || input.length() > MAX_ALIAS || input.codePoints().anyMatch(
                cp -> Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT))
            throw new IllegalArgumentException("Use up to 80 characters without control characters.");
        return input.trim();
    }

    static String storedAlias(Object value) {
        if (!(value instanceof String)) return "";
        try { return cleanAlias((String)value); }
        catch (IllegalArgumentException invalid) { return ""; }
    }

    static String keywords(String tool, String alias) {
        String defaults;
        switch (tool) {
            case "Phone": defaults = "call dial telephone"; break;
            case "Messages": defaults = "correspondence text sms whatsapp imessage"; break;
            case "Mail": defaults = "email inbox gmail"; break;
            case "Travel": defaults = "directions maps navigation train tram bus public transport ptv"; break;
            case "Wallet": defaults = "payments tickets passes loyalty boarding"; break;
            case "Organiser": defaults = "capture organise organize"; break;
            case "Notes": defaults = "remember write checklist"; break;
            case "Shopping": defaults = "groceries list"; break;
            case "Reminders": defaults = "remember alert task"; break;
            case "Calendar": defaults = "appointment schedule event"; break;
            case "Deliveries": defaults = "parcel tracking package"; break;
            case "Connectivity": defaults = "wifi network hotspot tethering"; break;
            case "Files": defaults = "documents import export storage"; break;
            case "Clock / alarm": defaults = "timer stopwatch time"; break;
            case "Authenticator": defaults = "codes 2fa verification"; break;
            case "Digital driver licence": defaults = "license identity credential"; break;
            case "Camera": defaults = "photo photograph video"; break;
            default: defaults = "";
        }
        if (!TOOLS.contains(tool)) return "";
        return (defaults + " " + storedAlias(alias)).trim();
    }

    /** A-Z rail buckets; all remaining scripts/digits/symbols are available under #. */
    static String bucket(String label) {
        String text = LocalFind.normal(label);
        if (text.isEmpty()) return "#";
        char first = text.charAt(0);
        return first >= 'a' && first <= 'z' ? String.valueOf(Character.toUpperCase(first)) : "#";
    }

    static boolean inBucket(String label, String selected) {
        return selected == null || selected.isEmpty() || bucket(label).equals(selected);
    }

    static List<String> buckets(Collection<String> labels) {
        TreeSet<String> values = new TreeSet<>();
        for (String label : labels) values.add(bucket(label));
        boolean other = values.remove("#");
        ArrayList<String> result = new ArrayList<>(values);
        if (other) result.add("#");
        return result;
    }

    private LauncherRefinements() {}
}
