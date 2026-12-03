package org.relay.home;

import java.util.*;
import java.util.regex.*;

/** Offline, explicit text capture. Never fetches links, reads inboxes or infers delivery status. */
final class MailCapture {
    static final int MAX_TEXT=50000;
    private static final Pattern TRACK=Pattern.compile("(?im)^[\\t ]*tracking(?:[\\t ]+(?:number|no\\.?|id|reference))?[\\t ]*:[\\t ]*([A-Z0-9][A-Z0-9 -]{5,79})[\\t ]*$");
    static String trackingSuggestion(String text){
        if(text==null||text.length()>MAX_TEXT)return "";
        Matcher m=TRACK.matcher(text);Set<String> candidates=new LinkedHashSet<>();
        while(m.find()){
            String s=m.group(1).trim();String compact=s.replace(" ","").replace("-","");
            if(compact.length()>=8&&compact.length()<=40&&compact.chars().filter(Character::isDigit).count()>=4)candidates.add(s);
        }
        return candidates.size()==1?candidates.iterator().next():"";
    }
    static OrganiserStore.Entry seed(OrganiserStore.Kind kind,String text){
        if(text==null||text.trim().isEmpty()||text.length()>MAX_TEXT)throw new IllegalArgumentException("Enter selected correspondence (up to 50,000 characters).");
        switch(kind){
            case NOTE: case TASK: case SHOPPING:
                return OrganiserStore.create(kind,"",text,"","");
            case EVENT: case REMINDER:
                // Dates and titles require explicit user review; do not infer a deadline.
                return OrganiserStore.create(kind,"",text,"","");
            case PARCEL: return OrganiserStore.create(kind,"",trackingSuggestion(text),"","OTHER");
            default: throw new IllegalArgumentException("Unsupported destination");
        }
    }
    static String sharedText(String mime,CharSequence text){
        if(!"text/plain".equals(mime)||text==null||text.length()>MAX_TEXT||text.toString().trim().isEmpty())throw new IllegalArgumentException("Unsupported shared text");
        return text.toString();
    }
    private MailCapture(){}
}
