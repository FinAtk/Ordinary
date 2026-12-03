package org.relay.home;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import java.util.*;
/** Read only, on demand. Calendar sync and recurrence belong to Android. */
final class DeviceAgenda {
    record Entry(long id,String title,long begin,long end,boolean allDay,String calendar) {}
    static List<Entry> read(Context context,DayWindow day)throws Exception{
        Uri.Builder b=CalendarContract.Instances.CONTENT_URI.buildUpon();ContentUris.appendId(b,day.queryStart());ContentUris.appendId(b,day.queryEnd());
        String[] columns={CalendarContract.Instances.EVENT_ID,CalendarContract.Instances.TITLE,CalendarContract.Instances.BEGIN,CalendarContract.Instances.END,CalendarContract.Instances.ALL_DAY,CalendarContract.Instances.CALENDAR_DISPLAY_NAME};
        List<Entry> items=new ArrayList<>();
        try(Cursor c=context.getContentResolver().query(b.build(),columns,CalendarContract.Instances.VISIBLE+"=1",null,CalendarContract.Instances.BEGIN+" ASC")){
            if(c==null)throw new IllegalStateException("Calendar unavailable");
            while(c.moveToNext()){long begin=c.getLong(2),end=c.getLong(3);boolean allDay=c.getInt(4)!=0;if(!day.includes(begin,end,allDay))continue;if(items.size()>=500)throw new IllegalStateException("Too many events for this view");String title=c.getString(1);items.add(new Entry(c.getLong(0),title==null||title.isBlank()?"Untitled event":title,begin,end,allDay,c.isNull(5)||c.getString(5).trim().isEmpty()?"Device calendar":c.getString(5)));}
        }return items;
    }
}
