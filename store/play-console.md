# Putting Ektebli on Google Play

Package `com.sanabelapps.ektebli`, version 0.1.0 (code 11). File: `android/app/build/outputs/bundle/release/app-release.aab`.
Releases go through `sanabel-release` (recipe: `sanabel-release.json`, texts: `store/listing.md`, pictures: `store/graphics`).

## Before the first upload
1. Back up `Desktop/key stores/ektebli-key` (both files) off this computer. It signs every update.
2. The privacy page must be live: https://sanabelapps.com/apps/ektebli/privacy/ (branch `ektebli-page` of the site).
3. Give the service account of `sanabel-release` access to this app: Play Console → Users and permissions.

## First release
Google takes only a draft from a tool until the app has been published once: `sanabel-release` uploads the bundle, texts and pictures to closed testing, and the rest is done by hand in Play Console: forms, countries, testers, send for review.

## Forms (App content)
Answers are in `store/play-answers.json`, shown to copy in the "First release" tab. Foreground services (microphone, data sync, media processing) each need a use and a short video link.

## Good to know
- Play's copy has another signature than an APK installed by hand. Going to Play's copy means uninstalling, which deletes the notes: make a backup in the app's settings first.
- Phones with a 64-bit ARM processor only.
- Pictures: `pnpm build`, then `node scripts/store-shots.mjs`.
