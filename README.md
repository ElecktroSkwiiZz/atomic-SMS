# ATOMIC SMS — JB Atomic Industries

Version 0.1.0-alpha. Android 10+; independent application ID com.jbatomic.sms. Experimental, not yet validated on real carriers. Do not rely on this as your sole messaging app until device testing succeeds.

- Shared Android SMS/MMS history, conversations grouped by address and subscription; SIM/eSIM selection and old/unknown SIM filter.
- SMS sending/receiving, multipart status, contact names, muted senders and private lock-screen notifications.
- Experimental MMS image sending/receiving via Fossify mmslib (Apache-2.0); individual recipients only. Carrier compatibility, attachments, receipt notifications and failures need device testing.
- SMS-only XML import/export (compatible basic SMS Backup & Restore fields). No deletion of existing messages. Imports deduplicate by address/body/date/type and deliberately leave subscription unknown. XML is unencrypted; store securely. MMS backup, RCS history and group MMS not yet supported.
- RCS toggle disabled: no available unrestricted Google RCS transport. Android API 37 transport hook does not itself provide RCS connectivity.
- UI components and palette reused from ATOMIC Phone. French and English.
- Signed update checker validates certificate, version, package and available digest. Signature fingerprint embedded in signed build. No token in the APK.

## Build
Java 17, Gradle 8.9, Android SDK 35. `gradle :app:assembleDebug :app:lintDebug`.
Run the manual GitHub Actions workflow once the four ANDROID_KEYSTORE_* / ANDROID_KEY_* secrets and ANDROID_CERT_SHA256 variable are configured. A push changing app/build.gradle.kts or the release workflow on main triggers a signed prerelease; manual dispatch is also available. Existing release tags are skipped.
  
## Device test checklist
Keep previous messaging app installed. Disable its RCS before switching. Test receiving and sending SMS (including multipart, no-service error, screen locked), both SIMs and eSIM, muted notifications, MMS photo send/receive, historical messages, export/import duplicates and signed upgrade. Restore previous default messaging app if any issue occurs.

## 0.4.0-alpha
Local per-conversation/SIM archive: long press a conversation or use its menu. Archives never delete messages and remain archived even on incoming SMS; notifications are unchanged unless muted. Archive state is local and is not included in XML backups. New three-tab navigation; backup under Settings. Contacts are grouped by source account and starred status; SIM filtering uses existing SMS/MMS history, not SIM storage ownership.

## 0.5.4-alpha
Immediate send by tap; long press schedules text SMS with an explicit date/time and SIM. Android persisted JobScheduler jobs may be delayed; no exact alarm permission, no automatic retry after dispatch begins. Scheduled messages are local, can be cancelled before dispatch from Settings or inbox menu. MMS scheduling is not supported. Select-all includes all rows matching the current filter and is disabled during incomplete history loading. Archive state is committed in one transaction.

## 0.5.5-alpha
Floating return-to-latest button while reading older messages. Local bounded image/video thumbnail previews, with attachment-opening fallback. Scheduled SMS indicator in the chat and matching existing inbox rows; the scheduled list remains accessible in settings. Android MessagingStyle notifications retain up to six messages per sender/SIM, show a local initial avatar, and preserve private lock-screen content. No remote preview or new permissions.

## 0.5.8-alpha
Inline themed media/emoji panel with local GIF and sticker selection (PNG/WebP), Android photo picker with document fallback, full-size camera output before MMS compression, larger aspect-ratio previews, and six adaptive launcher icons. A single supported media attachment can be selected; GIF/sticker catalogues, arbitrary file types, and an integrated camera/editor are not included. Launcher aliases preserve the SMS-role activity; existing manually pinned launcher shortcuts may need to be recreated after the upgrade. No new permissions or paid services.

## 0.5.9-alpha
Unicode Emoji 17.0 catalog (3,944 fully-qualified sequences) with categories, recent entries and English-name search. Rendering depends on Android's font. Rich keyboard content uses Android Commit Content for GIF/PNG/WebP/JPEG attachments; GIF search is provided by compatible keyboards, not by an embedded network catalogue. GIFs are limited to 1 MiB and carrier MMS limits. Message long-press actions: copy, quote as SMS text, share, information, local star. Conversation menu: pins, starred messages and shared media. Pins and stars are local metadata, not XML backup data. No new permissions or API fees.
Unicode data: https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt, distributed under Unicode License v3 (see app/src/main/assets/UNICODE-LICENSE.txt).

## 0.5.10-alpha
Immediate local MMS preview while submitting GIFs/photos/media; no synthetic provider write or automatic resend. Reconciliation checks new provider IDs, recipient, SIM, timestamp, text and media presence, and requires one matching row. If the match is ambiguous or unavailable, the temporary preview remains marked for verification. Previously loaded messages are retained during partial synchronization and replaced by the completed snapshot on success. Preview state is in-memory only. Emoji picker starts in the All category.

## 0.5.11-alpha
Media panel reduced to Media and Emoji; compatible keyboards still supply GIFs/stickers. Explicit bottom-follow state and stable scroll anchors prevent refreshes or thumbnail resizing from pulling users away from their reading position. Existing history is retained during refresh until the final snapshot; contacts recycle rows and skip irrelevant history refreshes. Full-width passive list rows and spaced search/filter controls. Privacy settings: optional secure screen and hidden notification contents, recents snapshots disabled on API 33+, obscured-touch protection on send, content-URI checks and file-header validation for keyboard images. These are defense-in-depth measures, not end-to-end encryption or a full security audit. XML backups remain unencrypted. No new permissions or dependencies.

## 0.5.12-alpha
Remember Contacts account, Favorites and subscription filters in private local preferences across tab changes, app restarts and upgrades. Account/SIM selectors display the active choice. An unavailable account is not silently replaced; an unavailable saved subscription cannot initiate a conversation until a valid line is selected. Search text is not persisted. No new permissions or dependencies.

## 0.6.0-alpha
Text/subject drafts per recipient and SIM, configurable inbox swipes (trash still confirmed), local category filters and heuristic fraud warnings (never automatically delete or quarantine), explicit verification-code copy, private notification quick reply on supported numeric recipients and active SIMs, edit pending scheduled SMS, system voice recorder integration when available, compact inbox and chat metadata switches. No new runtime permissions or paid services. Draft attachments and conversations with no existing messages are not listed in the inbox. Device testing required. MMS group/multi-attachment, encrypted MMS backup, biometric lock, embedded audio recording, animated GIFs and shared Phone blocklists remain separate work.

## 0.6.1-alpha
Password-encrypted SMS export and restore (AES-256-GCM, PBKDF2-HMAC-SHA256 600,000 iterations, random salt and nonce, authenticated before import, 16 MiB limit). No plaintext file written by the encrypted export. MMS not included; old XML export remains available. Local bounded contact photo cache with initials fallback; tap GIF badge for limited inline animated playback. During history refresh, intermediate progress reports no longer clone/sort snapshots that the UI would discard. No extra permissions or dependencies. Device tests still needed.

## 0.6.2-alpha
Optional application lock uses Android's native authentication (strong biometric or device credential on API 30+, device credential on API 29), hides notifications while enabled, disables direct reply, and requires authentication after leaving the foreground task. It is an app UI access control, not encryption of the shared Android SMS database; physical-device verification is essential. Integrated foreground-only voice recording requests microphone permission on demand, caps recording at 60 seconds and attaches without sending. Opt-in SMS delivery reports use carrier status report PDUs, confirm only all supported segments, and leave unsupported/unknown reports unconfirmed. Per-SIM chat colors with per-conversation overrides and Android notification channel per contact/SIM created only on request. Added USE_BIOMETRIC (normal) and RECORD_AUDIO (on-demand runtime) permissions. No new dependencies or paid services.

## 0.6.3-alpha
Integrated microphone control replacing send when composer is empty, inline recording panel with real-time amplitude and timer, stop/cancel before sending, local AMR-NB voice recordings (60 seconds, 12.2 kbps), validation of frame boundaries and carrier MMS size, explicit audio/amr named voice.amr attachment. Inline audio player for draft, pending and historical MMS with duration, seek, play/pause, one active player and audio focus; no external app. Audio transmission remains carrier MMS, not RCS. No additional dependencies or permissions. Physical-device recording, playback and cross-app MMS delivery still need testing.

## 0.6.4-alpha
App-owned menus now use a shared rounded dialog theme with light/dark variants, panel/accent colors for alert windows, consistent button styling, themed fields and date/time pickers. Android permission and system screens remain controlled by Android. The + button opens a full recipient list with photos, favorites, recent SMS/MMS contacts, source-account/SIM filters, accent-insensitive name and normalized-number search, and manual number entry with inline validation. Recipient filters persist separately from the Contacts tab; multiple phone numbers remain separate visible choices. No new runtime permissions or dependencies.

## 0.6.5-alpha
A newly persisted incoming SMS or downloaded MMS automatically unarchives its matching normalized address and subscription before notification handling, even when notifications are muted or denied. Other contacts, SIMs, trash and notification preferences remain unchanged. No historical unread-message scan or automatic unarchive on ordinary synchronization; an unknown SIM only matches an unknown-SIM archive. Archive changes refresh the foreground inbox. Regression tests exercise exact matching, manual rearchive, idempotency and preference write failure. No new permissions or dependencies.

## 0.6.6-alpha
Local French-number SMS/MMS blocking with individual rules, confirmed prefixes (4–8 digits), explicit allow exceptions, and a recoverable blocked folder. Suggest metropolitan verified automated number ranges (Arcep numbering plan) after one observed incoming number; other six-digit prefixes only after two distinct explicitly blocked numbers. A verified automated number is not proof of spam. No automatic range activation, no deletion, no network requests, no call blocking. Rules apply across both SIMs and are stored locally. Incoming blocked messages are still saved by Android; notification and automatic unarchive are suppressed. Existing archive and trash metadata is retained. Historical suggestions are limited to loaded messages and 512 distinct observed numbers. No new permissions or dependencies.

## 0.6.7-alpha
Text SMS appear immediately in the active conversation using a temporary local bubble, without rebuilding the chat or waiting for the full SMS/MMS history. A dedicated serial send executor avoids waiting for unrelated maintenance work. Each preview is reconciled only with the exact inserted Android SMS ID, on its matching SIM, and stays visible until a terminal provider state appears. Bounded single-row polling updates sending/sent/failed status independently of full history. No automatic resend or false delivery confirmation. Failed pre-insert text remains in the temporary preview with copy action. Existing MMS pipeline is unchanged. Previews are activity-local until the SMS is persisted; device testing still required. No new permissions or dependencies.

## 0.6.8-alpha
Newly persisted incoming SMS and downloaded MMS notify the foreground activity using a process-local signal with only the provider URI. A dedicated worker reads the exact row, independently of the full history and notifications. Exact SMS/MMS IDs prevent duplicates; arrivals during an older history scan are retained if absent from its snapshot. The next fresh full scan remains authoritative. Existing SIM, spam, archive, scroll and privacy behavior is retained. No exported components, new permissions or dependencies. Device reception latency requires real-device testing.

## 0.6.9-alpha
Downloaded MMS notifications use actual message text and a bounded first-image bitmap (expanded BigPicture notification), keeping inline reply, conversation tap and private lock-screen fallback. Muted, blocked, and hidden-content notifications retain their existing restrictions; no image preview is generated when hidden or app lock is enabled. Attachment taps open an internal secure fullscreen dialog with pinch/double-tap zoom, animated GIF playback, local video or audio controls. Unsupported formats are reported without implicit external sharing. No new permissions, dependencies or file grants. Device-specific notification layout and actual decoding require physical-device testing.

## 0.6.10-alpha
Long-press a received message to show six quick emoji reactions above the existing message actions, including quoted reply. Image and GIF previews also accept long presses while normal taps retain media playback. Selecting an emoji explicitly sends a normal SMS containing the emoji and a short quote, on the original message's active SIM. This is not a native RCS reaction or remote bubble annotation. Existing composer text and attachments remain untouched. Reactions reuse the immediate outgoing SMS preview and provider-ID reconciliation. No new dependencies, permissions, or paid services. Device testing is required for gestures and actual carrier delivery.

## 0.6.11-alpha
Inbox selection uses a single release-time tap on the full row, matched by stable conversation ID, with horizontal swipe actions disabled during selection. Native vertical scrolling and initial long-press selection are retained. The selection indicator is 48dp and selected rows receive a persistent highlight. Individual selection updates only visible indicators and persistent action controls instead of rebinding the entire list or reconstructing the selection bar. Background history refreshes are deferred until the touch/scroll interaction settles, preventing tap cancellation by dataset changes. Global selection still requires a complete history scan. No new dependencies, permissions, or services. Touch behavior requires physical-device testing.

## 0.6.12-alpha
Large SMS/MMS history imports and device transfers: limit cumulative partial snapshots to six, at least 1.5 seconds apart, with lightweight watchdog heartbeats and an unconditional final snapshot. Inbox filtering caches sender spam decisions and archive/trash metadata for each render. Provider change notifications are debounced and internal restores suspend full scans until writes finish. A process-local gate prevents concurrent restores, including activity recreation; normal incoming messages retain their separate path. XML restore validates the entire file before insertion and parses rows individually on a second pass instead of retaining a list of ContentValues; existing deduplication and unknown-SIM safety are retained. Already imported rows are never deleted on error. No new permissions or dependencies. Device-level performance and large restore verification remain necessary.
