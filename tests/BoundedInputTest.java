package org.relay.home;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class BoundedInputTest {
    static int checks;
    static void check(boolean b,String n){if(!b)throw new AssertionError(n);checks++;}
    interface Op {void run()throws IOException;}
    static void rejects(Op op)throws IOException{try{op.run();throw new AssertionError("expected IOException");}catch(IOException expected){checks++;}}
    public static void main(String[] args)throws Exception{
        for(int cap=0;cap<64;cap++)for(int len=0;len<70;len++){
            byte[] bytes=new byte[len];new Random(7).nextBytes(bytes);
            for(int chunk:new int[]{1,3,64}){
                var in=new BoundedInput(new ByteArrayInputStream(bytes),cap);var out=new ByteArrayOutputStream();byte[] buf=new byte[chunk];
                if(len<=cap){int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);check(Arrays.equals(bytes,out.toByteArray()),"exact bytes");check(in.read()==-1,"EOF");}
                else {rejects(()->{int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);});check(out.size()==cap,"no excess bytes passed");rejects(()->in.read());}
                in.close();rejects(()->in.read());
            }
        }
        var in=new BoundedInput(new ByteArrayInputStream(new byte[12]),10);check(!in.markSupported(),"mark unsupported");rejects(in::reset);check(in.skip(10)==10,"skip consumes limit");rejects(()->in.skip(1));
        // A growing file that passed a hypothetical initial length check must still be rejected.
        Path f=Files.createTempFile("ordinary-limit-", ".bin");try{
            Files.write(f,new byte[7]);check(Files.size(f)<10,"initial below cap");
            try(var growth=new BoundedInput(Files.newInputStream(f),10)){
                Files.write(f,new byte[10],StandardOpenOption.APPEND);rejects(()->{while(growth.read()!=-1){}});
            }
            check(Files.size(f)==17,"read-only");
        }finally{Files.delete(f);}
        // Properties parser must not stop early on excess bytes (even comment-only tail).
        byte[] valid="schema=1\ncount=0\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] longer=Arrays.copyOf(valid,valid.length+20);Arrays.fill(longer,valid.length,longer.length,(byte)'#');
        var p=new Properties();p.load(new BoundedInput(new ByteArrayInputStream(valid),valid.length));check("0".equals(p.getProperty("count")),"exact cap properties");
        rejects(()->new Properties().load(new BoundedInput(new ByteArrayInputStream(longer),valid.length)));
        // Exercise the actual MessageStore read and mutation entry points at the existing cap.
        Path storePath=Files.createTempFile("ordinary-store-limit-", ".properties");
        try {
            // Short comments avoid a giant Properties parser line; exact byte cap.
            byte[] header="schema=1\ncount=0\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            byte[] comment=("#"+"x".repeat(78)+"\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            try(OutputStream stream=new BufferedOutputStream(Files.newOutputStream(storePath))){
                stream.write(header);long left=MessageStore.MAX_BYTES-header.length;
                while(left>=comment.length){stream.write(comment);left-=comment.length;}
                if(left>0){stream.write('#');for(long i=1;i<left;i++)stream.write('x');}
            }
            MessageStore store=new MessageStore(storePath.toFile());
            check(Files.size(storePath)==MessageStore.MAX_BYTES,"exact store cap");
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(storePath));
            check(store.list().isEmpty(),"exact-cap valid store reads");
            check(Arrays.equals(digest,java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(storePath))),"read retains file bytes");
            Files.write(storePath,new byte[]{'x'},StandardOpenOption.APPEND);
            check(Files.size(storePath)==MessageStore.MAX_BYTES+1,"one byte above cap");
            byte[] oversized=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(storePath));
            rejects(store::list);
            rejects(()->store.add("New person","0400123456",MessageStore.Route.SMS));
            check(Arrays.equals(oversized,java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(storePath))),"failed mutation retains oversize file");
            try(java.nio.channels.SeekableByteChannel channel=Files.newByteChannel(storePath,StandardOpenOption.WRITE)){channel.truncate(MessageStore.MAX_BYTES);}
            check(store.list().isEmpty(),"explicit truncation to original bytes restores valid read");
            check(Arrays.equals(digest,java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(storePath))),"restored bytes match original");
        } finally {Files.delete(storePath);}
        // Closing a wrapper closes its underlying source once, including after overflow.
        final int[] closes={0};
        var source=new ByteArrayInputStream(new byte[]{1,2}){public void close(){closes[0]++;}};
        var bounded=new BoundedInput(source,1);
        check(bounded.read()==1,"first byte");rejects(bounded::read);bounded.close();bounded.close();
        check(closes[0]==1,"underlying stream closed exactly once");
        System.out.println("PASS bounded input: "+checks+" checks");
    }
}
