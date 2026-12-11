package org.relay.home;

/** Typed rendering target. Legacy persisted route strings remain unchanged. */
final class NavigationRoute {
    enum Kind {
        HOME, PHONE, DIAL, DEVICE_PEOPLE, MESSAGES, MAIL, CAPTURE, ADD_PERSON,
        MAPS, NOTES, ORGANISER, SHOPPING, REMINDERS, TODAY, FIND, CALENDAR,
        CONNECTIVITY, TOOLS, DELIVERIES, FILES, PASSES, SETTINGS, SOUND_ATTENTION,
        SOUND_PREVIEWS, APPLICATIONS, HOME_LAYOUT, FACETIME, TRAVEL, HOME_CONTROLS,
        CAMERA, CLOCK, CALCULATOR, PERSON, COMPOSE, CHOOSE, UNKNOWN
    }
    final Kind kind;
    final String argument;
    final MessageStore.Route protocol;
    private final String legacy;

    private NavigationRoute(Kind kind, String argument, MessageStore.Route protocol, String legacy) {
        this.kind = kind;
        this.argument = argument;
        this.protocol = protocol;
        this.legacy = legacy;
    }

    String legacy() { return legacy; }

    static NavigationRoute parse(String name) {
        Kind kind;
        switch (name) {
            case "Home": kind = Kind.HOME; break;
            case "Phone": kind = Kind.PHONE; break;
            case "Dial": kind = Kind.DIAL; break;
            case "Device people": kind = Kind.DEVICE_PEOPLE; break;
            case "Messages": kind = Kind.MESSAGES; break;
            case "Mail": kind = Kind.MAIL; break;
            case "Capture": kind = Kind.CAPTURE; break;
            case "Add person": kind = Kind.ADD_PERSON; break;
            case "Maps": kind = Kind.MAPS; break;
            case "Notes": kind = Kind.NOTES; break;
            case "Organiser": kind = Kind.ORGANISER; break;
            case "Shopping": kind = Kind.SHOPPING; break;
            case "Reminders": kind = Kind.REMINDERS; break;
            case "Today": kind = Kind.TODAY; break;
            case "Find": kind = Kind.FIND; break;
            case "Calendar": kind = Kind.CALENDAR; break;
            case "Connectivity": kind = Kind.CONNECTIVITY; break;
            case "Tools": kind = Kind.TOOLS; break;
            case "Deliveries": kind = Kind.DELIVERIES; break;
            case "Files": kind = Kind.FILES; break;
            case "Passes": kind = Kind.PASSES; break;
            case "Settings": kind = Kind.SETTINGS; break;
            case "Sound & attention": kind = Kind.SOUND_ATTENTION; break;
            case "Sound previews": kind = Kind.SOUND_PREVIEWS; break;
            case "Applications": kind = Kind.APPLICATIONS; break;
            case "Home layout": kind = Kind.HOME_LAYOUT; break;
            case "FaceTime": kind = Kind.FACETIME; break;
            case "Travel": kind = Kind.TRAVEL; break;
            case "Home controls": kind = Kind.HOME_CONTROLS; break;
            case "Camera": kind = Kind.CAMERA; break;
            case "Clock": kind = Kind.CLOCK; break;
            case "Calculator": kind = Kind.CALCULATOR; break;
            default:
                if (name.startsWith("Person "))
                    return new NavigationRoute(Kind.PERSON, name.substring(7), null, name);
                if (name.startsWith("Compose ")) {
                    // Preserve the old split, enum lookup, and malformed-input behaviour.
                    String[] a = name.substring(8).split(" ");
                    return new NavigationRoute(Kind.COMPOSE, a[0], MessageStore.Route.valueOf(a[1]), name);
                }
                if (name.startsWith("Choose "))
                    return new NavigationRoute(Kind.CHOOSE, name.substring(7), null, name);
                kind = Kind.UNKNOWN;
        }
        return new NavigationRoute(kind, null, null, name);
    }
}
