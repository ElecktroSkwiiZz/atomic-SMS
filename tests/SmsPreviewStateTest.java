package com.jbatomic.sms;
public final class SmsPreviewStateTest{
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){check(SmsPreviewState.canReplace(8,8,false,2));check(SmsPreviewState.canReplace(8,8,false,5));check(!SmsPreviewState.canReplace(8,9,false,2));check(!SmsPreviewState.canReplace(8,8,true,2));check(!SmsPreviewState.canReplace(-1,-1,false,2));check(!SmsPreviewState.canReplace(8,8,false,4));check(!SmsPreviewState.canReplace(8,8,false,6));check(!SmsPreviewState.terminal(-1));System.out.println("SMS preview state tests passed");}
}