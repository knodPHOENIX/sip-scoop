# ACCOUNT LOGIN (approved design, not built yet)

Status: **approved 26 Nov 2026, parked.** Build it when the owner says "implement ACCOUNT LOGIN",
on top of whatever the latest version is at that time. Must be done **before the Play Store launch**.

Design board: canvas artifact "Sip & Scoop app designs" → board **"Google sign-in, backup & sync"**
(`project/V19Account.dc.html`). Follow it screen by screen.

## Decisions (made by the owner)
- Sign-in: **Google only** (no email/password).
- **Optional.** The app works fully without an account, exactly as today.
- First sign-in uploads the phone's progress to the account. If the account already has data from
  another phone AND this phone has data too, ask which to keep (default: the account's).

## Screens (board numbers)
1. **Setup**: a skippable step near the end of onboarding, "Keep your progress safe", three points
   (backed up automatically · works offline · private), one "Continue with Google" button, "Skip for now".
2. **Profile, signed out**: "Back up & sync" card at the top of Profile, with "Continue with Google".
3. **Profile, signed in**: the card turns green: "Backed up · email · synced N min ago". Tap opens Account.
4. **Account page**: name and email, "Everything is backed up · time", stats (days saved, entries,
   badges), "Sync now", note about privacy, "Sign out", red "Delete account and data".
5. **Both have data** (pop-up): "Your account already has progress". Two choices with a summary each
   (days, best streak, last used); account's is selected; "The other copy is replaced."
6. **Restoring** on a fresh install: "Welcome back, NAME!", progress bar, ticks for Steps, Water, Diet.
7. **Delete account** (pop-up): explain what is removed; type DELETE to confirm; "Delete for good".

## How it works
- Firebase Authentication (Google sign-in through Android Credential Manager) + Cloud Firestore.
- Offline first: SQLite on the phone stays the source of truth; sync runs in the background when
  online (on app open, after changes with a short delay, and from "Sync now").
- What syncs: day history, today's entries (water, protein, kcal), goals, saved foods, settings that
  belong to the person (name, avatar, goals), and later **badges and achievements**.
- Firestore layout: `users/{uid}` (profile, goals, settings) and `users/{uid}/days/{yyyy-mm-dd}`;
  later `users/{uid}/badges/{id}`. Security rules: a user can only read and write their own `users/{uid}`.
- Sign out keeps the data on the phone (does not wipe it).
- Delete account: removes `users/{uid}` and the Firebase user, then the phone keeps working locally.

## Needs from the owner before building
1. A free Firebase project (guide to be written when building), with Authentication → Google turned on
   and Firestore created.
2. `google-services.json` added to `app/`.
3. The app's SHA-1 / SHA-256 signing fingerprints added in Firebase (debug, the upload key, and the
   Play App Signing key once on Play).

## Play Store follow-ups this creates
- **Account deletion**: in-app (screen 7) **and** a public web page to request deletion (Play requires both).
- Privacy policy and Data safety form change to: email + health/fitness data collected, stored securely
  in Firebase, used only for backup/sync, never sold or shared, deletable.
- Health apps declaration: unchanged (Activity and fitness, Nutrition).
