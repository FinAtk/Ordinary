package org.relay.home;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/** Private, immutable local copies. No Android dependency so the engine can be tested on a JVM. */
final class ImportStore {
    interface Source { InputStream open() throws IOException; }
    static final class Entry {
        final String id,name,mime,kind,sha256; final long size; final File data;
        Entry(String id, Properties p, File data) {
            this.id=id; this.data=data; name=p.getProperty("name","File");
            mime=p.getProperty("mime","application/octet-stream"); kind=p.getProperty("kind","files");
            sha256=p.getProperty("sha256",""); size=Long.parseLong(p.getProperty("size","-1"));
        }
    }
    private final File complete, staging;
    ImportStore(File root) throws IOException {
        complete=new File(root,"complete"); staging=new File(root,"staging");
        ensure(complete); ensure(staging);
    }
    private static void ensure(File f) throws IOException { if(!f.isDirectory() && !f.mkdirs()) throw new IOException("Cannot create storage"); }
    private static MessageDigest digest(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
    private static void check(BooleanSupplier cancel) throws InterruptedIOException {if(cancel.getAsBoolean())throw new InterruptedIOException("Cancelled");}
    private static void erase(File f) throws IOException {File[] children=f.listFiles();if(children!=null)for(File c:children)erase(c);if(f.exists()&&!f.delete())throw new IOException("Cannot remove temporary file");}
    static String safeName(String name){if(name==null)return "File";String n=name.replaceAll("[\\p{Cntrl}/\\\\]","_").trim();return n.isEmpty()||n.equals(".")||n.equals("..")?"File":n.substring(0,Math.min(200,n.length()));}
    /** Call only once at startup, before jobs can be submitted. */
    int cleanInterrupted() throws IOException {int count=0;File[] fs=staging.listFiles();if(fs!=null)for(File f:fs){erase(f);count++;}return count;}
    List<Entry> list(String kind) throws IOException {
        ArrayList<Entry> result=new ArrayList<>();File[] dirs=complete.listFiles();if(dirs==null)throw new IOException("Storage unavailable");
        for(File d:dirs){if(!d.isDirectory())continue;Entry e=read(d);if(kind==null||kind.equals(e.kind))result.add(e);}
        result.sort(Comparator.comparing((Entry e)->e.name,String.CASE_INSENSITIVE_ORDER).thenComparing(e->e.id));return result;
    }
    private Entry read(File dir) throws IOException {
        Properties p=new Properties();try(InputStream in=new FileInputStream(new File(dir,"metadata"))){p.load(in);}
        Entry e=new Entry(dir.getName(),p,new File(dir,"original"));
        if(!e.data.isFile()||e.size<0||e.data.length()!=e.size||!e.sha256.matches("[0-9a-f]{64}"))throw new IOException("Saved file is incomplete");return e;
    }
    ImportBudget newBatchBudget(){return ImportBudget.forBatch(staging);}
    // Single-item callers remain bounded; batch callers must reuse their allowance.
    Entry copy(Source source,String name,String mime,String kind,long expected,BooleanSupplier cancel,LongConsumer progress)throws IOException{
        return copy(source,name,mime,kind,expected,cancel,progress,newBatchBudget());
    }
    Entry copy(Source source,String name,String mime,String kind,long expected,BooleanSupplier cancel,LongConsumer progress,ImportBudget budget) throws IOException {
        if(!kind.equals("files")&&!kind.equals("passes"))throw new IllegalArgumentException("Invalid category");
        check(cancel);budget.begin(expected);if(name!=null&&name.length()>4096||mime!=null&&mime.length()>256)throw new IOException("Source metadata too long");String id=UUID.randomUUID().toString();File tmp=new File(staging,id);ensure(tmp);File data=new File(tmp,"original");
        try {
            long count=0;MessageDigest inputDigest=digest();byte[] buf=new byte[128*1024];
            try(InputStream in=source.open();FileOutputStream out=new FileOutputStream(data)) {
                if(in==null)throw new IOException("Source unavailable");int zeroReads=0;
                while(true){
                    check(cancel);int requested=budget.request(count,buf.length);int n=in.read(buf,0,requested);
                    if(n==-1)break;
                    if(n<0||n>requested)throw new IOException("Invalid source read");
                    if(n==0){if(++zeroReads>=8)throw new IOException("Source made no progress");continue;}
                    zeroReads=0;budget.received(count,n);check(cancel);budget.space(n);
                    out.write(buf,0,n);inputDigest.update(buf,0,n);count+=n;progress.accept(count);
                }out.getFD().sync();
            }
            check(cancel);if(expected>=0&&count!=expected)throw new IOException("Source size changed or transfer incomplete");
            String hash=hex(inputDigest.digest());MessageDigest outputDigest=digest();long read=0;
            try(InputStream in=new FileInputStream(data)){int n;while((n=in.read(buf))!=-1){check(cancel);if(n==0)continue;outputDigest.update(buf,0,n);read+=n;}}
            if(read!=count||!hash.equals(hex(outputDigest.digest())))throw new IOException("Copy verification failed");
            // Deduplicate only within a category, after actual bytes have been verified.
            for(Entry e:list(kind))if(e.sha256.equals(hash)&&e.name.equals(safeName(name))&&e.mime.equals(mime==null?"application/octet-stream":mime)&&matches(e,hash,cancel)){check(cancel);return e;}
            Properties p=new Properties();p.setProperty("name",safeName(name));p.setProperty("mime",mime==null?"application/octet-stream":mime);p.setProperty("kind",kind);p.setProperty("size",Long.toString(count));p.setProperty("sha256",hash);
            budget.space(8192);try(FileOutputStream out=new FileOutputStream(new File(tmp,"metadata"))){p.store(out,"RELAY local copy");out.getFD().sync();}
            check(cancel);File dest=new File(complete,id);Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE);return read(dest);
        } finally {if(tmp.exists())erase(tmp);}
    }
    private boolean matches(Entry e,String expected,BooleanSupplier cancel) throws IOException {
        MessageDigest d=digest();byte[] b=new byte[128*1024];try(InputStream in=new FileInputStream(e.data)){int n;while((n=in.read(b))!=-1){check(cancel);if(n>0)d.update(b,0,n);}}return expected.equals(hex(d.digest()));
    }
    void remove(Entry entry) throws IOException {
        if(!entry.id.matches("[0-9a-f-]{36}"))throw new IOException("Invalid entry");
        File from=new File(complete,entry.id), trash=new File(staging,"delete-"+entry.id);Files.move(from.toPath(),trash.toPath(),StandardCopyOption.ATOMIC_MOVE);erase(trash);
    }
}
