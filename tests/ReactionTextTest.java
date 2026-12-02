package com.jbatomic.sms;
public final class ReactionTextTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        check(ReactionText.compose("❤️","Bonjour","MMS").equals("❤️ « Bonjour »"));
        check(ReactionText.compose("👍","a\nb","MMS").equals("👍 « a b »"));
        check(ReactionText.compose("😂","","Photo MMS").equals("😂 « Photo MMS »"));
        check(ReactionText.compose("😮","Pièce jointe MMS","Photo MMS").equals("😮 « Photo MMS »"));
        String s=ReactionText.compose("😢","😀".repeat(50),"MMS");check(s.equals("😢 « "+"😀".repeat(44)+"… »"));
        try{ReactionText.compose("abc","text","MMS");throw new AssertionError();}catch(IllegalArgumentException expected){}
        System.out.println("Reaction text tests passed");
    }
}