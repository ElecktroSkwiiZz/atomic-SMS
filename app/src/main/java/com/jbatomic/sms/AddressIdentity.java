package com.jbatomic.sms;
import java.util.Locale;
final class AddressIdentity {
    private AddressIdentity(){}
    static String basic(String address,String region){
        if(address==null)return "";
        String a=address.trim();
        // Do not turn short codes, sender IDs, email or groups into phone numbers.
        if(!a.matches("[+0-9 ()\\-\\u00a0\\u202f]+"))return a.toLowerCase(Locale.ROOT);
        String n=a.replaceAll("[ ()\\-\\u00a0\\u202f]","");
        if(!n.matches("\\+?[0-9]+"))return a.toLowerCase(Locale.ROOT);
        if(n.matches("00[1-9][0-9]{6,14}"))n="+"+n.substring(2);
        if("FR".equalsIgnoreCase(region)&&n.matches("0[1-9][0-9]{8}"))n="+33"+n.substring(1);
        return n;
    }
}