# ServerHost implementation checklist

Working branch: `serverhost/android-hosting`  
Protected scope: `main` is not to be modified.

## Product goal

Deliver a complete, installable Android hosting application that can host the Freight Tycoon game without requiring a separate hosting provider for the game runtime. The APK must be a working product, not a build-only shell.

Required product scope:
- Kotlin Android application, Jetpack Compose Material 3 dark UI.
- Embedded Ktor CIO HTTP server serving `filesDir/www`, REST endpoints, Telegram bot/webhook or long polling, and WebSocket multiplayer.
- Foreground service with persistent notification and explicit stop control; correct wake/Wi-Fi locks and lifecycle handling.
- Cloudflare Quick Tunnel lifecycle, binary acquisition/verification, public URL display, reconnect/error handling.
- Web Root file manager with directory operations and safe ZIP import.
- Device/server telemetry, live logs, settings for port, bot token, and tunnel behavior.
- Dashboard and navigation exposing all core controls; no placeholder-only screens.
- Automated CI: compile, tests, debug APK artifact; release build/signing path documented and validated when credentials are available.

## Current honest status

**The application is NOT complete.** The previous APK only proves that the Android project compiles and packages. The screenshot from the device shows the bootstrap placeholder, not a usable hosting dashboard. Do not describe this APK as a working host.

## Build infrastructure — complete

- [x] Dedicated working branch `serverhost/android-hosting`.
- [x] Android Gradle root project, app module, Version Catalog, Kotlin DSL.
- [x] Compose/Material 3 dependencies and Android manifest baseline.
- [x] GitHub Actions debug APK workflow.
- [x] Ktor module wired into Android app build.
- [x] Ktor source directory correctly connected to Gradle module.
- [x] CI dependency resolution and initial Kotlin/Ktor compile errors corrected.
- [x] Debug APK workflow run `48647499496` succeeded; artifact `serverhost-debug-apk`, ID `16455064366`, 15,962,179 bytes.

## Existing implementation — present in source, not yet accepted as product-complete

- [ ] Ktor server core: startup/shutdown, route behavior, static Web Root, REST API, health endpoints.
- [ ] Telegram: real command/update processing, webhook/long-polling lifecycle, secret handling and user-facing status.
- [ ] WebSocket: room lifecycle, client identity/authentication, disconnect/reconnect and message validation.
- [ ] Android foreground service: permissions, notification actions, lifecycle, locks and process recovery.
- [ ] Cloudflare: Android ARM binary compatibility, secure download/checksum, tunnel start/stop, URL parsing, timeout and recovery.
- [ ] Web Root manager: path traversal protection, ZIP limits, rollback correctness and automated tests.
- [ ] Telemetry: meaningful live measurements and UI presentation.
- [ ] Compose UI: dashboard, server controls, tunnel status/URL, bot settings, file manager, telemetry, logs and navigation.
- [ ] End-to-end validation on physical Android device, including an actual game page served from Web Root and reachable through the public tunnel.

## Verified facts and limitations

- [x] Standalone Ktor Server Core CI passed (run `48645449106`).
- [x] Android `:app:assembleDebug` passed (run `48647499496`).
- [x] The device installed and launched the APK; the visible UI is only the placeholder.
- [ ] Cloudflare binary execution has not been verified on Android hardware.
- [ ] No successful end-to-end hosting test has been performed.
- [ ] Telegram command handling and WebSocket client authentication are incomplete.
- [ ] File manager and service lifecycle tests are not complete.

## Delivery gates

A feature is complete only when its implementation, automated checks, and relevant runtime behavior are verified. A successful APK build alone is not acceptance.

1. Build a complete Compose dashboard and wire all controls to real service state.
2. Complete and test the embedded Ktor server and WebSocket/Telegram integrations.
3. Complete the Android foreground service and Cloudflare tunnel lifecycle.
4. Complete Web Root, ZIP safety, telemetry, settings and logs.
5. Add unit/integration tests and run all CI workflows.
6. Produce a fresh APK and perform end-to-end device testing: start host → serve a test game page → obtain public URL → open the page from an external client → stop host cleanly.

## Next concrete step

Audit the existing Android/Ktor files against the product scope above, then implement the complete Compose dashboard and connect it to the real service state. Do not block UI/product work on testing the current placeholder APK. Do not call the host complete until all delivery gates pass.
