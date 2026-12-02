package com.jbatomic.sms;
/** Exact provider identity only; identical messages are independent. */
final class SmsPreviewState {
    static boolean terminal(int type){return type==2||type==5;}
    static boolean canReplace(long expected,long actual,boolean mms,int type){return expected>=0&&expected==actual&&!mms&&terminal(type);}
}