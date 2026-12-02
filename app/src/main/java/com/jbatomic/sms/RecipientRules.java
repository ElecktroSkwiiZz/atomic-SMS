package com.jbatomic.sms;
import java.text.Normalizer;
import java.util.Locale;
final class RecipientRules {
    private static String folded(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);}
    static boolean validNumber(String s){if(s==null)return false;String raw=s.trim();if(raw.length()>64||!raw.matches("[+0-9 ()-]+"))return false;String compact=raw.replaceAll("[ ()-]","");return compact.matches("\\+?[0-9]{1,20}");}
    static boolean matches(String searchKey,String number,String query){if(query==null||query.isEmpty())return true;if(folded(searchKey).contains(folded(query)))return true;String q=query.replaceAll("[ ()-]","");if(!q.matches("\\+?[0-9]+"))return false;String n=number.replaceAll("[ ()-]","");if(n.contains(q))return true;if(n.startsWith("+33"))return ("0"+n.substring(3)).contains(q);if(n.startsWith("0"))return ("+33"+n.substring(1)).contains(q);return false;}
}