package org.relay.home;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class DirectoryProjectionTest {
    static int checks;
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);checks++;}
    // MessageStore.read begins with file.exists; count actual reader entries, not disk I/O.
    static final class CountingFile extends File {
        int reads;
        CountingFile(Path path){super(path.toString());}
        @Override public boolean exists(){reads++;return super.exists();}
    }
    static String id(int i){return new UUID(0,i+1).toString();}
    static void seed(Path file,int n)throws IOException{
        Properties p=new Properties();p.setProperty("schema","1");p.setProperty("count",String.valueOf(n));
        for(int i=0;i<n;i++){
            String id=id(i),b="person."+id+".";p.setProperty("id."+i,id);p.setProperty(b+"name",i==0?"Zoë":i==1?"Alex":"Person "+i);p.setProperty(b+"phone",String.valueOf(10000000+i));p.setProperty(b+"preferred","SMS");
            for(MessageStore.Route r:MessageStore.Route.values()){
                p.setProperty(b+"draft."+r+".body",i%3==0&&r==MessageStore.Route.SMS?"draft":"  ");
                p.setProperty(b+"draft."+r+".attachment",i%3==1&&r==MessageStore.Route.WHATSAPP?id(900):"");
            }
            p.setProperty(b+"handoff.count","30");for(int j=0;j<30;j++)p.setProperty(b+"handoff."+j,"SMS,"+j+",false");
        }
        try(OutputStream out=Files.newOutputStream(file)){p.store(out,"synthetic");}
    }
    static boolean legacy(MessageStore s,MessageStore.Person p,Map<String,MessageStore.Draft> pending)throws IOException{
        boolean has=false;for(MessageStore.Route r:MessageStore.Route.values()){
            MessageStore.Draft d=pending.get(p.id+" "+r.name());if(d==null)d=s.getDraft(p.id,r);if(!d.empty())has=true;
        }return has;
    }
    static void parity(MessageStore s,MessageStore.DirectorySnapshot snapshot,Set<String> close,String q,Map<String,MessageStore.Draft> overlay)throws IOException{
        List<MessageStore.Person> old=PhoneDirectory.ordered(s.list(),close,q);List<DirectoryRows.Row> rows=DirectoryRows.filter(snapshot,close,q,overlay);
        check(old.size()==rows.size(),"row count");for(int i=0;i<old.size();i++){
            check(old.get(i).id.equals(rows.get(i).person.id),"order");check(legacy(s,old.get(i),overlay)==rows.get(i).hasDraft,"draft parity");
        }
    }
    public static void main(String[] args)throws Exception{
        Path p=Files.createTempFile("directory-projection-",".properties");try{
            for(int n:new int[]{0,1,10,50,250}){
                seed(p,n);byte[] original=Files.readAllBytes(p);CountingFile f=new CountingFile(p);MessageStore s=new MessageStore(f);long start=System.nanoTime();MessageStore.DirectorySnapshot snap=s.directorySnapshot();double ms=(System.nanoTime()-start)/1e6;
                check(f.reads==1,"one actual read");check(snap.people().size()==n,"count");
                Set<String> close=new HashSet<>(Arrays.asList(id(0),id(4)));Map<String,MessageStore.Draft> pending=new HashMap<>();pending.put(id(0)+" SMS",new MessageStore.Draft("",""));pending.put(id(2)+" IMESSAGE",new MessageStore.Draft("draft",""));pending.put(id(999)+" SMS",new MessageStore.Draft("orphan",""));
                for(String q:Arrays.asList("","zoe","Alex","000000","Person 1","none","x".repeat(161))){DirectoryRows.filter(snap,close,q,pending);}
                check(f.reads==1,"no storage read on filtering");
                check(Arrays.equals(original,Files.readAllBytes(p)),"projection and filters do not modify file");
                if(n<=50)for(String q:Arrays.asList("","zoe","Alex","000000","Person 1","none","x".repeat(161)))parity(s,snap,close,q,pending);
                else {int readsBefore=f.reads;parity(s,snap,close,"",Collections.emptyMap());check(f.reads-readsBefore==751,"legacy full directory reader entries");System.out.println("legacy 250-contact reader entries=751");parity(s,snap,close,"zoe",pending);parity(s,snap,close,"Alex",pending);parity(s,snap,close,"Person 249",pending);}
                try{snap.people().clear();throw new AssertionError("mutable people");}catch(UnsupportedOperationException expected){checks++;}
                if(n>0){check(snap.hasDraft(id(0),MessageStore.Route.SMS),"saved flag remains after pending clear");check(!DirectoryRows.filter(snap,close,"zoe",pending).get(0).hasDraft,"pending clear takes precedence");check(DirectoryRows.filter(snap,close,"zoe",Collections.emptyMap()).get(0).hasDraft,"pending overlay not retained");}
                System.out.printf(Locale.ROOT,"contacts=%d snapshotReads=1 filterReads=0 hostSnapshotMs=%.3f%n",n,ms);
            }
            seed(p,3);MessageStore s=new MessageStore(p.toFile());MessageStore.DirectorySnapshot old=s.directorySnapshot();s.remove(id(0));MessageStore.DirectorySnapshot next=s.directorySnapshot();check(old.people().size()==3&&next.people().size()==2,"immutable old projection; explicit refresh sees delete");
            seed(p,3);MessageStore.DirectorySnapshot first=s.directorySnapshot();
            MessageStore other=new MessageStore(p.toFile());other.saveDraft(id(1),MessageStore.Route.WHATSAPP,new MessageStore.Draft("",""));other.prefer(id(1),MessageStore.Route.IMESSAGE);
            MessageStore.DirectorySnapshot fresh=s.directorySnapshot();check(first.hasDraft(id(1),MessageStore.Route.WHATSAPP)&&!fresh.hasDraft(id(1),MessageStore.Route.WHATSAPP),"explicit refresh sees cross-instance draft clear");
            check(first.people().stream().filter(x->x.id.equals(id(1))).findFirst().get().preferred==MessageStore.Route.SMS,"old preference unchanged");
            check(fresh.people().stream().filter(x->x.id.equals(id(1))).findFirst().get().preferred==MessageStore.Route.IMESSAGE,"fresh preference");
            try{fresh.hasDraft(id(999),MessageStore.Route.SMS);throw new AssertionError("unknown person accepted");}catch(IllegalArgumentException expected){checks++;}
            Properties invalid=new Properties();try(InputStream in=Files.newInputStream(p)){invalid.load(in);}invalid.setProperty("person."+id(1)+".handoff.0","SMS,1,false,extra");try(OutputStream out=Files.newOutputStream(p)){invalid.store(out,"synthetic malformed history");}
            byte[] malformed=Files.readAllBytes(p);try{s.directorySnapshot();throw new AssertionError("malformed history accepted");}catch(IOException expected){checks++;}check(Arrays.equals(malformed,Files.readAllBytes(p)),"malformed history untouched");
            Files.writeString(p,"schema=broken\n");byte[] damaged=Files.readAllBytes(p);try{s.directorySnapshot();throw new AssertionError("corrupt accepted");}catch(IOException expected){checks++;}check(Arrays.equals(damaged,Files.readAllBytes(p)),"corruption untouched");
            Files.delete(p);check(s.directorySnapshot().people().isEmpty(),"missing store empty");check(!Files.exists(p),"no write on read");System.out.println("Checks: "+checks);
        }finally{Files.deleteIfExists(p);}
    }
}
