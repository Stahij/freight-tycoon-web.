# ServerHost implementation checklist

Working branch: `serverhost/android-hosting`  
Protected scope: `main` is not to be modified.

## Product goal

Deliver a complete Android hosting application capable of serving Freight Tycoon from the phone and exposing it over HTTPS. The app must be a usable host, not a build-only shell.

## Current stage

Stage 2 — Functional Android control panel and service integration: IN PROGRESS.

## Completed

- [x] Dedicated branch `serverhost/android-hosting`; main untouched.
- [x] Android Gradle project, Kotlin DSL, Version Catalog, Compose Material 3 dependencies.
- [x] GitHub Actions debug APK workflow.
- [x] Ktor module connected to Android app.
- [x] Existing Ktor, Telegram client, WebSocket room manager, service, Cloudflare manager, Web Root manager and telemetry source files are present.
- [x] Replaced the bootstrap-only screen with a Compose application shell and navigation: Overview, Files, Logs, Settings.
- [x] Added overview controls for server start/stop and Cloudflare tunnel start/stop.
- [x] Added editable server port and persisted Telegram token, webhook secret and auto-tunnel preference.
- [x] Added in-process observable host/tunnel state and bounded log feed; service publishes lifecycle and tunnel state.
- [x] Added public tunnel URL display and clipboard copy action.

## Verification

- [x] Earlier Ktor CI passed (run 48645449106).
- [x] Earlier Android APK build passed (run 48647499496), but that APK contained only a placeholder screen.
- [x] Android screenshot confirmed the old placeholder APK launches; it did not verify hosting.
- [ ] Latest dashboard APK compilation and packaging — pending CI run for current commit.
- [ ] Server HTTP/static file serving end-to-end.
- [ ] Cloudflare binary execution and public URL reachability on Android.
- [ ] Telegram bot command/update handling.
- [ ] WebSocket multiplayer authentication and reconnect behavior.
- [ ] File manager and ZIP import UI, safety tests.
- [ ] Telemetry UI and device measurements.
- [ ] Physical device end-to-end hosting test.

## Remaining product work

- [ ] Complete the Files screen with listing, create directory, rename, delete, ZIP import and progress/errors.
- [ ] Complete live telemetry cards and useful server diagnostics.
- [ ] Fix and verify service action/lifecycle behavior, notification actions and process recovery.
- [ ] Verify Cloudflare binary compatibility on Android ARM and harden download/reconnect handling.
- [ ] Complete Telegram update processing and meaningful bot behavior; do not treat logging received update keys as bot integration.
- [ ] Complete WebSocket client authentication, room lifecycle and validation.
- [ ] Add automated tests for path traversal, ZIP limits, overwrite prevention, Ktor routes, room handling and service lifecycle.
- [ ] Run CI, create fresh APK, then perform end-to-end device test: start host → serve a test game page → open it through public HTTPS URL → stop host cleanly.

## Acceptance rule

A source file existing or an APK compiling does not mean a feature is complete. Mark a feature done only after automated checks and relevant runtime behavior are verified.

## Next concrete step

Check the current Android CI result. Fix all compilation errors before proceeding. Then continue with the Web Root file manager UI and connect it to the existing safe file manager implementation.
