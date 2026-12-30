# Answers for the forms of the Play Console

For version 2.0 (code 1), checked against the rules of Google on 30 December 2026. Rule numbers are pages of
`https://support.google.com/googleplay/android-developer/answer/<number>`. Paths are below `android/`; `kt/` stands for
`src/main/kotlin/com/croscor/audiospectrumpro/`. The wording of a question in the Console can differ a little: answer by the subject.

There are two kinds of release build, and they get different answers:

- **Statistics off**: built without `-Panalytics.endpoint` and `-Panalytics.website`. Both are empty in `gradle.properties`, and `send()` in `core/data/kt/data/Analytics.kt` returns at once. Nothing leaves the phone, and the settings have no switch for it.
- **Statistics on**: built with both values. The answers that change are marked **[statistics]** and stand together in the last section.

## App content

| Form | Answer | Reason | Proof |
|---|---|---|---|
| Privacy policy | `privacyPolicyUrl` of `AppStore/listing/listing.json` | Required for every app, in the Console and inside the app (9859455). The page must speak of this app on Android, see "Before the first upload" | `feature/settings/kt/settings/SettingsSheet.kt`, row `app_privacy_policy` |
| Ads | No, my app does not contain ads | No advertising library, no banner for other apps. The row "Recommend" only opens the share sheet | `app/build.gradle.kts` and `core/*/build.gradle.kts`: only AndroidX, Compose and Kotlin |
| Advertising ID | No | Nothing reads it and the permission `AD_ID` is not asked for | the manifests below `app/`, `core/audio/`, `core/ui/`; `RELEASE.md` step 3 looks at the built file |
| Sign-in details (app access) | All functions are available without special access | No account, no payment, no region lock. A reviewer needs only a microphone | `app/kt/Shell.kt`: the start leads to the welcome page and then to the tools |
| Target audience | 18 and over, only this group | It is a measuring tool for people who work with sound. 9867159: choose more groups only if the app is *designed* for them, "not just because you want your app to be available to users of all ages". Groups that may count as children bring the Families rules | texts in `store/listing/`, nothing in them speaks to children |
| Restrict minor access | Leave the box empty | The app holds nothing a minor may not see. Without the box it stays visible to everybody | content rating below |
| May the listing appeal to children? | No | No characters, toys or games in icon, graphic and pictures | `store/graphics/`, `store/out/` |
| News app | No | It shows no news | five tools, `app/kt/Shell.kt` |
| Government app | No | It is not made for or by an authority. NIOSH is named as the source of a recommendation, not as a partner | string `levels_help_safe_text` in `core/ui/src/main/res/values/strings_levels.xml` |
| Financial features | My app doesn't provide any financial features | No payments, loans, trade or advice about money | no billing library in the build files |
| Health apps | My app doesn't provide any health features | See the section "Health" | see there |
| Content rating | Lowest rating, answers in the section "Content rating" | Nothing in the app needs an age limit | reasons there, line by line |
| Data safety | No data collected; with statistics on, see the last section | Sound never leaves the phone | sections "Data safety" and "[statistics]" |

## Permissions

| Permission | Why | Form in the Console | Proof |
|---|---|---|---|
| `RECORD_AUDIO` | The app measures sound: spectrum, level, room echo and tuner work on what the microphone hears. It is asked for when a tool first needs it, after a page that says what happens with the sound. The generator works without it | None: the page about sensitive permissions (9888170) has no declaration for the microphone | `core/audio/src/main/AndroidManifest.xml`, `app/kt/MicrophoneAccess.kt`, `app/kt/WelcomeScreen.kt` |
| `INTERNET` | Only the anonymous statistics **[statistics]**. Support, policy and store open in other apps | None | `app/src/main/AndroidManifest.xml`, `core/data/kt/data/Analytics.kt` |

- The microphone is marked as not required (`uses-feature ... required="false"`), so the store does not hide the app from devices without one.
- **Foreground service: none.** No manifest has a `<service>` or a `FOREGROUND_SERVICE` permission, so the form of 13392821 does not appear. If the generator is ever to play on with the screen off, this answer changes: type `mediaPlayback`, a description and a video for Google.
- Files are chosen in the system picker and pictures go out over `FileProvider`, so no storage permission is needed (`core/ui/kt/ui/Share.kt`).

## Data safety, statistics off

| Question | Answer | Reason | Proof |
|---|---|---|---|
| Does your app collect or share any of the required user data types? | No | "Collect" means to send off the device (10787469). Sound is worked out in memory and thrown away; it is never written to a file or sent. A file chosen for the loudness test is read on the phone | `core/audio/kt/audio/Microphone.kt`; `Analytics.kt` is the only code that opens a connection |
| Independent security review | No | There was none | nothing to show |
| Ways to create an account | My app does not allow users to create an account | There are no accounts | `app/kt/Shell.kt` |

Not data collection: a picture or table the person shares goes where that person sends it. Rooms a person saves (name, date and echo times, no sound) stay in the storage of the app. The Android backup (settings and saved rooms, without the calibrations, `app/src/main/res/xml/backup.xml`) goes to the person's own Google account, not to us.

## Health

**Does the sound level meter with "Safe for about 2 hours a day" fall under the health declaration?**

1. *The form itself: yes, for every app.* "Even developers with apps that do not offer any health features must complete this form and certify that no health features are offered through the app." (https://support.google.com/googleplay/android-developer/answer/14738291)
2. *The nearest kind of feature* is "Diseases and Conditions Management": "Apps focusing on managing acute or chronic physical health conditions and diseases (like diabetes, asthma) and other health areas like ... hearing care ..." (same page). The app does not manage a condition: it does not test hearing, knows nothing about the person, keeps no dose or history, and gives the NIOSH figure for workplaces, 85 dBA for 8 hours, as general information. Proof: `Exposure.kt` in `feature/levels/kt/levels/` (comes with the branch of the levels tool), one formula from level to time.
3. *Where it is close:* the policy also speaks of apps that offer "health-related features **or information** as part of its functionality" and asks them for a disclaimer in the description that the app is "not a medical device and does not diagnose, treat, cure, or prevent any medical condition", and for a reminder to consult a healthcare professional (https://support.google.com/googleplay/android-developer/answer/16679511).

**Answer: "My app doesn't provide any health features".** This is a judgement, not something Google says about sound level meters. To be safe with either reading, the last paragraph of `full.txt` in all 49 languages has the disclaimer and the advice to see a doctor. If a reviewer sees it otherwise, choose "Diseases and Conditions Management"; the text already meets that rule. Never choose "Medical Device Apps": the app is not certified as one.

Keep it so: no words like "protects your hearing" or "hearing test" in the listing, and no log of a person's daily noise without a new look at this answer.

## Content rating

The questionnaire of IARC (9859655). E-mail for the certificate: `<to fill in>`. Category: "All other app types" (utility, productivity, communication or other), because it is neither a game nor a social network.

| Subject | Answer | Reason |
|---|---|---|
| Violence, blood, fear | No | The app shows curves, numbers and keys |
| Sexual content, nudity | No | Same |
| Bad language | No | All texts are ours and in `core/ui/src/main/res/values*/` |
| Drugs, alcohol, tobacco | No | Not mentioned |
| Gambling, also simulated | No | No games |
| Do users talk to each other or exchange content in the app? | No | No chat, no profiles. Sharing a picture goes through the share sheet to another app |
| Is the location of the user shared with other users? | No | No location permission |
| Digital purchases | No | No billing library |
| Unrestricted internet, browser, search | No | Three fixed links open in other apps, `SettingsSheet.kt` |
| Is content made or served from outside the app? | No | Everything is in the package |

Expected: the lowest rating everywhere. Another result means that an answer was ticked wrongly.

## Store settings

| Field | Value | Reason |
|---|---|---|
| App or game, price | App, free of charge | A free app can never become a paid one, so this is a decision for good |
| Category | Tools | 9859673 describes "Music and Audio" as "Music services, radios, music players". This is a measuring tool, also for noise and rooms |
| Tags, at most five | Take those of the list in the Console nearest to: sound level meter, spectrum analyzer, instrument tuner, tone generator, audio tools | The list can only be seen in the Console. 9859673: only tags that are clear at once from the listing |
| E-mail | `<to fill in>` | Required, shown to everybody |
| Phone | `<to fill in>` or empty | Optional in the store settings |
| Website | `marketingUrl` of `AppStore/listing/listing.json` | The site of the app |
| Default language | English (United States), `en-US` | The language with the first text; people whose language has no listing see it, Odia among them |

## What changes when statistics are switched on [statistics]

What is sent, `body()` and `post()` in `Analytics.kt`: the screen ("/spectrum"), names of events (`analysis_start`, `microphone_denied`, `generator_play`, `share`, `language`) with one word each, language, screen size, Android and app version. No sound, no account, no number of the device.

| Question | Answer | Reason |
|---|---|---|
| Does your app collect or share data? | **Yes** | Data leaves the phone. "User data collected pseudonymously must be disclosed" (10787469) |
| Type | **App activity: App interactions** | Screens opened and functions used |
| Type, depends on the server | **Location: Approximate location**, unless the server does not look up places from addresses | "Approximate location that is inferred, such as via IP address ... must be disclosed" (10787469). Umami does this by default. The app itself promises "no location" (string `app_statistics_note`), so switch it off on the server rather than declare it |
| Collected or shared | Collected, not shared | Only our own server gets it. If somebody else runs the server for us, it is a "service provider", which is not sharing |
| Processed ephemerally? | No | The server keeps it |
| Required or optional | Users can choose | Switch "Send anonymous statistics" in the settings, on at the start (`isOptedOut` in `core/data/kt/data/Settings.kt`) |
| Purpose | Analytics | Nothing else is done with it |
| Encrypted in transit | Yes, if the endpoint begins with `https://` | The address comes from the build, so look at it before the build |
| Can users ask for deletion? | No, unless the server deletes or anonymizes everything within 90 days | Without an identifier nobody's records can be found. 10787469 accepts deletion within 90 days as "yes" |
| Permissions, `INTERNET` | In use | Without statistics the app has the permission and never uses it |

Everything else stays: ads, advertising ID, target audience, content rating, health. The privacy policy has to describe the statistics in the same words.

## Before the first upload

- The privacy page and the terms speak of iOS, of the iPhone settings and of Apple. They need a wording for Android.
- The developer name in the store, the publisher in the policy and the one in the terms must be the same.
- Fill in what stands here as `<to fill in>`.
