package org.relay.home;
import java.util.*;
/** Pure screen projection; overlay keys are the existing HomeActivity draftKey spelling. */
final class DirectoryRows {
    static final class Row {
        final MessageStore.Person person;
        final boolean hasDraft;
        Row(MessageStore.Person person,boolean hasDraft){this.person=person;this.hasDraft=hasDraft;}
    }
    static List<Row> filter(MessageStore.DirectorySnapshot snapshot,Set<String> close,String query,Map<String,MessageStore.Draft> pending){
        List<Row> result=new ArrayList<>();
        for(MessageStore.Person person:PhoneDirectory.ordered(snapshot.people(),close,query)){
            boolean hasDraft=false;
            for(MessageStore.Route route:MessageStore.Route.values()){
                MessageStore.Draft overlay=pending.get(person.id+" "+route.name());
                if(overlay!=null?!overlay.empty():snapshot.hasDraft(person.id,route))hasDraft=true;
            }
            result.add(new Row(person,hasDraft));
        }
        return Collections.unmodifiableList(result);
    }
    private DirectoryRows(){}
}
