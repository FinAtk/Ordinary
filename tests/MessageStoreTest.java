package org.relay.home;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class MessageStoreTest {
    private static int count;
    private static void check(boolean b,String name){if(!b)throw new AssertionError(name);System.out.println("PASS "+name);count++;}
    interface Checked {void run()throws Exception;}
    private static void rejects(Checked f,String name)throws Exception{try{f.run();throw new AssertionError(name);}catch(IllegalArgumentException|IOException e){check(true,name);}}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("relay-msg-test");File file=dir.resolve("messages.properties").toFile();try{
            MessageStore s=new MessageStore(file);MessageStore.Route sms=MessageStore.Route.SMS,wa=MessageStore.Route.WHATSAPP,im=MessageStore.Route.IMESSAGE;
            check(s.list().isEmpty(),"Empty directory");
            MessageStore.Person b=s.add("  Zoe  ","+61 (400) 123-456",sms);MessageStore.Person a=s.add("Alex","0400111222",wa);
            check(b.name.equals("Zoe")&&b.phone.equals("+61400123456"),"Normalised identity");
            check(s.list().get(0).id.equals(a.id),"Alphabetic people directory");
            rejects(()->s.add("Duplicate","+61 400 123 456",sms),"Duplicate normalised number rejected");
            rejects(()->s.add("Invalid","0400?body=x",sms),"Invalid routing address rejected");
            rejects(()->s.add("  ","12345",sms),"Empty name rejected");
            check(s.getDraft(b.id,sms).empty(),"New draft empty");
            String attachment=UUID.randomUUID().toString();
            s.saveDraft(b.id,sms,new MessageStore.Draft("Hello 🌿\nTomorrow?",attachment));
            s.saveDraft(b.id,wa,new MessageStore.Draft("WhatsApp text",""));
            s.saveDraft(b.id,im,new MessageStore.Draft("iMessage draft",""));
            MessageStore reopened=new MessageStore(file);
            check(reopened.getDraft(b.id,sms).body.equals("Hello 🌿\nTomorrow?"),"Unicode and line breaks survive reopen");
            check(reopened.getDraft(b.id,sms).attachment.equals(attachment),"Attachment identity persists");
            check(reopened.getDraft(b.id,wa).body.equals("WhatsApp text")&&reopened.getDraft(b.id,im).body.equals("iMessage draft"),"Separate route drafts");
            check(reopened.getDraft(a.id,wa).empty(),"Separate person drafts");
            reopened.prefer(b.id,wa);check(new MessageStore(file).get(b.id).preferred==wa,"Explicit preference persists");
            check(!reopened.getDraft(b.id,sms).empty(),"Changing preference preserves original draft");
            rejects(()->reopened.saveDraft(b.id,sms,new MessageStore.Draft("x","../other")),"Attachment path rejected");
            rejects(()->reopened.saveDraft(b.id,sms,new MessageStore.Draft("x".repeat(12001),"")),"Oversize draft rejected");
            check(reopened.getDraft(b.id,sms).attachment.equals(attachment),"Failed validation retains previous draft");
            check(MessageStore.capability(im)==MessageStore.Capability.DRAFT_ONLY,"iMessage explicitly unavailable");
            rejects(()->reopened.recordHandoff(b.id,im,123,false),"Unavailable route cannot log composer handoff");
            rejects(()->reopened.recordHandoff(a.id,sms,123,false),"Empty draft cannot log handoff");
            reopened.recordHandoff(b.id,sms,123,true);reopened.recordHandoff(b.id,wa,124,false);
            List<MessageStore.Handoff> h=new MessageStore(file).history(b.id);
            check(h.size()==2&&h.get(0).route==wa&&h.get(1).attachment,"Handoff metadata persists, latest first");
            check(!reopened.getDraft(b.id,sms).empty(),"Handoff does not clear draft");
            check(reopened.history(a.id).isEmpty(),"Handoff history isolated by person");
            for(int i=0;i<32;i++)reopened.recordHandoff(b.id,wa,200+i,false);
            check(reopened.history(b.id).size()==30&&reopened.history(b.id).get(0).at==231,"Bounded history preserves recent events");
            reopened.saveDraft(b.id,sms,new MessageStore.Draft("",""));
            check(reopened.getDraft(b.id,sms).empty()&&!reopened.getDraft(b.id,wa).empty(),"Explicit clear scoped to service");
            reopened.remove(a.id);check(reopened.list().size()==1&&reopened.get(b.id).name.equals("Zoe"),"Remove person leaves other records intact");
            rejects(()->reopened.get(a.id),"Removed identity unavailable");
            byte[] before=Files.readAllBytes(file.toPath());Files.writeString(file.toPath(),"schema=broken\n");byte[] damaged=Files.readAllBytes(file.toPath());
            rejects(()->reopened.add("New","123456",sms),"Corrupt store refuses overwrite");
            check(Arrays.equals(damaged,Files.readAllBytes(file.toPath())),"Corrupt store preserved");
            Files.write(file.toPath(),before);check(reopened.get(b.id).name.equals("Zoe"),"Existing valid data can be restored");
            System.out.println("MessageStore: "+count+" checks passed");
        }finally{try(java.util.stream.Stream<Path> paths=Files.walk(dir)){paths.sorted(Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(IOException ignored){}});}}
    }
}
