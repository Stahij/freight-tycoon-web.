# ServerHost implementation checklist

Working branch: `serverhost/android-hosting`  
Protected scope: `main` has not been modified.

## Current stage

Stage 1 — Android Gradle integration and first APK build. Project configuration, app module, Compose bootstrap activity, and GitHub Actions workflow are now committed. The first corrected CI runs are still executing; no successful APK artifact has been confirmed.

## Completed / present in branch

- [x] Separate working branch `serverhost/android-hosting`.
- [x] Android Gradle root settings and project build file.
- [x] Gradle version catalog and Android app module configuration.
- [x] Minimal Compose launcher activity and manifest registration.
- [x] GitHub Actions workflow for Gradle configuration, debug APK assembly, and artifact upload.
- [x] Ktor module wired as `:server-core` dependency in the Android app.
- [x] Ktor source directory explicitly connected to its Gradle module.
- [x] Kotlin plugin versions aligned between Android and standalone Ktor build.
- [x] Removed unavailable `ktor-server-static-content-jvm` dependency; static hosting APIs remain supplied by Ktor server core.
- [x] Added Google-hosted Maven Central mirror to reduce CI dependency-resolution failures.
- [x] Fixed the first compiler-reported Ktor API/type errors in server startup, request pipeline access, WebSocket close calls, and Telegram JSON construction.
- [x] Stage 2 Ktor source files, Stage 3 service/tunnel source files, and Stage 4 Web Root/telemetry source files are present.

## Verified facts

- [x] Android SDK setup action failure was traced to its default request for the obsolete SDK package `tools`; that action was removed in favor of the GitHub-hosted runner SDK.
- [x] The first real Ktor compile exposed an invalid dependency coordinate. That dependency has been removed.
- [x] A later Ktor compile attempt failed during dependency resolution because Maven Central returned HTTP 429 for Kotlin Gradle Plugin artifacts. A Google-hosted Maven Central mirror has since been added.
- [ ] Ktor source compilation has not yet completed successfully.
- [ ] Android Gradle configuration and `assembleDebug` have not yet completed successfully.
- [ ] No APK artifact is available yet.
- [ ] Cloudflare binary execution has not been verified on a physical Android device.
- [ ] Telegram command handling and WebSocket client authentication are not complete.

## Active CI runs

- Kotlin Server Core CI: run 48644398444 (latest compile attempt).
- ServerHost Android APK: run 48644398445 (latest APK attempt).

## Remaining work

- [ ] Get the corrected Ktor compile CI to pass.
- [ ] Get Android Gradle configuration and `assembleDebug` to pass; fix source or Gradle errors revealed by CI.
- [ ] Confirm the debug APK artifact can be downloaded.
- [ ] Stage 5: Compose Material 3 dashboard, navigation, ViewModels, file manager UI, telemetry UI, server/tunnel controls, settings, and logs.
- [ ] Add tests for file manager path traversal, ZIP limits, overwrite prevention, and service lifecycle.

## Next concrete step

Inspect the two active CI runs, fix any actual compile/configuration errors, and only mark Stage 1 complete after the debug APK artifact is uploaded successfully.
