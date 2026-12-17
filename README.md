# OneVault

**One Vault. One Password. All Your Logins.**

Your digital identity, secured in one place.

A shared identity and authenticator for the NIR8 app ecosystem.

- Package: `com.nir8.onevault`
- Firebase project: `onekey-5067d`
- Uses Firebase Authentication (email/password) and Firestore.
- TOTP secrets are encrypted locally with Android Keystore AES-GCM.
- BiometricPrompt requests strong biometrics or device credential.

## Android signing and update status

The current GitHub Actions APKs are debug-signed because a stable OneVault release keystore is not configured. The inspected build 75 and build 78 APKs have different signing certificates, so they are not interchangeable in-place updates. The app deliberately checks for automatic updates only when built with stable signing enabled.

Do not treat the current debug APK releases as a stable update channel. Do not uninstall or clear app data as a workaround: locally encrypted authenticator material must be preserved. A stable signing and migration plan must be tested before publishing a replacement APK.

## Firebase setup
Create a Firebase Android app with package `com.nir8.onevault`. Add GitHub Actions repository secrets:
- `FIREBASE_API_KEY`
- `FIREBASE_APP_ID` (the new OneVault Android app ID)
- `FIREBASE_PROJECT_ID` = `onekey-5067d`
- `FIREBASE_STORAGE_BUCKET` = `onekey-5067d.firebasestorage.app`

After adding or changing these secrets, trigger a new GitHub Actions build and install the newly generated APK; previously downloaded APKs do not receive updated configuration.

The API key is a client identifier, not a server secret; restrict it by Android package and signing certificate. Never put service-account JSON or private keys in the APK or repository.

## Firestore layout
- `users/{uid}/profile/main`
- `users/{uid}/apps/medtime`
- `users/{uid}/apps/pickup`
- `users/{uid}/apps/roadwave`

App records belong in subcollections beneath each app document. The checked-in rules currently allow the owner-only profile document and the existing MedTime collections with a strict collection allowlist and payload cap. Pickup and RoadWave namespaces remain denied until their app-scoped token broker, App Check, and client migrations are complete. Do not deploy these rules directly to the shared Firebase project without reconciling them with the NIR8 rules source and emulator tests.

## Status and security boundaries
This is an initial foundation, not a completed three-app migration. MedTime, Pickup and Roadwave still need app-side Firebase Auth and data migration code for medicines/sessions, settings, histories and friends sharing. Log/history records expire after six days; medicine definitions and schedules do not.

The authenticator currently generates RFC 6238 TOTP codes for manually entered Base32 secrets. It does not yet enforce TOTP as a second factor for Firebase sign-in. BiometricPrompt gates the app, but the TOTP encryption key is not yet biometric-bound. Do not treat this version as production-ready MFA.
