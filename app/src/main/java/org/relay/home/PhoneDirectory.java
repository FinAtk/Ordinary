package org.relay.home;
import java.util.*;
/** Local presentation logic. No call placement, provider writes or network operations. */
final class PhoneDirectory {
    static final int MAX_DEVICE_ROWS=2000, MAX_RESULTS=80;
    static String dialNumber(String input){
        if(input==null)throw new IllegalArgumentException("Enter a phone number.");
        // Deliberately no service codes, pauses, waits or URI delimiters.
        return MessageStore.phone(input);
    }
    static boolean matches(String name,String number,String query){
        String q=LocalFind.normal(query);if(q.length()>160)return false;if(q.isEmpty())return true;
        if(LocalFind.normal(name).contains(q))return true;
        if(q.matches("\\+?[0-9 ()-]+")){String digits=q.replaceAll("[^0-9]","");return !digits.isEmpty()&&number.replaceAll("[^0-9]","").contains(digits);}
        return false;
    }
    static List<MessageStore.Person> ordered(List<MessageStore.Person> people,Set<String> close,String query){
        List<MessageStore.Person> result=new ArrayList<>();
        for(MessageStore.Person p:people)if(matches(p.name,p.phone,query))result.add(p);
        result.sort(Comparator.comparing((MessageStore.Person p)->!close.contains(p.id)).thenComparing(p->LocalFind.normal(p.name)).thenComparing(p->p.id));return result;
    }
    static final class Number {
        final String name,number;
        Number(String name,String number){this.name=name==null||name.trim().isEmpty()?"Unnamed contact":name;this.number=dialNumber(number);}
    }
    static List<Number> results(List<Number> input,String query){
        List<Number> filtered=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(Number n:input)if(matches(n.name,n.number,query)&&seen.add(n.name+"\u0000"+n.number))filtered.add(n);
        filtered.sort(Comparator.comparing((Number n)->LocalFind.normal(n.name)).thenComparing(n->n.number));
        return new ArrayList<>(filtered.subList(0,Math.min(MAX_RESULTS,filtered.size())));
    }
    private PhoneDirectory(){}
}
