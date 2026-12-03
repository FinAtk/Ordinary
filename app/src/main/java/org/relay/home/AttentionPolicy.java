package org.relay.home;

import java.util.LinkedHashMap;
import java.util.Objects;

/** Pure decision engine. Does not post notifications, wake screens or override Android. */
public final class AttentionPolicy {
    public enum Mode { EVERYDAY, QUIET, FOCUS, REST }
    public enum Kind { MESSAGE, PRIORITY_MESSAGE, GROUP, MAIL, DELIVERY, REMINDER, ACTION_REQUIRED, SUCCESS, CALL, ALARM, EMERGENCY }
    public enum Signal { SILENT, SOUND, VIBRATION, NATIVE }
    public record Event(String id, String conversation, Kind kind, long receivedAt, boolean foregroundConversation, boolean replayed, boolean externalOwner) {
        public Event { Objects.requireNonNull(id); Objects.requireNonNull(conversation); Objects.requireNonNull(kind); if(id.isBlank()||id.length()>256||conversation.length()>256||receivedAt<0) throw new IllegalArgumentException("Invalid event"); }
    }
    public static final long COOLDOWN_MS=60_000, STALE_MS=120_000;
    private static final int MAX_KEYS=2048;
    private final LinkedHashMap<String,Long> seen=new LinkedHashMap<>(), lastAlert=new LinkedHashMap<>();
    private static void putBounded(LinkedHashMap<String,Long> map,String key,long now) {
        map.remove(key);map.put(key,now);while(map.size()>MAX_KEYS)map.remove(map.keySet().iterator().next());
    }
    public static Signal defaultSignal(Mode mode, Kind kind) {
        Objects.requireNonNull(mode);Objects.requireNonNull(kind);
        if(kind==Kind.CALL||kind==Kind.ALARM||kind==Kind.EMERGENCY)return Signal.NATIVE;
        if(kind==Kind.GROUP||kind==Kind.MAIL||kind==Kind.DELIVERY||kind==Kind.SUCCESS)return Signal.SILENT;
        if(mode==Mode.REST)return Signal.SILENT;
        if(mode==Mode.FOCUS)return kind==Kind.PRIORITY_MESSAGE?Signal.VIBRATION:Signal.SILENT;
        if(mode==Mode.QUIET)return Signal.VIBRATION;
        return kind==Kind.MESSAGE||kind==Kind.REMINDER?Signal.VIBRATION:Signal.SOUND;
    }
    /** Priority may bypass an ordinary conversation cooldown, but never its own cooldown. */
    public synchronized Signal decide(Mode mode, Event event, long now, boolean interruptionsAllowed) {
        Objects.requireNonNull(mode);Objects.requireNonNull(event);
        Signal s=defaultSignal(mode,event.kind);
        if(s==Signal.NATIVE||event.externalOwner)return Signal.NATIVE;
        if(seen.containsKey(event.id))return Signal.SILENT;
        putBounded(seen,event.id,now);
        if(!interruptionsAllowed||event.replayed||event.foregroundConversation||now<event.receivedAt||now-event.receivedAt>STALE_MS||s==Signal.SILENT)return Signal.SILENT;
        String key=event.conversation.isEmpty()?"event:"+event.id:"conversation:"+event.conversation+(event.kind==Kind.PRIORITY_MESSAGE?":priority":":ordinary");
        Long last=lastAlert.get(key);
        if(last!=null&&(now<last||now-last<COOLDOWN_MS))return Signal.SILENT;
        putBounded(lastAlert,key,now);return s;
    }
}
