package org.relay.home;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class ImportStoreTest {
    private static int passed=0;
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS "+label);passed++;}
    interface Trial{void run()throws Exception;}
    static void fails(Trial t,String label)throws Exception{try{t.run();}catch(IOException e){check(true,label);return;}throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        File root=Files.createTempDirectory("relay-test-").toFile();
        try{
            ImportStore s=new ImportStore(root);byte[] bytes=new byte[524291];new Random(42).nextBytes(bytes);
            ImportStore.Entry a=s.copy(()->new ByteArrayInputStream(bytes),"DSC0001.JPG","image/jpeg","files",bytes.length,()->false,n->{});
            check(Arrays.equals(bytes,Files.readAllBytes(a.data.toPath())),"exact original bytes");
            check(a.size==bytes.length&&a.sha256.length()==64,"size and digest stored");
            check(s.list("files").size()==1,"published after verification");
            check(new ImportStore(root).list("files").get(0).id.equals(a.id),"persists after new instance");
            ImportStore.Entry duplicate=s.copy(()->new ByteArrayInputStream(bytes),"DSC0001.JPG","image/jpeg","files",bytes.length,()->false,n->{});
            check(duplicate.id.equals(a.id)&&s.list("files").size()==1,"identical duplicate reused");
            byte[] b={1,2,3};ImportStore.Entry collision=s.copy(()->new ByteArrayInputStream(b),"DSC0001.JPG","image/jpeg","files",3,()->false,n->{});
            check(!collision.id.equals(a.id)&&s.list("files").size()==2,"same name different content preserved");
            ImportStore.Entry pass=s.copy(()->new ByteArrayInputStream(b),"Ticket.pdf","application/pdf","passes",3,()->false,n->{});
            check(s.list("passes").size()==1&&s.list(null).size()==3,"separate pass category");
            fails(()->s.copy(()->new ByteArrayInputStream(b),"short","application/octet-stream","files",4,()->false,n->{}),"truncated source rejected");
            AtomicBoolean cancel=new AtomicBoolean();fails(()->s.copy(()->new ByteArrayInputStream(bytes),"cancel","application/octet-stream","files",bytes.length,cancel::get,n->cancel.set(true)),"mid-transfer cancellation");
            fails(()->s.copy(()->new InputStream(){int n=0;public int read()throws IOException{if(n++>5)throw new IOException("disconnect");return 1;}},"disconnected",null,"files",-1,()->false,n->{}),"disconnect rejected");
            check(s.list(null).size()==3&&new File(root,"staging").list().length==0,"failures leave completed files and no temporary files");
            File orphan=new File(root,"staging/previous");orphan.mkdirs();Files.write(new File(orphan,"original").toPath(),b);check(s.cleanInterrupted()==1&&s.list(null).size()==3,"restart cleanup preserves committed entries");
            check(!ImportStore.safeName("../evil\\path\n").contains("/")&&!ImportStore.safeName("../evil\\path\n").contains("\\"),"unsafe display-name separators removed");
            s.remove(collision);check(s.list("files").size()==1&&Arrays.equals(bytes,Files.readAllBytes(a.data.toPath())),"remove only selected local copy");
            check(s.list("passes").get(0).id.equals(pass.id),"pass remains independent");
            byte[] damaged=bytes.clone();damaged[0]^=1;Files.write(a.data.toPath(),damaged);
            ImportStore.Entry repaired=s.copy(()->new ByteArrayInputStream(bytes),"DSC0001.JPG","image/jpeg","files",bytes.length,()->false,n->{});
            check(!repaired.id.equals(a.id)&&Arrays.equals(bytes,Files.readAllBytes(repaired.data.toPath())),"damaged same-size copy not reused");
            ImportStore.Entry empty=s.copy(()->new ByteArrayInputStream(new byte[0]),"Empty.txt","text/plain","files",0,()->false,n->{});
            check(empty.size==0&&empty.data.isFile(),"empty document handled");
            System.out.println(passed+" checks passed");
        }finally{try(java.util.stream.Stream<Path> paths=Files.walk(root.toPath())){paths.sorted(Comparator.reverseOrder()).forEach(p->{try{Files.deleteIfExists(p);}catch(IOException e){throw new UncheckedIOException(e);}});}}
    }
}
