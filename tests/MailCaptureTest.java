package org.relay.home;
public class MailCaptureTest {
    private static int passed;
    static void check(boolean b,String n){if(!b)throw new AssertionError(n);passed++;System.out.println("PASS "+n);}
    static void rejects(Runnable r,String n){try{r.run();throw new AssertionError(n);}catch(IllegalArgumentException expected){check(true,n);}}
    public static void main(String[] args)throws Exception{
        check(MailCapture.trackingSuggestion("Tracking number: AB123456789AU").equals("AB123456789AU"),"explicit tracking label");
        check(MailCapture.trackingSuggestion("Delivery\nTRACKING ID: 1234 5678 90\nThanks").equals("1234 5678 90"),"multiline spaced reference");
        check(MailCapture.trackingSuggestion("Tracking: 123456789\nTracking: 123456789").equals("123456789"),"repeated same candidate");
        check(MailCapture.trackingSuggestion("Tracking: 123456789\nTracking: 987654321").isEmpty(),"ambiguous references not selected");
        check(MailCapture.trackingSuggestion("Order number: 123456789").isEmpty(),"order number not tracking");
        check(MailCapture.trackingSuggestion("Tracking: https://untrusted.invalid/123456789").isEmpty(),"URL not extracted");
        check(MailCapture.trackingSuggestion("Tracking: abcdefghij").isEmpty(),"alphabetical words excluded");
        check(MailCapture.trackingSuggestion("Tracking: 1234").isEmpty(),"short reference excluded");
        check(MailCapture.trackingSuggestion(null).isEmpty(),"null input");
        check(MailCapture.trackingSuggestion("x".repeat(50001)).isEmpty(),"oversized input ignored");
        OrganiserStore.Entry n=MailCapture.seed(OrganiserStore.Kind.NOTE,"Text — 日本語\nhttps://untrusted.invalid");
        check(n.body.equals("Text — 日本語\nhttps://untrusted.invalid")&&n.title.isEmpty(),"note preserved, title requires review");
        OrganiserStore.Entry e=MailCapture.seed(OrganiserStore.Kind.EVENT,"Meet tomorrow at 2");
        check(e.when.isEmpty()&&e.body.equals("Meet tomorrow at 2"),"no fabricated calendar date");
        OrganiserStore.Entry p=MailCapture.seed(OrganiserStore.Kind.PARCEL,"DHL\nTracking no.: 1234567890");
        check(p.body.equals("1234567890")&&p.carrier.equals("OTHER")&&!p.done,"no inferred carrier or status");
        rejects(()->OrganiserStore.validate(p),"unreviewed record cannot be committed");
        rejects(()->MailCapture.seed(OrganiserStore.Kind.NOTE,"  "),"blank text rejected");
        rejects(()->MailCapture.seed(OrganiserStore.Kind.NOTE,"x".repeat(50001)),"oversized source rejected");
        for(OrganiserStore.Kind kind:new OrganiserStore.Kind[]{OrganiserStore.Kind.TASK,OrganiserStore.Kind.SHOPPING,OrganiserStore.Kind.REMINDER}){
            OrganiserStore.Entry captured=MailCapture.seed(kind,"Buy milk tomorrow");
            check(captured.kind==kind&&captured.title.isEmpty()&&captured.when.isEmpty()&&captured.body.equals("Buy milk tomorrow")&&!captured.done,"explicit review for "+kind);
            rejects(()->OrganiserStore.validate(captured),"unreviewed "+kind+" cannot be committed");
        }
        OrganiserStore.Entry reminder=MailCapture.seed(OrganiserStore.Kind.REMINDER,"Dinner at 7");
        rejects(()->OrganiserStore.validate(new OrganiserStore.Entry(reminder.id,reminder.kind,"Dinner",reminder.body,"","",false)),"reminder requires explicit date even with title");
        rejects(()->MailCapture.seed(OrganiserStore.Kind.EVENT_WEEKLY,"text"),"unsupported route rejected");
        check(MailCapture.sharedText("text/plain","https://example.invalid").equals("https://example.invalid"),"shared link retained as text");
        check(MailCapture.sharedText("text/plain",new StringBuilder("Text — 日本語")).equals("Text — 日本語"),"shared character sequence preserved");
        rejects(()->MailCapture.sharedText("image/png","text"),"unsupported MIME rejected");
        rejects(()->MailCapture.sharedText(null,"text"),"missing MIME rejected");
        rejects(()->MailCapture.sharedText("text/plain",null),"missing text rejected");
        rejects(()->MailCapture.sharedText("text/plain","  "),"blank share rejected");
        rejects(()->MailCapture.sharedText("text/plain","x".repeat(50001)),"oversized share rejected");
        // Verify that reviewed capture records actually persist in the existing store.
        java.nio.file.Path directory=java.nio.file.Files.createTempDirectory("ordinary-capture-test");
        try{
            java.io.File file=directory.resolve("entries.properties").toFile();
            OrganiserStore store=new OrganiserStore(file);
            for(OrganiserStore.Kind kind:new OrganiserStore.Kind[]{OrganiserStore.Kind.NOTE,OrganiserStore.Kind.EVENT,OrganiserStore.Kind.REMINDER,OrganiserStore.Kind.TASK,OrganiserStore.Kind.SHOPPING,OrganiserStore.Kind.PARCEL}){
                OrganiserStore.Entry draft=MailCapture.seed(kind,"Tracking: AB123456789AU");
                String date=OrganiserPlan.timed(kind)?"2026-12-05T19:00":"";
                OrganiserStore.Entry reviewed=new OrganiserStore.Entry(draft.id,kind,"Reviewed "+kind,draft.body,date,draft.carrier,false);
                store.put(reviewed);
                OrganiserStore.Entry persisted=new OrganiserStore(file).find(reviewed.id);
                check(persisted!=null&&persisted.kind==kind&&persisted.title.equals(reviewed.title)&&persisted.body.equals(reviewed.body)&&persisted.when.equals(date)&&persisted.carrier.equals(reviewed.carrier)&&!persisted.done,"reviewed "+kind+" survives store reopen");
            }
            check(store.list().size()==6,"each destination retains its own record");
        }finally{
            try(var paths=java.nio.file.Files.walk(directory)){
                for(java.nio.file.Path temporaryFile:paths.sorted(java.util.Comparator.reverseOrder()).toList())java.nio.file.Files.deleteIfExists(temporaryFile);
            }
        }
        System.out.println("Mail capture: "+passed+" checks passed");
    }
}
