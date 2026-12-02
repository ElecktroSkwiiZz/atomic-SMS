package com.jbatomic.sms;
import android.content.*;
import java.util.*;
final class SpamStore {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("spam_rules",0);}
    static final class State{
        final Set<String> exact,ranges,allowed,evidence,dismissed;
        State(SharedPreferences p){exact=copy(p,"exact");ranges=copy(p,"ranges");allowed=copy(p,"allowed");evidence=copy(p,"evidence");dismissed=copy(p,"dismissed");}
        boolean blocked(String n){return SpamRanges.blocked(n,exact,ranges,allowed);}
        Map<String,Integer> suggestions(){return SpamRanges.suggestions(evidence,exact,ranges,allowed,dismissed);}
    }
    private static Set<String> copy(SharedPreferences p,String key){return new HashSet<>(p.getStringSet(key,Collections.emptySet()));}
    static State state(Context c){return new State(prefs(c));}
    static synchronized void observe(Context c,String raw){String n=SpamRanges.number(raw);if(n.isEmpty()||SpamRanges.official(n).isEmpty())return;SharedPreferences p=prefs(c);Set<String> seen=copy(p,"evidence");if(seen.size()>=512||!seen.add(n))return;p.edit().putStringSet("evidence",seen).apply();}
    static synchronized void number(Context c,String raw,boolean block){String n=SpamRanges.number(raw);if(n.isEmpty())return;SharedPreferences p=prefs(c);State s=new State(p);if(block){s.exact.add(n);s.allowed.remove(n);}else{s.exact.remove(n);s.allowed.add(n);}p.edit().putStringSet("exact",s.exact).putStringSet("allowed",s.allowed).apply();}
    static synchronized void range(Context c,String prefix,boolean block){if(!SpamRanges.validPrefix(prefix))return;SharedPreferences p=prefs(c);State s=new State(p);if(block){s.ranges.add(prefix);s.dismissed.remove(prefix);}else{s.ranges.remove(prefix);s.dismissed.add(prefix);}p.edit().putStringSet("ranges",s.ranges).putStringSet("dismissed",s.dismissed).apply();}
    static synchronized void dismiss(Context c,String prefix){SharedPreferences p=prefs(c);Set<String> d=copy(p,"dismissed");d.add(prefix);p.edit().putStringSet("dismissed",d).apply();}
    static synchronized void removeException(Context c,String raw){SharedPreferences p=prefs(c);Set<String> s=copy(p,"allowed");s.remove(raw);p.edit().putStringSet("allowed",s).apply();}
}