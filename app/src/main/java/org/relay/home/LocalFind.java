package org.relay.home;
import java.text.Normalizer;
import java.util.*;
/** Bounded, local, explicit selection search. No network, history or automatic launches. */
final class LocalFind {
    static final class Item {
        private final String kind,id,title,detail,normalizedTitle,hay;
        Item(String kind,String id,String title,String detail,String keywords){this.kind=kind;this.id=id;this.title=title;this.detail=detail;this.normalizedTitle=normal(title);this.hay=normal(title+" "+kind+" "+detail+" "+keywords);}
        String kind(){return kind;} String id(){return id;} String title(){return title;} String detail(){return detail;}
    }
    static String normal(String s){return Normalizer.normalize(s==null?"":s,Normalizer.Form.NFKD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim();}
    static List<Item> find(List<Item> items,String query){
        String q=normal(query);if(q.isEmpty()||q.length()>160)return Collections.emptyList();
        String[] terms=q.split("\\s+");List<Item> matches=new ArrayList<>();
        for(Item i:items){if(Arrays.stream(terms).allMatch(i.hay::contains))matches.add(i);}
        matches.sort(Comparator.comparingInt((Item i)->rank(i.normalizedTitle,q)).thenComparing(i->i.normalizedTitle).thenComparing(Item::kind).thenComparing(Item::id));
        return new ArrayList<>(matches.subList(0,Math.min(30,matches.size())));
    }
    private static int rank(String t,String q){return t.equals(q)?0:t.startsWith(q)?1:t.contains(q)?2:3;}
}
