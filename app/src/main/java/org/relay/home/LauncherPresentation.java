package org.relay.home;

import java.util.*;
import java.util.regex.Pattern;

/** Presentation preferences only. Never used for security, provider selection or profile access. */
final class LauncherPresentation {
    static final int MAX_RECESSED = 128;
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)*");
    enum Secondary {
        DIAL("Dial a number"), DEVICE_PEOPLE("Choose a device contact"), NATIVE_PHONE("Open phone application"),
        CAPTURE("Capture text"), REMINDERS("Reminders"), SHOPPING("Shopping list"),
        MAPS("Directions"), PASSES("Tickets and passes"), RIDE("Ride application");
        final String label;
        Secondary(String label) { this.label = label; }
    }
    static List<Secondary> secondary(String capability) {
        if ("Phone".equals(capability)) return Collections.unmodifiableList(Arrays.asList(Secondary.DIAL, Secondary.DEVICE_PEOPLE, Secondary.NATIVE_PHONE));
        if ("Organiser".equals(capability)) return Collections.unmodifiableList(Arrays.asList(Secondary.CAPTURE, Secondary.REMINDERS, Secondary.SHOPPING));
        if ("Travel".equals(capability)) return Collections.unmodifiableList(Arrays.asList(Secondary.MAPS, Secondary.PASSES, Secondary.RIDE));
        return Collections.emptyList();
    }
    static boolean validPackage(String name) {
        return name != null && !name.isEmpty() && name.length() <= 255 && PACKAGE.matcher(name).matches();
    }
    /** Reject invalid persisted state as a whole; default to full visibility. */
    static Set<String> read(Collection<?> packages) {
        try { return checked(packages); }
        catch (IllegalArgumentException ex) { return Collections.emptySet(); }
    }
    static Set<String> checked(Collection<?> packages) {
        if (packages == null || packages.size() > MAX_RECESSED) throw new IllegalArgumentException("Choose at most 128 applications.");
        Set<String> result = new LinkedHashSet<>();
        for (Object value : packages) {
            if (!(value instanceof String) || !validPackage((String)value)) throw new IllegalArgumentException("Invalid application identity.");
            result.add((String)value);
        }
        return Collections.unmodifiableSet(result);
    }
    /** Recessing affects only the normal directory; assignment and complete views ignore it. */
    static boolean visible(String packageName, Set<String> recessed, boolean includeRecessed, boolean choosingProvider) {
        return includeRecessed || choosingProvider || !recessed.contains(packageName);
    }
    private LauncherPresentation() {}
}
