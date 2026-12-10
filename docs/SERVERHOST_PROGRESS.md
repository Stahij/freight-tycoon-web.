# ServerHost implementation checklist

Working branch: `serverhost/android-hosting`  
Protected scope: `main` is not to be modified.

## Product goal

Deliver a complete Android hosting application capable of serving Freight Tycoon from the phone and exposing it over HTTPS. The APK must be a working host, not a build-only shell.

## Current stage

Stage 2 — Functional Android control panel and service integration: IN PROGRESS.

## Device feedback — 2026-12-11

- [x] User reported that installed app displays only “ServerHost / Android host foundation” and no navigation.
- [x] Inspected source at APK build commit `24df04a8447e3e0efd399c6dc90ca02833ca1661`: `MainActivity` contains Compose dashboard and bottom navigation for Overview, Files, Logs and Settings.
- [x] Inspected the delivered APK at `/mnt/data/serverhost_apk/app-debug.apk`: DEX contains dashboard strings including “Локальный игровой хост” and “СОСТОЯНИЕ ХОСТА”; it does not contain the literal “Android host foundation” seen in the screenshot. This indicates the screenshot is not showing the delivered APK contents, or the installed app/package was not updated to that artifact. Root cause is not yet confirmed.
- [ ] Produce a uniquely identifiable build (`versionCode 2`, `versionName 0.2.0`) and verify the artifact contents before asking for another device check.

## Completed in source

- [x] Dedicated branch `serverhost/android-hosting`; main untouched.
- [x] Android Gradle project, Kotlin DSL, Version Catalog, Compose Material 3 and CI build workflow.
- [x] Ktor module connected to Android app.
- [x] Compose dashboard and navigation: Overview, Files, Logs, Settings.
- [x] Overview controls for server start/stop and Cloudflare tunnel start/stop.
- [x] Port setting; Telegram token, webhook secret and auto-tunnel preferences.
- [x] Observable host/tunnel state and bounded in-process log feed.
- [x] Public tunnel URL display and clipboard copy.
- [x] Web Root browser with folder navigation, create folder, rename, recursive delete.
- [x] ZIP import through Android document picker, with manager-side traversal/entry/expanded-size protections.
- [x] Multi-file upload through Android document picker; collision-safe import that refuses overwrite.
- [x] Dashboard device telemetry cards: app memory, system RAM, internal storage and Android/device information; periodic snapshots do not spam the event log.
- [x] Serialized foreground-service start/stop/tunnel lifecycle commands with a Mutex to prevent overlapping operations.

## Verification

- [x] Earlier Ktor CI passed (run 48645449106).
- [x] Earlier Android APK build passed (run 48647499496), but that APK contained only a placeholder.
- [x] Dashboard-only build commit `d0c801d53f3e57264af5c9a34655d835acbdf984` passed Android CI (run 48650882767).
- [ ] Latest full Android build including Web Root UI, multi-file upload, telemetry and lifecycle serialization — pending CI.
- [ ] Server HTTP/static file serving end-to-end on device.
- [ ] Cloudflare binary execution and public URL reachability on Android.
- [ ] Telegram bot command/update handling.
- [ ] WebSocket multiplayer authentication and reconnect behavior.
- [ ] File manager ZIP rollback/path safety automated tests.
- [ ] Physical device end-to-end hosting test.

## Remaining product work

- [ ] Validate and harden Android service lifecycle, notification actions and process recovery.
- [ ] Verify Cloudflare binary compatibility on Android ARM; harden download, tunnel failure and reconnect handling.
- [ ] Complete Telegram update processing and actual bot commands; logging update keys is not sufficient.
- [ ] Complete WebSocket client authentication, room lifecycle, validation and reconnect.
- [ ] Add automated tests for file manager, ZIP limits/rollback, Ktor routes, room handling and service lifecycle.
- [ ] Add file upload progress, storage/error handling and operational feedback for large game archives.
- [ ] Run full CI and inspect build/test results; fix all failures.
- [ ] Produce fresh APK and perform device acceptance: start host → upload game files → serve a test page → open it through public HTTPS URL from an external client → stop host cleanly.

## Acceptance rule

A source file existing or an APK compiling does not mean a feature is complete. Mark a feature done only after automated checks and relevant runtime behavior are verified.

## Next concrete step

Confirm latest Android CI. Then continue Cloudflare compatibility investigation and service lifecycle tests; physical Android validation is still required before calling hosting operational.
