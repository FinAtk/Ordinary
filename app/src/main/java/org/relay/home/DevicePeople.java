package org.relay.home;
import android.content.Context;
import android.database.Cursor;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import java.util.*;
/** Read-only snapshot, fetched only when requested. No persistent contact cache. */
final class DevicePeople {
    static final class Snapshot {
        final List<PhoneDirectory.Number> numbers; final boolean limited;
        Snapshot(List<PhoneDirectory.Number> numbers,boolean limited){this.numbers=numbers;this.limited=limited;}
    }
    static Snapshot read(Context c){
        List<PhoneDirectory.Number> out=new ArrayList<>();int count=0;
        try(Cursor cursor=c.getContentResolver().query(Phone.CONTENT_URI,new String[]{Phone.DISPLAY_NAME,Phone.NUMBER},null,null,Phone.DISPLAY_NAME+" ASC")){
            if(cursor==null)throw new IllegalStateException("Contact provider unavailable");
            while(cursor.moveToNext()){
                if(++count>PhoneDirectory.MAX_DEVICE_ROWS)return new Snapshot(out,true);
                if(Thread.currentThread().isInterrupted())throw new IllegalStateException("Read cancelled");
                try{out.add(new PhoneDirectory.Number(cursor.getString(0),cursor.getString(1)));}catch(IllegalArgumentException ignored){}
            }
        }
        return new Snapshot(out,false);
    }
    private DevicePeople(){}
}
