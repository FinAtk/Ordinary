package org.relay.home;
import java.net.URI;
/** Validate user-selected FaceTime invitation before browser handoff. No network requests. */
final class EssentialLinks {
    static String faceTime(String raw) {
        if(raw==null)return null;
        String v=raw.trim();
        if(v.length()>4096)return null;
        try {
            URI u=new URI(v);
            if(!"https".equalsIgnoreCase(u.getScheme()) || !"facetime.apple.com".equalsIgnoreCase(u.getHost()) || u.getRawUserInfo()!=null || u.getPort()!=-1)return null;
            // Apple invitations may carry the call identifier in the path, query or fragment.
            if((u.getRawPath()==null||u.getRawPath().isEmpty()||u.getRawPath().equals("/")) && (u.getRawQuery()==null||u.getRawQuery().isEmpty()) && (u.getRawFragment()==null||u.getRawFragment().isEmpty()))return null;
            return v;
        } catch(Exception e){return null;}
    }
}
