package com.jbatomic.sms;
/** Portable SMS fallback; not a native RCS reaction. */
final class ReactionText {
    static final String[] EMOJI={"👍","❤️","😂","😮","😢","😡"};
    static String compose(String emoji,String body,String fallback){
        boolean valid=false;for(String e:EMOJI)if(e.equals(emoji)){valid=true;break;}if(!valid)throw new IllegalArgumentException("Invalid reaction");
        String quote=body==null?"":body.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]+"," ").trim();
        if(quote.isEmpty()||quote.equals("Pièce jointe MMS")||quote.equals("MMS attachment"))quote=fallback;
        int n=quote.codePointCount(0,quote.length());if(n>44)quote=quote.substring(0,quote.offsetByCodePoints(0,44))+"…";
        return emoji+" « "+quote+" »";
    }
}