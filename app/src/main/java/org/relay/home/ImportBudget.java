package org.relay.home;

import java.io.File;
import java.io.IOException;
import java.util.function.LongSupplier;

/** One allowance per serial, explicitly selected batch. */
final class ImportBudget {
    // Proposed policy; values require owner review and physical-device trials.
    static final long MIB=1024L*1024, GIB=1024*MIB;
    static final long FILE_LIMIT=4*GIB, BATCH_LIMIT=8*GIB, RESERVE=512*MIB;
    static final int MAX_ITEMS=128;
    static boolean acceptsCount(int count){return count>0&&count<=MAX_ITEMS;}
    static ImportBudget forBatch(File directory){
        return new ImportBudget(FILE_LIMIT,BATCH_LIMIT,MAX_ITEMS,RESERVE,directory::getUsableSpace);
    }
    final long fileLimit, batchLimit, reserve;
    private final int attemptLimit;
    private final LongSupplier usable;
    private long spent;
    private long activeFileLimit;
    private int attempts;
    ImportBudget(long fileLimit,long batchLimit,int attemptLimit,long reserve,LongSupplier usable){
        if(fileLimit<=0||batchLimit<=0||attemptLimit<=0||reserve<0||usable==null)throw new IllegalArgumentException("Invalid import limits");
        this.fileLimit=fileLimit;this.batchLimit=batchLimit;this.attemptLimit=attemptLimit;this.reserve=reserve;this.usable=usable;
    }
    long remaining(){return batchLimit-spent;}
    void begin(long expected)throws IOException{
        if(attempts>=attemptLimit)throw new IOException("Batch item limit reached");
        attempts++;
        if(remaining()==0)throw new IOException("Batch byte limit reached");
        if(expected < -1)throw new IOException("Invalid source size");
        if(expected>=0&&expected>Math.min(fileLimit,remaining()))throw new IOException("Source exceeds import limit");
        space(expected<0?0:expected);
        activeFileLimit=expected<0?fileLimit:expected;
    }
    void space(long write)throws IOException{
        long free=usable.getAsLong();
        if(free<reserve||write>free-reserve)throw new IOException("Insufficient storage reserve");
    }
    long room(long count){return Math.min(activeFileLimit-count,remaining());}
    int request(long count,int capacity){long room=room(count);return room>=capacity?capacity:(int)room+1;}
    void received(long count,int n)throws IOException{
        long room=room(count);
        spent+=Math.min((long)n,remaining()); // Failed reads consume allowance; the final EOF probe may read one excess byte.
        if(n>room)throw new IOException("Import byte limit reached");
    }
}
