package org.relay.home;

import java.io.OutputStream;
import java.io.IOException;

/** Testable ordering contract. The platform still enforces access at open/write. */
final class ReviewedExport {
    interface Authorise { boolean allowed() throws Exception; }
    interface Payload { byte[] read() throws Exception; }
    interface Destination { OutputStream open() throws Exception; }
    enum Result { REFUSED, NOT_WRITTEN, POSSIBLY_PARTIAL, WRITTEN }
    private ReviewedExport() {}
    static Result write(Authorise authorise, Payload payload, Destination destination) {
        if (!permitted(authorise)) return Result.REFUSED;
        final byte[] bytes;
        try { bytes=payload.read(); if(bytes==null) return Result.NOT_WRITTEN; }
        catch(Exception ex) { return Result.NOT_WRITTEN; }
        if (!permitted(authorise)) return Result.REFUSED;
        // An attempted open can truncate a provider document even if it subsequently fails.
        try (OutputStream out=destination.open()) {
            if(out==null) throw new IOException("Destination unavailable");
            out.write(bytes);
            out.flush();
        } catch(Exception ex) { return Result.POSSIBLY_PARTIAL; }
        return Result.WRITTEN;
    }
    private static boolean permitted(Authorise authorise) {
        try { return authorise.allowed(); } catch(Exception ex) { return false; }
    }
}
