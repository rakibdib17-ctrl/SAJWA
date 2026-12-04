# SAJWA Privacy Policy

**Draft status: publisher review required before publication.**  
**Effective date:** [INSERT PUBLICATION DATE]  
**App:** SAJWA — Android package `com.sajwa.app`  
**Publisher / data controller:** [INSERT LEGAL PUBLISHER NAME]  
**Privacy contact:** [INSERT SUPPORT / PRIVACY EMAIL]

This policy describes the current Android app implementation reviewed in the SAJWA repository. The publisher must verify it against the exact release build, all enabled services and the countries where the app will be distributed before publishing.

## 1. Information and permissions used

### Location
SAJWA requests approximate and/or precise device location to calculate local prayer times and support location-dependent Qibla features. Location is used by the app on the device for prayer calculations. The Android app also uses the Android geocoding service to resolve a location into locality/country information for display. Android's location and geocoding providers may process location information under their own terms and privacy policies.

SAJWA does not operate its own location account or location-history server in the current implementation. Location permission can be denied or changed in Android settings; location-dependent features may then be unavailable or less accurate.

### Notifications, alarms and device settings
The app may request notification permission to show prayer reminders and Adhan playback status. It may request exact-alarm access to schedule prayer alerts, and notification-policy access so the user can configure supported interruption behavior during Adhan. It uses vibration, audio playback and audio-focus controls for prayer alerts. These permissions are used for app functions and are controlled through Android settings.

### Information stored on the device
The app stores preferences and app activity locally, which may include selected language and theme, Tasbeeh count, bookmarks, cached Quran/Hadith content, prayer/fasting tracker entries and other settings. This information is stored on the device using local app storage. The current implementation does not provide a user account or cloud-sync service for this information. Local data may be removed when app data is cleared or the app is uninstalled.

## 2. Online services and third-party providers

When online features are used, the app makes requests to services that provide app content and assets. Current code references include:

- AlQuran Cloud API — Quran index, Arabic text and translations: https://alquran.cloud/
- Quran API Bangla — Bengali pronunciation resource: https://quranapibn.sayed.app/
- Fawaz Hadith API distributed through jsDelivr — Hadith editions: https://github.com/fawazahmed0/hadith-api
- Islamic Network CDN — Quran recitation audio: https://cdn.islamic.network/
- Google Fonts — interface fonts: https://fonts.google.com/

These providers may receive standard technical request information such as IP address, request time, requested resource and device/browser network information. Their own privacy policies and terms govern their services. SAJWA does not control their independent processing.

The app does not currently include an account registration or sign-in service. The reviewed Gradle dependency list does not show an advertising, analytics or crash-reporting SDK. The publisher must re-check the final release package and any third-party libraries before making a Data safety declaration.

## 3. Sharing and sale

The current implementation does not operate a SAJWA account database and does not sell personal information. Requests to third-party content, font, audio and Android platform services are described above. Do not interpret this statement as a claim that those independent providers never process network or device information.

## 4. Data retention and deletion

App preferences, bookmarks, counters and cached content remain in local app storage until the user clears app data or uninstalls SAJWA, subject to Android system behavior. Third-party providers control retention of information collected through their services under their own policies.

## 5. Children

SAJWA is a general Islamic lifestyle utility. The publisher must determine the intended age groups and complete Google Play's target-audience and Families declarations accurately. The current app does not request a date of birth or create child accounts.

## 6. Security

SAJWA uses Android's application sandbox and HTTPS endpoints for the online services listed above. No internet-connected service can be guaranteed completely secure. Users should keep Android and the app updated.

## 7. Your choices

You can:
- Deny or revoke location and notification permissions in Android settings.
- Change exact-alarm and notification-policy access in Android settings.
- Clear SAJWA's app storage or uninstall the app to remove locally stored app data.
- Use the app's language and theme controls to change local preferences.

Some features may not work as intended if related permissions or internet access are unavailable.

## 8. Changes to this policy

The publisher may update this policy when app functionality, providers or legal requirements change. The current version should be published at a stable, publicly accessible HTTPS URL and the effective date updated.

## 9. Contact

For privacy questions or requests, contact: **[INSERT PUBLISHER-CONTROLLED PRIVACY EMAIL]**.

---

**Before Play Store submission:** replace every bracketed placeholder, host this policy on a public HTTPS page, verify the exact final AAB's permissions/network providers/SDKs, and complete Play Console's Data safety form consistently with the policy.
