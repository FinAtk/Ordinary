package org.relay.journal;

import java.time.*;
import java.util.*;
import org.relay.backup.*;
import org.relay.restore.ReminderRestorePolicy;
import static org.relay.journal.JournalMachine.*;

public final class ReviewBindingTest {
    static int checks;
    static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    interface Task{void run();}
    static void reject(Task t){checks++;try{t.run();throw new AssertionError("Expected rejection");}catch(IllegalArgumentException expected){}}
    static final String ID="00000000-0000-0000-0000-000000000002";
    static final String H="a".repeat(64);
    static byte[] bytes(String body){
        String json="{\"schema\":1,\"entries\":[{\"id\":\""+ID+"\",\"kind\":\"NOTE\",\"title\":\"Title\",\"body\":\""+body+"\",\"when\":\"\",\"carrier\":\"\",\"done\":false}]}";
        return json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    static BackupCodec.Decoded incoming(String body)throws Exception{
        return BackupCodec.decode(new java.io.ByteArrayInputStream(bytes(body)));
    }
    interface IoTask{void run()throws java.io.IOException;}
    static void rejectIo(IoTask task)throws java.io.IOException{
        checks++;try{task.run();throw new AssertionError("Expected source rejection");}catch(java.io.IOException expected){}
    }
    static String digest(byte[] bytes)throws Exception{
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    static java.io.InputStream stream(byte[] bytes){return new java.io.ByteArrayInputStream(bytes);}
    static MergePlanner.Snapshot snap(Map<String,String> data,boolean verified){
        return new MergePlanner.Snapshot("snapshot",verified,List.of(),List.of(),Set.of(),Set.of(),true,false,Set.of(),data,0,0,30);
    }
    public static void main(String[] args)throws Exception{
        var data=new LinkedHashMap<String,String>();data.put("count","0");data.put("schema","1");
        var reverse=new LinkedHashMap<String,String>();reverse.put("schema","1");reverse.put("count","0");
        var before=snap(data,true);var reordered=snap(reverse,true);
        var input=incoming("one");var different=incoming("two");
        var skips=Map.<MergePlanner.Key,MergePlanner.Skip>of();
        var plan=MergePlanner.plan(input,before,skips,new MergePlanner.PropertiesEstimator());
        var differentPlan=MergePlanner.plan(different,before,skips,new MergePlanner.PropertiesEstimator());
        var zone=ZoneId.of("UTC");var start=Start.capture(1000,zone);
        var context=new ReminderRestorePolicy.Context("snapshot",1000,zone,1000,zone,true,Map.of(),Map.of(),Map.of());
        var choices=new ReminderRestorePolicy.Choices(true,false,Set.of(),true,false);
        var tx=UUID.fromString("00000000-0000-0000-0000-000000000001");
        var images=new EnumMap<Target,Image>(Target.class);for(Target t:Target.values())images.put(t,Image.absent());
        var after=new EnumMap<Target,Image>(images);after.put(Target.ORGANISER,new Image(true,32,H));
        var b=ReviewBinding.capture(input,H,before,skips,plan,choices,context,start,tx,7,-1,images,after);
        var marker=Marker.of(b);
        check(ReviewBinding.matches(b,marker,b),"Exact proof");
        check(!ReviewBinding.matches(b,null,b),"Missing independent marker");
        var same=ReviewBinding.capture(input,H,reordered,skips,plan,choices,context,start,tx,7,-1,images,after);
        check(b.equals(same),"Map insertion order must not affect binding");
        reject(()->ReviewBinding.capture(different,H,before,skips,plan,choices,context,start,tx,7,-1,images,after));
        var revised=ReviewBinding.capture(different,H,before,skips,differentPlan,choices,context,start,tx,7,-1,images,after);
        check(!ReviewBinding.matches(b,marker,revised),"Non-timed edit changes binding");
        var source=ReviewBinding.capture(input,"b".repeat(64),before,skips,plan,choices,context,start,tx,7,-1,images,after);
        check(!ReviewBinding.matches(b,marker,source),"Source bytes digest changes");
        var choice=new ReminderRestorePolicy.Choices(false,false,Set.of(),true,false);
        var changedChoice=ReviewBinding.capture(input,H,before,skips,plan,choice,context,start,tx,7,-1,images,after);
        check(!ReviewBinding.matches(b,marker,changedChoice),"Reviewed choices change");
        var changedGrant=new ReminderRestorePolicy.Choices(true,false,Set.of(),false,false);
        check(!ReviewBinding.matches(b,marker,ReviewBinding.capture(input,H,before,skips,plan,changedGrant,context,start,tx,7,-1,images,after)),"Grant changes");
        var alteredAfter=new EnumMap<Target,Image>(after);alteredAfter.put(Target.ORGANISER,new Image(true,32,"b".repeat(64)));
        check(!ReviewBinding.matches(b,marker,ReviewBinding.capture(input,H,before,skips,plan,choices,context,start,tx,7,-1,images,alteredAfter)),"Image changes");
        check(!ReviewBinding.matches(b,marker,ReviewBinding.capture(input,H,before,skips,plan,choices,context,start,tx,8,-1,images,after)),"Alarm generation changes");
        var later=new ReminderRestorePolicy.Context("snapshot",1000,zone,1001,zone,true,Map.of(),Map.of(),Map.of());
        reject(()->ReviewBinding.capture(input,H,before,skips,plan,choices,later,start,tx,7,-1,images,after));
        reject(()->ReviewBinding.capture(input,H,snap(data,false),skips,plan,choices,context,start,tx,7,-1,images,after));
        var unverified=new ReminderRestorePolicy.Context("snapshot",1000,zone,1000,zone,false,Map.of(),Map.of(),Map.of());
        reject(()->ReviewBinding.capture(input,H,before,skips,plan,choices,unverified,start,tx,7,-1,images,after));
        var marks=new ReminderRestorePolicy.Context("snapshot",1000,zone,1000,zone,true,Map.of(ID,LocalDateTime.of(1970,1,1,0,0)),Map.of(),Map.of());
        check(!ReviewBinding.matches(b,marker,ReviewBinding.capture(input,H,before,skips,plan,choices,marks,start,tx,7,-1,images,after)),"Operational snapshot changes");
        reject(()->ReviewBinding.capture(input,"bad",before,skips,plan,choices,context,start,tx,7,-1,images,after));
        byte[] raw=bytes("one");String rawDigest=digest(raw);
        var verified=ReviewBinding.captureVerifiedSource(stream(raw),rawDigest,before,skips,plan,choices,context,start,tx,7,-1,images,after);
        check(verified.equals(ReviewBinding.capture(input,rawDigest,before,skips,plan,choices,context,start,tx,7,-1,images,after)),"Actual source byte binding");
        byte[] whitespace=Arrays.copyOf(raw,raw.length+1);whitespace[raw.length]=' ';
        rejectIo(()->ReviewBinding.captureVerifiedSource(stream(whitespace),rawDigest,before,skips,plan,choices,context,start,tx,7,-1,images,after));
        rejectIo(()->ReviewBinding.captureVerifiedSource(stream(bytes("two")),rawDigest,before,skips,plan,choices,context,start,tx,7,-1,images,after));
        rejectIo(()->ReviewBinding.captureVerifiedSource(stream(raw),"bad",before,skips,plan,choices,context,start,tx,7,-1,images,after));
        byte[] truncated=Arrays.copyOf(raw,raw.length-1);
        rejectIo(()->ReviewBinding.captureVerifiedSource(stream(truncated),rawDigest,before,skips,plan,choices,context,start,tx,7,-1,images,after));
        System.out.println("PASS reviewed transaction binding: "+checks+" assertions; external image and reviewed digest evidence assumed");
    }
}
