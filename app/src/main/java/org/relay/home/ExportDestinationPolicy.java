package org.relay.home;

/** Review-only policy for a user-selected organiser export. No Android dependency. */
final class ExportDestinationPolicy {
    private ExportDestinationPolicy() {}
    static boolean shape(String scheme, boolean hierarchical, String encodedAuthority,
                         String decodedAuthority, String encodedPath, String fragment,
                         String ownAuthority) {
        if (!"content".equals(scheme) || !hierarchical || fragment != null ||
            encodedAuthority == null || !encodedAuthority.equals(decodedAuthority) ||
            !authority(encodedAuthority) || !authority(ownAuthority) ||
            encodedAuthority.equalsIgnoreCase(ownAuthority)) return false;
        // No user/profile qualifiers, percent escapes, ports or ambiguous authority syntax.
        // Paths are opaque document IDs, not filesystem paths; never decode or rewrite them.
        return encodedPath != null && encodedPath.length() > 1 && encodedPath.charAt(0) == '/';
    }
    private static boolean authority(String v) {
        if (v == null || v.isEmpty() || v.length() > 255) return false;
        for (int i=0;i<v.length();i++) {
            char c=v.charAt(i);
            if (!(c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9'||c=='.'||c=='_'||c=='-')) return false;
        }
        return true;
    }
    static boolean evidence(boolean resultWriteGrant, boolean liveExplicitWriteGrant,
                            boolean documentUri, int providerUid, int ownUid) {
        return resultWriteGrant && liveExplicitWriteGrant && documentUri &&
            providerUid >= 0 && ownUid >= 0 && providerUid != ownUid;
    }
}
