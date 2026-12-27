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

App records belong in subcollections beneath each app document. The checked-in rules are synchronized with the canonical `NIR-8/NIR8` rules, including the `phone@calls.nir8.in` CallPilot service identity, Vault owner/admin access, encrypted CallPilot data, owner-scoped MedTime collections, and the strict deny-by-default fallback. The `232615` legacy Gmail owner fallback is retained. Rules are tested with the Firebase Emulator Suite before deployment; never deploy an untested rules change to the shared project.

## Status and security boundaries
This is an initial foundation, not a completed three-app migration. MedTime, Pickup and Roadwave still need app-side Firebase Auth and data migration code for medicines/sessions, settings, histories and friends sharing. Log/history records expire after six days; medicine definitions and schedules do not.

The authenticator currently generates RFC 6238 TOTP codes for manually entered Base32 secrets. It does not yet enforce TOTP as a second factor for Firebase sign-in. BiometricPrompt gates the app, but the TOTP encryption key is not yet biometric-bound. Do not treat this version as production-ready MFA.


## Firestore rules validation and deployment
- Pull requests and pushes run the Firestore Emulator Suite tests in `.github/workflows/firestore-rules.yml`.
- To publish the tested rules to the shared ONEKEY project, configure the GitHub Actions secret `FIREBASE_SERVICE_ACCOUNT_ONEKEY` with a dedicated Firebase deploy service-account JSON, then run **Deploy Firestore rules to ONEKEY** manually.
- The deployment workflow reruns the emulator tests and deploys only `firestore.rules` to project `onekey-5067d`. It does not deploy app code or modify other Firebase services.
- Never place service-account JSON in the repository, APK, or client-side configuration.
