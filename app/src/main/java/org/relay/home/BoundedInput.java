package org.relay.home;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/** Read-only limit; exact-limit EOF accepted, first excess byte fails closed. */
final class BoundedInput extends InputStream {
    private final InputStream source;
    private long remaining;
    private boolean exceeded, closed;
    BoundedInput(InputStream source,long limit){
        this.source=Objects.requireNonNull(source);
        if(limit<0)throw new IllegalArgumentException("Negative input limit");
        remaining=limit;
    }
    private void check()throws IOException{
        if(closed)throw new IOException("Input closed");
        if(exceeded)throw new IOException("Local input limit exceeded; data retained.");
    }
    private int atLimit()throws IOException{
        if(source.read()==-1)return -1;
        exceeded=true;
        throw new IOException("Local input limit exceeded; data retained.");
    }
    @Override public int read()throws IOException{
        check();if(remaining==0)return atLimit();
        int value=source.read();if(value!=-1)remaining--;return value;
    }
    @Override public int read(byte[] bytes,int off,int len)throws IOException{
        Objects.requireNonNull(bytes);
        if(off<0||len<0||off>bytes.length-len)throw new IndexOutOfBoundsException();
        check();if(len==0)return 0;if(remaining==0)return atLimit();
        int n=source.read(bytes,off,(int)Math.min(remaining,len));
        if(n>0)remaining-=n;return n;
    }
    // Inherited skip consumes via read(); mark/reset are intentionally unsupported.
    @Override public int available()throws IOException{check();return (int)Math.min(remaining,source.available());}
    @Override public void close()throws IOException{if(!closed){closed=true;source.close();}}
}
