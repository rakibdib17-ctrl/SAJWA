# SAJWA Google Play Release Checklist

## Prepared in release/play-store-prep
- [x] Release branch created from the approved final app build.
- [x] Android package: `com.sajwa.app`.
- [x] Version: `1.0.0` / versionCode `3`.
- [x] Target SDK: Android 16 / API 36.
- [x] Release signing configuration uses environment variables; no signing credentials are committed.
- [x] English and Bengali store listing copy drafted.
- [x] Privacy policy draft based on the inspected manifest, dependencies and current app network endpoints.
- [ ] Signed AAB build validated.
- [ ] App uploaded to Play Console internal testing.
- [ ] App content, Data safety, target audience, content rating and ads declarations completed.
- [ ] Store icon, feature graphic and genuine final-build screenshots uploaded.
- [ ] Privacy policy hosted on a public HTTPS URL and support email added.
- [ ] Testing and production access requirements shown in Play Console completed.
- [ ] Google review approval received.

## Upload signing key
Create an upload keystore under the publisher's control and keep a secure backup. Add these GitHub Actions repository secrets:
- `SAJWA_UPLOAD_KEYSTORE_BASE64`
- `SAJWA_UPLOAD_STORE_PASSWORD`
- `SAJWA_UPLOAD_KEY_ALIAS`
- `SAJWA_UPLOAD_KEY_PASSWORD`

Never commit the keystore or passwords, or paste them into chat. Enrol in Play App Signing during Play Console setup.

## Publisher details still required
1. Legal publisher/developer name.
2. Public support/privacy email controlled by the publisher.
3. Public HTTPS privacy policy URL (or approval to publish using GitHub Pages).
4. Intended target audience and whether children are included.
5. Confirm ads declaration. The inspected Gradle dependencies show no ad SDK; re-check the final package and any remotely loaded code.
6. Approve the English and Bengali listing copy.
7. Confirm distribution rights for the app artwork, Quran PDF, fonts and Adhan audio.

## Important
The existing APK is a debug build, not a Play Store artifact. Google Play submission requires a signed Android App Bundle (.aab). The repository currently contains Android only; no iOS release is included.
