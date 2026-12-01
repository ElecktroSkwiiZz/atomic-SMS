package com.jbatomic.sms;
public final class MmsPreviewMatchTest{
    private static boolean match(long id,long date,String to,int sim,String body,boolean media){
        return MmsPreviewMatch.matches(100,1234567,"+33600000000",2,"",true,id,date,to,sim,body,media);
    }
    public static void main(String[] args){
        if(!match(101,1234000,"+33600000000",2,"Pièce jointe MMS",true))throw new AssertionError("MMS timestamp precision");
        if(match(100,1234000,"+33600000000",2,"",true))throw new AssertionError("old row");
        if(match(101,1233000,"+33600000000",2,"",true))throw new AssertionError("old time");
        if(match(101,1234000,"+33600000001",2,"",true))throw new AssertionError("wrong recipient");
        if(match(101,1234000,"+33600000000",3,"",true))throw new AssertionError("wrong SIM");
        if(match(101,1234000,"+33600000000",2,"",false))throw new AssertionError("missing media");
        if(match(101,1234000,"+33600000000",2,"different text",true))throw new AssertionError("wrong text");
        if(!MmsPreviewMatch.matches(10,1234567,"a",1,"hello",true,11,1234000,"a",1,"hello",true))throw new AssertionError("caption");
        System.out.println("MMS preview matching tests passed");
    }
}