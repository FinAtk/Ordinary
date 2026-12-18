package org.relay.home;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import java.util.*;

/** Validate the whole picker result before any provider access or transfer. */
final class ImportSelection {
    static List<Uri> read(Intent data) {
        if(data==null)throw new IllegalArgumentException("No files selected.");
        try {
            ClipData clip=data.getClipData();
            int count=clip==null?0:clip.getItemCount();
            if(count<0||count>ImportBudget.MAX_ITEMS)throw new Rejected("Select up to 128 files at a time.");
            LinkedHashSet<Uri> selected=new LinkedHashSet<>();
            for(int i=0;i<count;i++)add(selected,clip.getItemAt(i).getUri());
            if(data.getData()!=null)add(selected,data.getData());
            if(selected.isEmpty())throw new Rejected("No files selected.");
            return new ArrayList<>(selected);
        } catch(Rejected e){throw e;}
        catch(RuntimeException e){throw new IllegalArgumentException("File selection could not be read. Select files again.");}
    }
    private static void add(Set<Uri> selected,Uri uri){
        if(!valid(uri))throw new Rejected("Selection contains an unsupported document. Select files again.");
        selected.add(uri);
        if(selected.size()>ImportBudget.MAX_ITEMS)throw new Rejected("Select up to 128 files at a time.");
    }
    static boolean valid(Uri uri){return uri!=null&&"content".equals(uri.getScheme())&&uri.getAuthority()!=null&&!uri.getAuthority().isEmpty();}
    private static final class Rejected extends IllegalArgumentException {Rejected(String message){super(message);}}
    private ImportSelection(){}
}
