# ServerHost implementation checklist

Working branch: `serverhost/android-hosting`  
Protected scope: `main` has not been modified.

## Current stage

Stage 1 — Android Gradle integration and first APK build. Project configuration and app module are in place. The APK workflow now reaches Kotlin compilation; the latest failure was a Kotlin property/function typo in ServerHostService.kt. That typo has been fixed in commit 5dd1d7c72c6e3c4962f9f6a18abd6fb7cb9fe02f. The new APK run must pass and upload its artifact before Stage 1 is complete.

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
- [x] Standalone Ktor Server Core CI passed (run 48645449106); the APK workflow also reached and passed `:server-core:compileKotlin`.
- [ ] Android app compilation and `assembleDebug` have not yet completed successfully; run 48646343267 failed at `ServerHostService.kt:162` because `update.keys()` invoked a property as a function. Fixed to `update.keys` in commit 5dd1d7c.
- [ ] No APK artifact is available yet.
- [ ] Cloudflare binary execution has not been verified on a physical Android device.
- [ ] Telegram command handling and WebSocket client authentication are not complete.

## Latest CI results

- Kotlin Server Core CI: run 48645449106 — passed.
- ServerHost Android APK: run 48646343267 — failed at `:app:compileDebugKotlin` on the `update.keys()` typo; Gradle configuration and `:server-core:compileKotlin` passed.
- Fix committed: `5dd1d7c72c6e3c4962f9f6a18abd6fb7cb9fe02f`; the follow-up APK run is expected from this commit and must be checked.

## Remaining work

- [ ] Get Android Gradle configuration and `assembleDebug` to pass; fix source or Gradle errors revealed by CI.
- [ ] Confirm the debug APK artifact can be downloaded.
- [ ] Stage 5: Compose Material 3 dashboard, navigation, ViewModels, file manager UI, telemetry UI, server/tunnel controls, settings, and logs.
- [ ] Add tests for file manager path traversal, ZIP limits, overwrite prevention, and service lifecycle.

## Next concrete step

Check the APK workflow triggered by commit 5dd1d7c; inspect and fix any new compile/build errors. Only mark Stage 1 complete after the debug APK artifact is uploaded successfully.
