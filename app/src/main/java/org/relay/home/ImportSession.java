package org.relay.home;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** One user-initiated batch. No service, no network requests, no Activity retained. */
final class ImportSession {
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static ImportStore store;
    static volatile boolean running,cancel;
    static volatile int total,completed,failed;
    static volatile long bytes;
    static volatile String current="", phase="", result="";
    static synchronized ImportStore store(Context context) throws IOException {
        if(store==null){ImportStore candidate=new ImportStore(new File(context.getFilesDir(),"library"));int cleaned=candidate.cleanInterrupted();store=candidate;if(cleaned>0)result="An earlier transfer was interrupted. Completed copies are retained. Select the remaining files again.";}return store;
    }
    static synchronized boolean start(Context context,List<Uri> uris,String kind){
        if(running||!ImportBudget.acceptsCount(uris.size()))return false;
        for(Uri u:uris)if(!ImportSelection.valid(u))return false;
        Context app=context.getApplicationContext();List<Uri> batch=new ArrayList<>(uris);running=true;cancel=false;total=batch.size();completed=failed=0;bytes=0;result="";current="";phase="Preparing";
        WORK.execute(()->{try{ImportStore target=store(app);ImportBudget budget=target.newBatchBudget();ContentResolver cr=app.getContentResolver();for(Uri u:batch){if(cancel||budget.remaining()==0)break;bytes=0;current="Selected file";phase="Reading and verifying";
            try{String name="File";long expected=-1;try(Cursor c=cr.query(u,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()){if(!c.isNull(0))name=c.getString(0);if(!c.isNull(1))expected=c.getLong(1);}}current=name==null||name.length()>4096?"Selected file":ImportStore.safeName(name);String mime=cr.getType(u);target.copy(()->cr.openInputStream(u),name,mime,kind,expected,()->cancel,n->bytes=n,budget);completed++;}
            catch(Exception e){if(cancel)break;failed++;}}
            result=completed+" of "+total+" files available locally."+(failed>0?" "+failed+" could not be copied. Check the source, transfer limits and available storage.":"")+(!cancel&&completed+failed<total?" Batch limit reached. Select remaining files again.":"")+(cancel?" Transfer stopped. Select remaining files again.":"");
        }catch(Exception e){result="Local storage unavailable. No source files were changed.";}finally{running=false;}});return true;
    }
}
