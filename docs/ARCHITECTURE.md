# Architecture — Turnuva Fikstürü (ps-turnuva)

> Owned by the architect (Claude). Implementers (Gemini / Jules) read this, but do not edit it.
> Detailed history and current state: `CLAUDE.md` (Turkish).

## Purpose
Make friendly tournaments easy to run and share.

## Platforms and technology
- Web app (HTML/vanilla JS) wrapped in Android (Java) and iOS (Swift) WebViews.
- Firebase project `turnuva-fiksturu` (Auth: e-mail, Google, Apple; Firestore for organisations and backups).
- AdMob interstitials; Crashlytics.

## Repository layout
- `public/` app.
- `android/`, `ios/` native wrappers.
- `site/` website.
- `tool/` tests and store scripts.
- `firestore.rules` rules.

## Data and backend
- Firestore for organisations, memberships and backups (project `turnuva-fiksturu`).

## Build and release
- Android: `android.yml` (APK + signed AAB). Play upload via the shared `play-yukle.yml` in `hafiz-kardesim`.
- iOS: `ios.yml`, `appstore.yml`, `appstore-gonder.yml`.

## Product requirements (must not regress)
- Only occasional interstitial ads, never banners.
- All existing tournament types, stats and saved tournaments keep working.

## Decisions
- Package name / bundle id stay `com.sviapp.turnuvafiksturu` even if the app is renamed.

## Workflow: architect → implementer
1. The owner tells Claude what they want (in Turkish).
2. Claude updates this file if the design changes and opens small GitHub issues labelled `gemini-task` (in English).
3. The owner asks Jules / Gemini to implement an issue. The implementer works on a `gemini/...` branch and opens a pull request.
4. Claude reviews the PR against the issue, `AGENTS.md` and this file. The owner merges only after review.
5. Merging to `main` may start builds or store uploads (see "Build and release"); version bumps and releases are done deliberately, not inside feature PRs.
