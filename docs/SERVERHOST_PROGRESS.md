# ServerHost implementation checklist

Working branch: `serverhost/android-hosting`  
Protected scope: do not modify `main`.

## Current stage

Stage 4 — Web Root file management and device telemetry: source files added. Android app compilation is not yet verified because the Android Gradle application project from Stage 1 has not been integrated.

## Completed / present in branch

- [x] Separate working branch `serverhost/android-hosting`.
- [x] Ktor server-core module and its standalone CI workflow.
- [x] Ktor static hosting, REST endpoints, WebSocket room manager, Telegram client, and shared log bus sources.
- [x] Foreground service source with persistent notification and stop action.
- [x] Cloudflare quick-tunnel manager source with download, version check, process lifecycle, and URL detection.
- [x] Web Root file manager: list, create directory, delete, rename, canonical path containment.
- [x] ZIP import with entry-count and expanded-size limits; rejects traversal paths and refuses overwrites.
- [x] Device telemetry snapshot: app/system memory, process CPU time, Android/device metadata, and internal storage capacity.

## Verified facts

- [x] Standalone Kotlin server-core CI passed earlier (run 48641571928, commit 8ea309e4fe3f16949f5bf2492ba23373439c41af).
- [x] Existing Android service/tunnel and Stage 4 sources are committed to this branch.
- [ ] No successful Android APK build has been recorded.
- [ ] Cloudflare binary execution has not been verified on a physical Android device.
- [ ] Telegram command handling and WebSocket client authentication are not complete.

## Remaining work

- [ ] Stage 1 integration: Android root Gradle settings/build files, version catalog, app Gradle module, Gradle wrapper, Android manifest/resources consistency, and GitHub Actions APK workflow.
- [ ] Connect `android/server-core` to the Android app and reconcile actual constructor/API signatures.
- [ ] Run Android debug build in GitHub Actions and fix compile errors before proceeding to release packaging.
- [ ] Stage 5: Compose Material 3 dashboard, navigation, ViewModels, file manager UI, telemetry UI, server/tunnel controls, settings, and logs.
- [ ] Add tests for file manager path traversal, ZIP limits, overwrite prevention, and service lifecycle.

## Next concrete step

Complete Stage 1 Gradle integration on this branch, wire the server-core module into the Android app, then run the first `assembleDebug` GitHub Actions build. Do not describe the Android service or file manager as compiled until that workflow passes.
