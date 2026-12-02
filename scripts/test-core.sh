#!/usr/bin/env bash
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac -d "$tmp" app/src/main/java/com/jbatomic/sms/BoundedInput.java tests/BoundedInputTest.java
java -cp "$tmp" com.jbatomic.sms.BoundedInputTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/AddressIdentity.java tests/AddressIdentityTest.java
java -cp "$tmp" com.jbatomic.sms.AddressIdentityTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/ScrollAnchor.java tests/ScrollAnchorTest.java
java -cp "$tmp" com.jbatomic.sms.ScrollAnchorTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/MmsPreviewMatch.java tests/MmsPreviewMatchTest.java
java -cp "$tmp" com.jbatomic.sms.MmsPreviewMatchTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/MediaSignature.java tests/MediaSignatureTest.java
java -cp "$tmp" com.jbatomic.sms.MediaSignatureTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/MessageHints.java tests/MessageHintsTest.java
java -cp "$tmp" com.jbatomic.sms.MessageHintsTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/BackupCrypto.java tests/BackupCryptoTest.java
java -cp "$tmp" com.jbatomic.sms.BackupCryptoTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/AmrFrames.java tests/AmrFramesTest.java
java -cp "$tmp" com.jbatomic.sms.AmrFramesTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/RecipientRules.java tests/RecipientRulesTest.java
java -cp "$tmp" com.jbatomic.sms.RecipientRulesTest

# Isolated Android preference test doubles; not included in the APK.
mkdir -p "$tmp/archive"
javac -d "$tmp/archive" tests/archive-stubs/android/content/Context.java tests/archive-stubs/android/content/SharedPreferences.java tests/archive-stubs/com/jbatomic/sms/Messages.java app/src/main/java/com/jbatomic/sms/AddressIdentity.java app/src/main/java/com/jbatomic/sms/ArchiveStore.java tests/ArchiveIncomingTest.java
java -cp "$tmp/archive" com.jbatomic.sms.ArchiveIncomingTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/AddressIdentity.java app/src/main/java/com/jbatomic/sms/SpamRanges.java tests/SpamRangesTest.java
java -cp "$tmp" com.jbatomic.sms.SpamRangesTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/SmsPreviewState.java tests/SmsPreviewStateTest.java
java -cp "$tmp" com.jbatomic.sms.SmsPreviewStateTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/IncomingMerge.java tests/IncomingMergeTest.java
java -cp "$tmp" com.jbatomic.sms.IncomingMergeTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/MediaBounds.java tests/MediaBoundsTest.java
java -cp "$tmp" com.jbatomic.sms.MediaBoundsTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/ReactionText.java tests/ReactionTextTest.java
java -cp "$tmp" com.jbatomic.sms.ReactionTextTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/SelectionTap.java tests/SelectionTapTest.java
java -cp "$tmp" com.jbatomic.sms.SelectionTapTest

javac -d "$tmp" app/src/main/java/com/jbatomic/sms/HistoryThrottle.java tests/HistoryThrottleTest.java
java -cp "$tmp" com.jbatomic.sms.HistoryThrottleTest
