# From a commit to an open test

**Hand** marks what only a person with access to the Console or the key can do. Answers for the forms: `FORMS.md`.

## Once

1. **Hand.** A developer account, verified, best as an organization: a new personal account must first run a closed test with 12 people for 14 days before it may go to production (support page 14151465).
2. **Hand.** Create the app: name from `listing/en-US/title.txt`, package `com.croscor.audiospectrumpro`, default language `en-US`, app, free of charge. Accept Play App Signing.
3. **Hand.** Make the upload key and keep it with its password outside the repository, in two places. Google holds the key that signs what people install; a lost upload key can be replaced. If an APK given out by hand is to be updated by the store later, both must have the same signing key: decide this before the first upload.
4. **Hand.** Fill in "App content" and "Store settings" from `FORMS.md`.

## Every release

1. **Commit.** The store never takes a `versionCode` twice, so a build gets it from its time: `-PversionCode=$(date -u +%y%j%H%M)`. The workflow "Android" does so by itself and keeps the bundle. It "Android" must be green: build, tests, lint.
2. **Texts and pictures.**
   ```
   python3 android/tools/play_listing.py            # writes android/store/listing
   python3 android/tools/play_listing.py --check    # must pass
   node android/tools/play_shots.mjs --graphics
   node android/tools/play_shots.mjs --raw <raw pictures> --fonts <fonts>
   ```
   The workflow "Android store pictures" does the last line in every language: push the commit to `pictures/<anything>`.
   The second script says which pictures are missing and which languages got the English one. Look at the result, at least in English, German, Arabic and Tamil.
3. **Build and look into it.** Not on a machine that serves people. Leave out the two `-P` for a build without statistics.
   ```
   cd android && ./gradlew bundleRelease -Panalytics.endpoint=<https address> -Panalytics.website=<id>
   bundletool dump manifest --bundle app/build/outputs/bundle/release/app-release.aab | grep -E 'uses-permission|<service|versionCode'
   ```
   Expected: `RECORD_AUDIO`, `INTERNET` and one permission of AndroidX that ends in `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. No `AD_ID`, no service of ours. Anything else changes the answers in `FORMS.md`.
4. **Hand.** Sign: `jarsigner -keystore <file> app-release.aab <alias>`. The build has no signing settings on purpose, the repository is public.
5. **Hand.** Internal test: upload the bundle, up to 100 people by e-mail, there within minutes and without the data safety form. Install it from the store on a real phone and go through all five tools: microphone allowed and refused, a language written from right to left, sound over a loudspeaker and headphones.
6. **Hand.** Listing: the texts of `listing/<language>/` and the pictures of `out/<language>/` for all 49 languages, `graphics/icon.png`, `graphics/feature.png`. By hand this is 49 pages; the Play Developer API can do it (`edits.listings`, `edits.images`), a script for it does not exist yet.
7. **Hand.** Open test: Test and release, Testing, Open testing. Choose the countries, give an address for feedback, take the bundle of the internal test, write the release notes (at most 500 characters for each language), send for review. The listing is visible to everybody from now on.
8. After the review, open the test link on a phone that is not in the internal test. A person in the internal test has to leave it first, otherwise the open one does not reach that phone.

## Not ready yet

- Release notes for Android. The App Store ones (`whatsNew`) are written for its version 2.0 and longer than Play allows.
- Android wording of the privacy page and the terms.
