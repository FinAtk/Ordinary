package org.relay.home;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.concurrent.*;
import java.security.*;

/** User-selected destination. No silent overwrite or automatic deletion of destination on failure. */
final class ExportSession {
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    static volatile boolean running;
    static volatile String result="";
    static synchronized boolean start(Context context,String id,Uri destination){
        if(running||id.isEmpty()||!"content".equals(destination.getScheme()))return false;
        Context app=context.getApplicationContext();running=true;result="";
        WORK.execute(()->{try{ImportStore.Entry chosen=null;for(ImportStore.Entry e:ImportSession.store(app).list(null))if(e.id.equals(id)){chosen=e;break;}if(chosen==null)throw new IOException("File not found");
            // Do not expose a writable URI for private originals. Only the chosen SAF document is written.
            if((app.getPackageName()+".files").equals(destination.getAuthority()))throw new IOException("Invalid destination");
            MessageDigest digest=MessageDigest.getInstance("SHA-256");long count=0;byte[] buf=new byte[128*1024];
            try(InputStream in=new FileInputStream(chosen.data);OutputStream out=app.getContentResolver().openOutputStream(destination,"w")){if(out==null)throw new IOException("Destination unavailable");int n;while((n=in.read(buf))!=-1){if(n==0)continue;digest.update(buf,0,n);out.write(buf,0,n);count+=n;}out.flush();}
            StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(java.util.Locale.ROOT,"%02x",b&255));if(count!=chosen.size||!hash.toString().equals(chosen.sha256))throw new IOException("Source verification failed");
            result="Copy written to selected location. Destination read-back not verified.";
        }catch(Exception e){result="Export could not be completed. Your Ordinary copy remains intact. Check the destination for a partial file.";}finally{running=false;}});return true;
    }
}
