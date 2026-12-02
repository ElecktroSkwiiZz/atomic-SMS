package com.jbatomic.sms;
// Test-only adapter; production normalization is also covered by AddressIdentityTest.
final class Messages {
    static String normalized(String number){return AddressIdentity.basic(number,"FR");}
    static void migrateIdentityPreferences(android.content.Context c){}
}