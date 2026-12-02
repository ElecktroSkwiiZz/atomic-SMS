package com.jbatomic.sms;
import java.util.*;
final class SpamRanges {
    private static final Set<String> NPV=Set.of("0162","0163","0270","0271","0377","0378","0424","0425","0568","0569","0948","0949");
    static String number(String raw){String n=AddressIdentity.basic(raw,"FR");return n.matches("\\+33[1-9][0-9]{8}")?"0"+n.substring(3):"";}
    static String official(String raw){String n=number(raw);return n.length()==10&&NPV.contains(n.substring(0,4))?n.substring(0,4):"";}
    static boolean validPrefix(String p){return p!=null&&p.matches("0[1-9][0-9]{2,6}");}
    static boolean blocked(String raw,Set<String> exact,Set<String> ranges,Set<String> allowed){String n=number(raw);if(n.isEmpty())return false;if(allowed.contains(n))return false;if(exact.contains(n))return true;for(int len=4;len<=8;len++)if(ranges.contains(n.substring(0,len)))return true;return false;}
    static String first(String p){return p+"0".repeat(10-p.length());}
    static String last(String p){return p+"9".repeat(10-p.length());}
    static Map<String,Integer> suggestions(Set<String> evidence,Set<String> exact,Set<String> ranges,Set<String> allowed,Set<String> dismissed){
        Map<String,Integer> counts=new TreeMap<>();Map<String,Integer> narrow=new TreeMap<>();Set<String> numbers=new HashSet<>(evidence);numbers.addAll(exact);
        for(String n:numbers){if(!n.matches("0[1-9][0-9]{8}")||allowed.contains(n))continue;String p=official(n);if(!p.isEmpty())counts.merge(p,1,Integer::sum);else if(exact.contains(n))narrow.merge(n.substring(0,6),1,Integer::sum);}
        for(Map.Entry<String,Integer> e:narrow.entrySet())if(e.getValue()>=2)counts.put(e.getKey(),e.getValue());
        counts.keySet().removeIf(p->dismissed.contains(p)||ranges.stream().anyMatch(p::startsWith));return counts;
    }
}