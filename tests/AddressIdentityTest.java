package com.jbatomic.sms;
public final class AddressIdentityTest{
    static void same(String a,String b){if(!AddressIdentity.basic(a,"FR").equals(AddressIdentity.basic(b,"FR")))throw new AssertionError("Expected equivalent format");}
    static void different(String a,String b){if(AddressIdentity.basic(a,"FR").equals(AddressIdentity.basic(b,"FR")))throw new AssertionError("Unexpected merge");}
    public static void main(String[] args){
        same("06 12 34 56 78","+33612345678");same("0033612345678","06-12-34-56-78");
        same("06\u00a012\u202f34 56 78","+33612345678");different("36123","0033612345678");different("+33612345678","+44612345678");different("BANK","BANK2");different("0612345678","0712345678");different("+33612345678, +33612345679","+33612345678");
        if(!AddressIdentity.basic("0612345678","GB").equals("0612345678"))throw new AssertionError("Region must be respected");
        System.out.println("Address identity tests passed");
    }
}