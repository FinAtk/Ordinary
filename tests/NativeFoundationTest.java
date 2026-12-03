package org.relay.home;
import java.time.*;
import java.util.*;
public class NativeFoundationTest {
    static int checks;
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    static LocalFind.Item item(String kind,String id,String title,String detail,String keys){return new LocalFind.Item(kind,id,title,detail,keys);}
    public static void main(String[] args){
        List<LocalFind.Item> items=List.of(item("People","1","Álex","Saved contact","0400123456"),item("Note","2","Coffee with Alex","Saved locally","Saturday morning"),item("File","3","DSC001.ARW","Saved locally","image/raw"),item("Tool","4","Wallet","Essential function",""));
        check(LocalFind.find(items,"alex").size()==2,"accent insensitive");
        check(LocalFind.find(items,"alex").get(0).id().equals("1"),"exact title ranks first");
        check(LocalFind.find(items,"COFFEE alex").size()==1,"all terms case insensitive");
        check(LocalFind.find(items,"Saturday morning").get(0).id().equals("2"),"note text searchable");
        check(LocalFind.find(items,"0400123456").get(0).id().equals("1"),"number search");
        check(LocalFind.find(items,"  ").isEmpty(),"empty query does not list everything");
        check(LocalFind.find(items,"unavailable").isEmpty(),"no false matches");
        check(LocalFind.find(items,"a".repeat(161)).isEmpty(),"bounded query");
        ArrayList<LocalFind.Item> many=new ArrayList<>();for(int i=0;i<100;i++)many.add(item("Note",""+i,"Test "+i,"",""));
        check(LocalFind.find(many,"test").size()==30,"bounded results");
        check(LocalFind.find(items,"wallet").get(0).kind().equals("Tool"),"curated tool search");
        check(items.size()==4,"source list unchanged");
        DayWindow d=new DayWindow(LocalDate.of(2026,12,3),ZoneId.of("Australia/Melbourne"));
        check(d.start(false)<d.start(true),"local and UTC midnight differ");
        check(d.queryStart()==d.start(false)&&d.queryEnd()==d.end(true),"query includes both time bases");
        check(d.includes(d.start(true),d.end(true),true),"all day UTC event included");
        check(!d.includes(d.end(true),d.end(true)+86400000,true),"tomorrow all day excluded");
        check(d.includes(d.start(false)-1000,d.start(false)+1000,false),"overnight event included");
        check(!d.includes(d.start(false)-1000,d.start(false),false),"previous event ending at midnight excluded");
        check(!d.includes(d.end(false),d.end(false)+1000,false),"next day timed event excluded");
        check(d.includes(d.start(false),d.start(false),false),"instant event at midnight included");
        DayWindow spring=new DayWindow(LocalDate.of(2026,10,4),ZoneId.of("Australia/Melbourne"));
        check(spring.end(false)-spring.start(false)==23*3600000L,"spring daylight saving day is 23 hours");
        DayWindow fall=new DayWindow(LocalDate.of(2026,4,5),ZoneId.of("Australia/Melbourne"));
        check(fall.end(false)-fall.start(false)==25*3600000L,"autumn daylight saving day is 25 hours");
        check(MessageIndicator.qualifies("com.whatsapp",null,"msg",false),"WhatsApp message");
        check(MessageIndicator.qualifies("custom.sms","custom.sms","msg",false),"default SMS provider");
        check(MessageIndicator.qualifies("com.google.android.apps.messaging",null,"msg",false),"Google Messages");
        check(!MessageIndicator.qualifies("com.whatsapp",null,"call",false),"calls not classified as message dots");
        check(!MessageIndicator.qualifies("com.whatsapp",null,"alarm",false),"alarms not classified as messages");
        check(!MessageIndicator.qualifies("com.whatsapp",null,null,false),"unknown category not assumed message");
        check(!MessageIndicator.qualifies("com.whatsapp",null,"msg",true),"ongoing event ignored");
        check(!MessageIndicator.qualifies("unrecognised.app",null,"msg",false),"unrecognised package ignored");
        check(!MessageIndicator.qualifies(null,null,"msg",false),"missing package ignored");
        System.out.println("Native foundation checks: "+checks);
    }
}
