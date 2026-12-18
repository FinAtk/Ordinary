package org.relay.home;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;

public final class ImportBoundsTest {
    static int checks;
    static void check(boolean b,String name){if(!b)throw new AssertionError(name);checks++;}
    interface Attempt {void run()throws Exception;}
    static void refuse(String label,Attempt a)throws Exception{try{a.run();throw new AssertionError("accepted: "+label);}catch(IOException expected){checks++;}}
    static byte[] data(int n){byte[] b=new byte[n];Arrays.fill(b,(byte)42);return b;}
    static ImportBudget budget(long file,long batch,int attempts){return new ImportBudget(file,batch,attempts,0,()->Long.MAX_VALUE);}
    static ImportStore.Entry copy(ImportStore s,byte[] b,String name,long expected,ImportBudget cap)throws IOException{return s.copy(()->new ByteArrayInputStream(b),name,"application/octet-stream","files",expected,()->false,n->{},cap);}
    static void intact(ImportStore s,Path root,ImportStore.Entry seed)throws IOException{check(Arrays.equals(data(4),Files.readAllBytes(seed.data.toPath())),"saved bytes preserved");try(java.util.stream.Stream<Path> p=Files.list(root.resolve("staging"))){check(p.count()==0,"staging clean");}}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("ordinary-import-bounds");try{
            ImportStore s=new ImportStore(root.toFile());ImportStore.Entry seed=copy(s,data(4),"existing",4,budget(8,8,1));
            ImportBudget exact=budget(8,8,1);check(copy(s,data(8),"exact",-1,exact).size==8,"exact EOF accepted");check(exact.remaining()==0,"exact budget consumed");intact(s,root,seed);
            ImportBudget excess=budget(8,64,4);refuse("first excess byte",()->copy(s,data(9),"excess",-1,excess));check(excess.remaining()==55,"failed read charged including probe");intact(s,root,seed);
            AtomicBoolean opened=new AtomicBoolean();refuse("declared oversize",()->s.copy(()->{opened.set(true);return new ByteArrayInputStream(data(1));},"declared",null,"files",9,()->false,n->{},budget(8,64,1)));check(!opened.get(),"oversize preflight avoids opening provider");intact(s,root,seed);
            ImportBudget lied=budget(8,64,1);refuse("underreported size",()->copy(s,data(9),"lied",1,lied));check(lied.remaining()==62,"underreport rejected at first excess byte");intact(s,root,seed);
            AtomicLong underreportedRead=new AtomicLong(),underreportedWritten=new AtomicLong();
            ImportBudget declaredSmall=budget(1024*1024,1024*1024,2);
            refuse("responsive provider claiming one byte",()->s.copy(()->new InputStream(){public int read(){throw new AssertionError();}public int read(byte[] b,int o,int n){Arrays.fill(b,o,o+n,(byte)3);underreportedRead.addAndGet(n);return n;}},"declared-small",null,"files",1,()->false,underreportedWritten::set,declaredSmall));
            check(underreportedRead.get()==2,"only declared bytes plus EOF probe read");check(underreportedWritten.get()<=1,"no excess bytes written");check(declaredSmall.remaining()==1024*1024-2,"failed probe bytes charged");intact(s,root,seed);
            AtomicLong zeroRead=new AtomicLong();ImportBudget claimedEmpty=budget(8,16,2);
            refuse("nonempty source claims zero bytes",()->s.copy(()->new ByteArrayInputStream(data(8)){public synchronized int read(byte[] b,int o,int n){int v=super.read(b,o,n);if(v>0)zeroRead.addAndGet(v);return v;}},"claimed-empty",null,"files",0,()->false,n->{throw new AssertionError("wrote bytes");},claimedEmpty));
            check(zeroRead.get()==1&&claimedEmpty.remaining()==15,"empty claim probes only one byte");intact(s,root,seed);
            check(copy(s,data(3),"following unknown",-1,claimedEmpty).size==3,"next source resets declared ceiling");
            check(copy(s,data(1),"known exact",1,budget(8,8,1)).size==1,"known exact accepted");
            refuse("size mismatch within cap",()->copy(s,data(3),"short",4,budget(8,8,1)));intact(s,root,seed);
            ImportBudget batch=budget(8,12,3);copy(s,data(8),"batch1",-1,batch);refuse("batch ceiling",()->copy(s,data(5),"batch2",-1,batch));check(batch.remaining()==0,"batch exhausted");refuse("batch exhausted",()->copy(s,data(1),"batch3",-1,batch));intact(s,root,seed);
            ImportBudget failed=budget(8,12,3);refuse("failed copy charged",()->copy(s,data(6),"failed",7,failed));check(failed.remaining()==6,"failed copy spent six");copy(s,data(6),"retry-other",6,failed);check(failed.remaining()==0,"failures and successes share budget");
            ImportBudget dup=budget(8,8,2);check(copy(s,data(4),"existing",4,dup).id.equals(seed.id),"dedup same ID");check(dup.remaining()==4,"duplicate charged");
            ImportBudget attempts=budget(8,8,1);copy(s,data(0),"empty",0,attempts);refuse("item ceiling",()->copy(s,data(0),"empty2",0,attempts));
            AtomicInteger calls=new AtomicInteger();refuse("zero read no progress",()->s.copy(()->new InputStream(){public int read(){throw new AssertionError();}public int read(byte[] b,int o,int n){calls.incrementAndGet();return 0;}},"zero",null,"files",-1,()->false,n->{},budget(8,8,1)));check(calls.get()==8,"bounded consecutive zero reads");intact(s,root,seed);
            check(copy(s,data(0),"empty distinct",0,budget(8,8,1)).size==0,"empty file accepted");
            AtomicLong free=new AtomicLong(10000);ImportBudget low=new ImportBudget(8,8,1,1000,free::get);refuse("storage reserve falls",()->s.copy(()->{free.set(1001);return new ByteArrayInputStream(data(8));},"low",null,"files",-1,()->false,n->{},low));check(low.remaining()==0,"read charged before failed storage check");intact(s,root,seed);
            refuse("storage preflight",()->copy(s,data(8),"preflight",8,new ImportBudget(8,8,1,1000,()->1007)));
            refuse("metadata reserve",()->copy(s,data(2),"metadata",2,new ImportBudget(8,8,1,1000,()->9000)));intact(s,root,seed);
            refuse("negative provider size",()->copy(s,data(1),"size",-2,budget(8,8,1)));
            refuse("long name",()->copy(s,data(1),"x".repeat(4097),-1,budget(8,8,1)));intact(s,root,seed);
            AtomicBoolean cancel=new AtomicBoolean();refuse("cancel after read",()->s.copy(()->new ByteArrayInputStream(data(8)){public synchronized int read(byte[] b,int o,int n){int v=super.read(b,o,n);cancel.set(true);return v;}},"cancel",null,"files",-1,cancel::get,n->{},budget(8,8,1)));intact(s,root,seed);
            refuse("provider throws",()->s.copy(()->new InputStream(){public int read()throws IOException{throw new IOException("synthetic");}},"io",null,"files",-1,()->false,n->{},budget(8,8,1)));intact(s,root,seed);
            refuse("invalid read return",()->s.copy(()->new InputStream(){public int read(){return -1;}public int read(byte[] b,int o,int n){return n+1;}},"invalid",null,"files",-1,()->false,n->{},budget(8,8,1)));intact(s,root,seed);
            check(s.list("files").stream().noneMatch(e->Arrays.asList("excess","declared","lied","short","batch2","failed","zero","low","metadata","cancel","io","invalid").contains(e.name)),"no failed import published");
            // Infinite responsive provider, no giant allocation: cap plus a single EOF probe.
            AtomicLong supplied=new AtomicLong(),progress=new AtomicLong();long cap=2L*1024*1024;
            refuse("unending stream",()->s.copy(()->new InputStream(){public int read(){throw new AssertionError();}public int read(byte[] b,int o,int n){Arrays.fill(b,o,o+n,(byte)3);supplied.addAndGet(n);return n;}},"unending",null,"files",-1,()->false,progress::set,budget(cap,cap,1)));
            check(supplied.get()==cap+1,"one excess byte read");check(progress.get()==cap,"no excess byte written");intact(s,root,seed);
            // Short intermittent zero reads are tolerated, not treated as EOF.
            AtomicInteger zero=new AtomicInteger();ImportStore.Entry intermittent=s.copy(()->new ByteArrayInputStream(data(6)){public synchronized int read(byte[] b,int o,int n){if(zero.getAndIncrement()%2==0)return 0;return super.read(b,o,n);}},"intermittent",null,"files",-1,()->false,n->{},budget(8,8,1));check(intermittent.size==6,"intermittent zero reads preserve file");
            refuse("long MIME",()->s.copy(()->new ByteArrayInputStream(data(1)),"mime","x".repeat(257),"files",-1,()->false,n->{},budget(8,8,1)));intact(s,root,seed);
            System.out.println("Import bounds checks: "+checks+" passed");
        }finally{try(java.util.stream.Stream<Path> files=Files.walk(root)){for(Path p:files.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
    }
}
