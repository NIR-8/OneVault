# Shared app integration contract

All four Android applications must authenticate against the same Firebase project and use the same Firebase Authentication provider. A signed-in account is identified by Firebase `uid`; do not match accounts by display name or email.

## Namespace layout

```
users/{uid}/profile/main
users/{uid}/apps/medtime/{collection}/{recordId}
users/{uid}/apps/pickup/{collection}/{recordId}
users/{uid}/apps/roadwave/{collection}/{recordId}
```

Suggested collections:
- MedTime: `medicines`, `sessions`, `doseLogs`, `settings`
- Pickup: `settings`, `handledCalls`, `activityLogs`
- Roadwave: `settings`, `history`, `friends`

Each record should include `updatedAt` (server timestamp), `createdAt`, `schemaVersion`, and a stable client-generated record ID. Do not store pin state on log/history records. Never put passwords, TOTP seeds, service-account keys, or call-service credentials in these documents.

## Current rules status

The checked-in `firestore.rules` intentionally does not contain a recursive `/users/{uid}/{document=**}` permission. It currently allows only:
- `users/{uid}/profile/main` for that same authenticated UID.
- The existing MedTime `medicines`, `history`, `settings`, and `photos` subcollections for that same UID, with a string payload capped at 700 KB.

Pickup and RoadWave namespaces remain denied until the trusted app-token broker, verified App Check, client migration, and cross-app denial tests are complete. Do not deploy a future namespace rule before those checks pass.

## Six-day retention

Retain all log/history records only while `createdAt >= now - 6 days`; delete older records regardless of legacy pin metadata. Apply the same rule locally and in the trusted backend so offline devices cannot resurrect expired records. Do not apply log expiry to medicine definitions or schedules.

## Migration sequence

1. Add the new Firebase Android registration for `com.nir8.onevault` in project `onekey-5067d`.
2. Enable Firebase Authentication email/password (and configure account recovery).
3. Add OneVault build secrets to GitHub Actions.
4. Test UID consistency by signing into OneVault and each app with the same account.
5. Integrate each app independently; migrate and reconcile local records before enabling deletion.
6. Test pinned retention, six-day cleanup, offline edits, sign-out, and account switching.

## Security

Deploy Firestore rules only after Firebase Emulator tests. Rules must require `request.auth.uid == uid` for every user path. Do not allow clients to change another user's records. Firebase client API keys are restricted by Android package and signing certificate; privileged service-account credentials belong only in a trusted backend.
