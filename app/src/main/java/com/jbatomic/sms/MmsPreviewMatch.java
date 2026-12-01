package com.jbatomic.sms;
final class MmsPreviewMatch {
    private MmsPreviewMatch(){}
    static boolean matches(long floor,long started,String to,int sim,String body,boolean media,long id,long date,String actualTo,int actualSim,String actualBody,boolean actualMedia){
        if(floor<0||id<=floor||date<started/1000*1000||!to.equals(actualTo)||sim!=actualSim||media!=actualMedia)return false;
        // The provider adds a display-only label when an MMS has no text.
        if(media&&body.isEmpty())return actualBody.isEmpty()||actualBody.equals("Pièce jointe MMS")||actualBody.equals("MMS attachment");
        return body.equals(actualBody);
    }
}