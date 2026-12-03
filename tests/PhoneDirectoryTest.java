package org.relay.home;
import java.util.*;
public class PhoneDirectoryTest {
    static int checks;
    static void check(boolean yes,String name){if(!yes)throw new AssertionError(name);checks++;System.out.println("PASS "+name);}
    static void rejects(String v){try{PhoneDirectory.dialNumber(v);throw new AssertionError("Accepted invalid input: "+v);}catch(IllegalArgumentException expected){check(true,"reject invalid number "+v);}}
    public static void main(String[] args){
        check(PhoneDirectory.dialNumber("+61 (400) 123-456").equals("+61400123456"),"international number");
        check(PhoneDirectory.dialNumber("0400 123 456").equals("0400123456"),"domestic number");
        check(PhoneDirectory.dialNumber("000").equals("000"),"emergency number accepted for native handoff only");
        for(String invalid:new String[]{null,"","12","+","1234567890123456","tel:0400123456","0400123456;123","0400123456,123","*123#","000\n123","123?x","123+45"})rejects(invalid);
        check(PhoneDirectory.matches("Élodie","0400123456","elodie"),"accent-insensitive name");
        check(PhoneDirectory.matches("Alex","+61400123456","400 123"),"formatted partial number");
        check(!PhoneDirectory.matches("Alex","0400123456","other"),"nonmatching name");
        check(!PhoneDirectory.matches("Alex","0400123456","---"),"empty digits not wildcard");
        check(!PhoneDirectory.matches("Alex","0400123456","a".repeat(161)),"bounded query");
        var a=new MessageStore.Person("a","Alex","0400123456",MessageStore.Route.SMS);
        var b=new MessageStore.Person("b","Zoe","0400123457",MessageStore.Route.SMS);
        var c=new MessageStore.Person("c","Élodie","0400123458",MessageStore.Route.WHATSAPP);
        var people=List.of(a,b,c);
        check(PhoneDirectory.ordered(people,Set.of("b"),"").equals(List.of(b,a,c)),"close contacts first then alphabetical");
        check(PhoneDirectory.ordered(people,Set.of("b"),"elodie").equals(List.of(c)),"search includes non-priority contacts");
        check(PhoneDirectory.ordered(people,Set.of("missing"),"").equals(List.of(a,c,b)),"stale priority ignored");
        check(people.equals(List.of(a,b,c)),"source list unchanged");
        var n1=new PhoneDirectory.Number("Alex","0400123456");var n2=new PhoneDirectory.Number("Alex","0400 123 456");var n3=new PhoneDirectory.Number("Alex","0400123457");
        check(PhoneDirectory.results(List.of(n1,n2,n3),"Alex").size()==2,"duplicate rows collapsed; distinct numbers preserved");
        check(new PhoneDirectory.Number(null,"123").name.equals("Unnamed contact"),"null name fallback");
        var many=new ArrayList<PhoneDirectory.Number>();for(int i=0;i<100;i++)many.add(new PhoneDirectory.Number("Person "+i,String.format("0400123%03d",i)));
        check(PhoneDirectory.results(many,"").size()==80,"bounded results");
        check(PhoneDirectory.results(many,"Person 99").size()==1,"filter before truncation");
        check(PhoneDirectory.results(many,"unknown").isEmpty(),"no match state");
        System.out.println("Phone directory checks: "+checks);
    }
}
