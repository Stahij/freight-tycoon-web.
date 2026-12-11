# ServerHost implementation checklist

Working branch: `main`  
Source branch retained: `serverhost/android-hosting` (reference only; active development continues on main).

## Product goal

Deliver a complete Android hosting application capable of serving Freight Tycoon from the phone and exposing it over HTTPS. The APK must be a working host, not a build-only shell.

## Current stage

Mainline integration completed; AI Supervisor baseline added. Physical-device acceptance and runtime hardening remain in progress.

## Device feedback — 2026-12-11

- [x] User reported that installed app displays only “ServerHost / Android host foundation” and no navigation.
- [x] Inspected source at APK build commit `24df04a8447e3e0efd399c6dc90ca02833ca1661`: `MainActivity` contains Compose dashboard and bottom navigation for Overview, Files, Logs and Settings.
- [x] Inspected the delivered APK at `/mnt/data/serverhost_apk/app-debug.apk`: DEX contains dashboard strings including “Локальный игровой хост” and “СОСТОЯНИЕ ХОСТА”; it does not contain the literal “Android host foundation” seen in the screenshot. This indicates the screenshot is not showing the delivered APK contents, or the installed app/package was not updated to that artifact. Root cause is not yet confirmed.
- [x] Produced uniquely identifiable build 0.2.0 (`versionCode 2`, `versionName 0.2.0`); CI verified APK output and uploaded artifact.
- [x] User installed and physically tested ServerHost 0.2.0; Compose UI and all four navigation sections are visible.
- [x] Video log confirms Cloudflare process launch fails with `error=13, Permission denied` for `files/bin/cloudflared`.
- [ ] Verify local HTTP/static file serving on the physical device.
- [ ] Verify a working Cloudflare tunnel and public HTTPS URL on the physical device.

## Completed in source

- [x] Android ServerHost source merged into `main` while preserving newer Freight Tycoon files.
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
- [x] Added a Ktor integration smoke test that starts the real CIO server, requests the Web Root `/` and `/api/health/live`, and checks status/body.

## Verification

- [x] Earlier Ktor CI passed (run 48645449106).
- [x] Earlier Android APK build passed (run 48647499496), but that APK contained only a placeholder.
- [x] Dashboard-only build commit `d0c801d53f3e57264af5c9a34655d835acbdf984` passed Android CI (run 48650882767).
- [x] Latest full Android build at commit `9b947ec7efb3732335f6fb99ff2930ea588e2db8` passed (APK workflow run 48655145070).
- [x] Freight Tycoon checks at the same commit passed (run 48655145108).
- [ ] New Ktor HTTP smoke test — CI in progress (APK workflow run 48662111381; separate Kotlin core CI run 48662103739).
- [ ] Server HTTP/static file serving end-to-end on device.
- [ ] Cloudflare binary execution and public URL reachability on Android.
- [x] Added Telegram command handling for `/start`, `/help`, `/status`, `/rooms`, and `/url`; command replies are wired to the live server, room registry, and tunnel state. CI verification is running; Telegram API/device runtime still pending.
- [ ] WebSocket multiplayer authentication and reconnect behavior.
- [x] Added global/per-room WebSocket connection caps (256 total, 32 per room), server-assigned player IDs, and per-connection message rate limiting (30 messages/10 seconds) in addition to the existing 8 KiB payload limit. Runtime/client compatibility still needs verification.
- [ ] File manager ZIP rollback/path safety automated tests.
- [ ] Physical device end-to-end hosting test.

## Cloudflare Android investigation — 2026-12-11

- [x] Confirmed the current implementation downloads the official `cloudflared-linux-arm64` or `cloudflared-linux-arm` release asset into app `filesDir/bin`, then attempts `setExecutable(true)` and `ProcessBuilder`.
- [x] Physical device evidence confirms this location/launch approach fails with Android `error=13: Permission denied`; changing POSIX executable bits alone has not solved it.
- [x] External Android implementation research identifies app-data `filesDir` no-exec/W^X restrictions and packages executable payloads under `jniLibs`, extracted to `nativeLibraryDir`, as one workaround. This is a candidate fix, not yet validated in this app.
- [x] Identified a second independent risk: stock Linux Go `cloudflared` may fail DNS on non-root Android because its resolver expects `/etc/resolv.conf` and can fall back to localhost port 53. Fixing file execution alone would not prove a working tunnel.
- [x] Reviewed an Android-specific Rust/QUIC Quick Tunnel project as a possible alternative. Its wrapper repository is GPL-3.0; the Rust crate subdirectory declares MIT OR Apache-2.0 and has separate license files. Reuse requires auditing dependency provenance and notices; do not copy the wrapper project wholesale.
- [x] Confirmed Android NDK supports ARM64 and that `cargo-ndk` can emit native libraries into Android's `jniLibs` layout. This is a build path, not proof that this crate compiles or works in this app.
- [ ] Establish the phone's actual supported ABI(s) from device evidence; do not infer ABI from marketing chipset alone.
- [x] Audited `ai-tech-db/cloudflare-quick-tunnel-android`: the repository wrapper is GPL-3.0, but its nested `rust/cloudflare-quick-tunnel-rs-v2` crate declares MIT OR Apache-2.0 and includes separate license/third-party notice files. Do not copy the GPL Android wrapper wholesale.
- [x] Audited the native interface: Rust exports `quick_tunnel_start/url/stop`; the sample C JNI shim hard-codes `com.aitechdb.ghostchat.MainActivity`, and Rust's platform-verifier JNI entrypoint also hard-codes that package/class. Both require a ServerHost-specific bridge/init call.
- [x] Confirmed the Rust crate has an Android-specific DNS adapter and platform certificate-verifier integration, addressing the two risks identified in the existing Go-binary path at source level; Android device behavior is still unverified.
- [ ] Build an isolated ARM64 JNI proof-of-concept; do not yet replace the existing tunnel manager.
- [ ] Validate Quick Tunnel connection, public URL, HTTP response and clean shutdown on the phone.

## Remaining product work

- [ ] Validate and harden Android service lifecycle, notification actions and process recovery.
- [ ] Complete Telegram update processing and actual bot commands; logging update keys is not sufficient.
- [ ] Complete WebSocket client authentication, room lifecycle, validation and reconnect.
- [ ] Add automated tests for file manager, ZIP limits/rollback, room handling and service lifecycle.
- [ ] Add file upload progress, storage/error handling and operational feedback for large game archives.
- [ ] Run full CI and inspect build/test results; fix all failures.
- [ ] Produce fresh APK and perform device acceptance: start host → upload game files → serve a test page → open it through public HTTPS URL from an external client → stop host cleanly.

## Acceptance rule

A source file existing or an APK compiling does not mean a feature is complete. Mark a feature done only after automated checks and relevant runtime behavior are verified.

## Latest implementation update — 2026-12-11

- [x] Added working Telegram text-command dispatch in `ServerHostService`: `/start`, `/help`, `/status`, `/rooms`, `/url`.
- [x] Command responses read the actual Ktor server state, room snapshots and Cloudflare tunnel state; failures are logged without crashing the polling loop.
- [x] Telegram command change passed Android CI and Ktor HTTP smoke test (run 48666115999); real bot token/device test remains pending.
- [x] Added WebSocket capacity limits, server-side player identity, and rate limiting. Follow-up CI completed successfully: web checks/tests run 48667213655 and Kotlin server-core compile run 48667213805.

## Next concrete step

Run the Android build and server-core tests for the current `main` commit, resolve any compile failures, then install the fresh APK and complete the physical-device acceptance checks listed below. The Rust Quick Tunnel/JNI build is already verified at APK packaging level; public HTTPS connectivity still requires a phone test.


## Latest implementation update — 2026-12-11 (native tunnel build spike)

- [x] Added a CI-only ARM64 Android native-library build step for the audited Rust crate, pinned to source repository commit `485e881417e96dad8675ad51cedc880c371d9fd7`.
- [x] CI builds only the nested MIT OR Apache-2.0 Rust crate, not the GPL-3.0 Android sample wrapper.
- [ ] Confirm the native crate cross-compiles successfully with Android NDK 27.2.12479018 and Rust 1.86.
- [ ] Inspect the produced ELF ABI and verify the APK packages `libdl_cloudflare_quick_tunnel_v2.so`.
- [ ] Implement ServerHost-owned JNI entrypoints and platform-verifier initialization; current sample JNI class names target GhostChat and must not be used as-is.
- [ ] Run the native tunnel on the actual phone and verify public HTTPS reachability.

This is a build proof-of-concept only. The existing Kotlin tunnel manager remains unchanged until the native library and JNI lifecycle are validated.


## CI failure diagnosis and correction — 2026-12-11

- [x] Inspected failed Android workflow run 48669517715: Gradle configuration and Ktor HTTP smoke test passed; failure occurred in `android-actions/setup-android@v3` before Rust installation/build.
- [x] Root cause confirmed from runner log: the action invoked `sdkmanager tools`, but the current Android SDK repository no longer provides the legacy `tools` package (`Failed to find package 'tools'`).
- [x] Updated the setup action input to install `platform-tools` only; command-line tools are already installed by the action, and NDK remains installed explicitly in the following step.
- [x] Freight Tycoon web checks run 48669517942 passed.
- [ ] Re-run Android CI and verify NDK installation, Rust toolchain, ARM64 native library build, APK packaging and artifact upload.

The failure was CI environment setup, not a Kotlin or application test failure. Native tunnel integration remains unverified.


## Second Android CI failure diagnosis — 2026-12-11

- [x] Android SDK/NDK setup and Rust/cargo-ndk installation now pass; Gradle configuration and Ktor tests pass.
- [x] Diagnosed native-build step failure: `cargo-ndk` invoked Cargo metadata from the ServerHost repository root, so Cargo could not find a root `Cargo.toml` despite the external crate manifest path argument.
- [x] Changed the workflow to enter the pinned third-party Rust crate directory before invoking `cargo ndk`; output path is now absolute under this repository's Android `jniLibs` directory.
- [ ] Verify that the native crate actually compiles for `arm64-v8a`; inspect the produced shared library and APK packaging in the next CI run.

This correction addresses the working-directory failure only. It does not yet prove native-library compatibility or tunnel runtime behavior.


## Third Android CI failure diagnosis — 2026-12-11

- [x] Confirmed Android SDK/NDK setup, Rust installation, Gradle configuration, Ktor tests, and Freight Tycoon web checks pass.
- [x] Diagnosed native crate build failure from run 48670724096: the pinned Rust 1.86 toolchain is older than the currently resolved transitive dependencies require. Cargo reports encoding_rs and ICU 2.x require Rust 1.88, while uuid 1.29.3 requires Rust 1.89.
- [x] Raised the CI Rust toolchain to 1.89.0, the minimum version explicitly required by the reported dependency set; this does not alter the third-party source or app implementation.
- [ ] Re-run the ARM64 native build; then verify ELF architecture and APK packaging.
- [ ] Continue with ServerHost-specific JNI and physical-device tunnel validation only after the native library builds successfully.

The failed run did not reach APK assembly. The web checks are green; the Android workflow is blocked only at the Rust dependency/toolchain compatibility step.


## Native Quick Tunnel integration — 2026-12-11

- [x] Verified successful Android CI run 48672250733: Gradle configuration, Ktor tests, ARM64 Rust cross-compilation, APK assembly and artifact upload all passed.
- [x] Downloaded the produced APK artifact and inspected its ZIP contents: `lib/arm64-v8a/libdl_cloudflare_quick_tunnel_v2.so` is packaged (14.36 MB).
- [x] Added a ServerHost-owned JNI C bridge for native start, URL retrieval and stop; no GhostChat JNI names are retained in the bridge.
- [x] Added a Kotlin JNI wrapper and changed the tunnel manager to use the native Quick Tunnel API instead of downloading/executing the Go `cloudflared` binary from app-private storage.
- [x] Updated the Android CI build to compile the JNI C shim into the pinned Rust shared library and rename the Rust TLS verifier JNI entrypoint to the ServerHost class.
- [ ] Confirm the new JNI-linked library compiles and is packaged by CI.
- [ ] Install the new APK on the physical phone and verify TLS verifier initialization, tunnel registration, public HTTPS response and graceful shutdown.
- [ ] Inspect native logs on device if connection fails; source-level success is not runtime acceptance.

The previous successful APK proves only that the Rust library can be built and packaged. It did not contain the ServerHost JNI bridge and must not be treated as a working tunnel release. The latest commits now add that bridge and route the Kotlin tunnel manager through it; device validation remains mandatory.


## Latest implementation update — 2026-12-11 (JNI bridge verified in APK)

- [x] Android workflow run 48684703809 completed successfully on branch `serverhost/android-hosting`, commit `a2e499d8fc037ff56c875c3d994a4f775c1be0fe`.
- [x] All Android workflow steps passed, including Gradle configuration, Ktor HTTP smoke tests, ARM64 Rust native build, APK assembly, native JNI export verification and artifact upload.
- [x] Freight Tycoon web checks run 48684703905 passed.
- [x] Downloaded artifact `serverhost-debug-apk` (artifact 16473213049) and inspected the actual APK archive.
- [x] Confirmed APK packages both `lib/arm64-v8a/libdl_cloudflare_quick_tunnel_v2.so` and `lib/arm64-v8a/libserverhost_jni.so`.
- [x] ELF inspection confirms both libraries are ELF64/AArch64; JNI bridge has a dynamic dependency on the Rust Quick Tunnel library.
- [x] Confirmed exported JNI functions `nativeStart`, `nativeUrl`, `nativeStop` in `libserverhost_jni.so`; confirmed the TLS platform-verifier JNI entrypoint and `quick_tunnel_start/url/stop` in the Rust library.
- [ ] Install this APK on the physical phone and verify TLS verifier initialization, tunnel registration, public HTTPS response and graceful shutdown.
- [ ] Verify local HTTP/static file serving on the physical device.
- [ ] Continue WebSocket and ZIP safety automated tests, then service lifecycle and Telegram runtime validation.

The JNI symbol issue is resolved at build and APK-linkage level. This does not yet prove that the Quick Tunnel can connect from the physical Android device; keep tunnel runtime acceptance open.


## ServerHost 0.2.1 version bump — 2026-12-11

- [x] Corrected the app version after identifying that the JNI-fixed APK had still been built as 0.2.0.
- [x] Set Android `versionCode = 3` and `versionName = "0.2.1"` on `serverhost/android-hosting` (commit `f901058cf94998545ba0fdec05b7b6b16263f92f`).
- [ ] Re-run Android CI and inspect the produced APK metadata to confirm version 0.2.1 / versionCode 3.
- [ ] Verify the new 0.2.1 APK on the physical phone: local HTTP and Cloudflare Quick Tunnel public HTTPS.


## ServerHost 0.2.1 debug APK built — 2026-12-11

- [x] Android workflow run 48686869005 completed successfully for commit `f901058cf94998545ba0fdec05b7b6b16263f92f` on `serverhost/android-hosting`.
- [x] Gradle configuration, Ktor HTTP smoke test, ARM64 Rust build, APK assembly, JNI export check and artifact upload all passed.
- [x] Artifact `serverhost-debug-apk`, ID `16475121692`, downloaded and unpacked; APK is 30,909,259 bytes.
- [x] APK contains `libdl_cloudflare_quick_tunnel_v2.so` and `libserverhost_jni.so` under `lib/arm64-v8a/`.
- [x] Independently inspected extracted native libraries: ELF64/AArch64; JNI bridge exports `nativeStart`, `nativeUrl`, and `nativeStop`.
- [x] Build source for this artifact is commit `f901058...`, which sets `versionCode = 3` and `versionName = "0.2.1"`. The APK is a debug build (`0.2.1-debug`), not a production release.
- [ ] Install on physical phone and verify app startup, local HTTP/static file serving, Cloudflare tunnel registration/public HTTPS and graceful stop.
- [ ] Telegram token/runtime and WebSocket integration acceptance remain open.


## Physical device validation — 2026-12-11

- [x] User confirmed ServerHost 0.2.1-debug is installed (Android App info shows version 0.2.1-debug).
- [x] Physical device local HTTP check passed: Chrome opened `http://127.0.0.1:8080` and displayed the ServerHost online page.
- [x] Physical device Cloudflare Quick Tunnel check passed: app displayed an active public `trycloudflare.com` HTTPS URL.
- [x] Public HTTPS check passed from Chrome on the same phone: the Cloudflare URL returned the same ServerHost online page. This confirms tunnel-to-phone HTTP routing, but not access from a separate external device/network.
- [x] Confirmed Web Root `/files/www` is empty; Freight Tycoon game files have not yet been uploaded.
- [x] Identified file-manager horizontal overflow: four action buttons were placed in one unwrapped Row, causing the rightmost control to be clipped on the phone.
- [x] Fixed file-manager actions into two full-width rows with weighted buttons; changed the header version label to use `BuildConfig.VERSION_NAME` so it reflects the installed build rather than a hard-coded 0.2.0.
- [ ] Run Android CI for the UI fix and inspect the new APK before asking the user to install it.
- [ ] Verify public URL from a second device or external network.
- [ ] Upload Freight Tycoon web build into `/files/www` and verify the game loads over public HTTPS.

## Next concrete step

Wait for Android CI on commit `4f3d0c97513ca1ca45f32e065cc4764c7abd321c`. If green, deliver one updated APK containing the file-manager responsive layout and dynamic version label. Then upload the Freight Tycoon web build and test it through the tunnel.


### Responsive file-manager fix — CI result

- Commit `4f3d0c97513ca1ca45f32e065cc4764c7abd321c` passed Android workflow run `48691003153` (run 51): Gradle config, Ktor HTTP smoke tests, ARM64 native Quick Tunnel build, APK assembly, JNI/native-library verification, and artifact upload all succeeded.
- Freight Tycoon checks run `48691003130` also passed.
- Artifact `serverhost-debug-apk` (ID `16477540682`) downloaded and extracted; APK exists at `app-debug.apk`, 30,909,259 bytes.
- [ ] Deliver updated APK and have user verify file-manager buttons fit within screen and header displays 0.2.1-debug.


### Preparing Freight Tycoon Web Root ZIP for phone import

- Inspected the repository's actual static browser game entrypoint. The deployable offline prototype is `index.html` plus `styles.css`, `src/app.js`, `src/game.js`, `manifest.webmanifest`, `icon.svg`, and `sw.js`.
- Confirmed the root browser prototype stores game state in browser localStorage. The separate `miniapp.html` is Telegram-authenticated and calls server API endpoints; it is intentionally not the entrypoint for this static Web Root package.
- Added workflow `.github/workflows/package-web-root.yml` on `serverhost/android-hosting`. It runs npm checks/tests and packages only the static browser game files with `index.html` at ZIP root, then uploads artifact `freight-tycoon-webroot`.
- Commit: `52a8f55150eb2053a3de1dd5c424a6990c3f748d`.
- [ ] Wait for package workflow; download artifact and inspect ZIP paths/content.
- [ ] Give user ZIP for import into ServerHost `/files/www`.
- [ ] Verify game loads from local and public HTTPS URLs after import.

- [x] Package workflow run `48694110119` succeeded; npm check/build/tests passed.
- [x] Downloaded artifact `freight-tycoon-webroot` (ID `16477228898`) and extracted the inner import ZIP.
- [x] Verified `freight-tycoon-webroot-import.zip`: archive integrity passes; root contains `index.html`, `styles.css`, `manifest.webmanifest`, `icon.svg`, `sw.js`, and `src/app.js`, `src/game.js`.
- [ ] User imports ZIP into ServerHost `/files/www`; then verify local and public HTTPS game loading.
- Note: this is the repository's current browser prototype, with local browser save state. It is not yet the fully connected multiplayer Telegram Mini App/backend experience.


### Phone import confirmation — 2026-12-11

- [x] User imported `freight-tycoon-webroot-import.zip` into ServerHost Web Root `/files/www`.
- [x] User screenshots show `index.html`, `styles.css`, `manifest.webmanifest`, `icon.svg`, `sw.js`, and `src/` present in the Web Root.
- [ ] Inspect `/files/www/src/` on device and confirm `app.js` and `game.js` are present.
- [ ] Open local `http://127.0.0.1:8080` and verify Freight Tycoon game UI, not ServerHost placeholder.
- [ ] Open active Cloudflare HTTPS URL and verify game UI.
- [ ] Then test from a second device/network.


## Mainline integration — 2026-12-11

- [x] Merged the Android ServerHost platform into main without replacing newer Freight Tycoon game/backend files.
- [x] Preserved the newer mainline ServerHostService implementation where it differed from the source branch.
- [x] Added a local AI Supervisor owned by the foreground hosting service.
- [x] Added 15-second telemetry checks for RAM, app memory, storage, process CPU and server state.
- [x] Added transition-based alerts to avoid repeating the same warning every sample.
- [x] Added dashboard status for AI Supervisor.
- [x] Added pure Kotlin health-analyzer tests.
- [ ] Verify Android CI after the mainline integration and AI Supervisor changes.
- [ ] Install the resulting APK and verify monitoring while the screen is off.
- [x] Define a provider-neutral, privacy-minimized AI incident-analysis contract.
- [ ] Select a local or remote model provider and implement secure credential storage plus the provider adapter.

The local supervisor is deterministic and remains active without a network or model provider. Generative AI is an optional incident-analysis layer and must not control safety-critical behavior directly.


## Hybrid AI integration — 2026-12-11

- [x] Added Android Keystore AES-GCM vault for the cloud provider credential.
- [x] Added configurable HTTPS chat-completions adapter for OpenAI-compatible providers; no provider or model is hard-coded.
- [x] Added Settings controls for provider endpoint, model, API key and cloud-analysis opt-in.
- [x] Cloud analysis is triggered only for a newly detected local incident, not every 15-second telemetry sample.
- [x] Cloud payload is limited to the finding and numeric resource measurements plus server/tunnel booleans; raw logs, Telegram credentials, project files and request payloads are excluded.
- [x] Added bounded request timeouts and diagnostic-only model instructions; model output is never executed.
- [ ] Run Android CI and fix any compilation/test failures.
- [ ] Configure a provider endpoint/model/key on the phone and verify one test incident end-to-end.
- [ ] Decide later whether an on-device generative model is worth its RAM, storage and thermal cost; current local layer is deterministic monitoring, not an installed LLM.


## Local-first AI implementation — 2026-12-11

- [x] Added an ARM64 llama.cpp JNI inference engine, pinned to commit d3178706c44cca43ac5f4c37b60715f9aa254938.
- [x] Added local Qwen3-0.6B Q4_K_M model download into app-private storage, with size bounds, partial-file handling and GGUF magic validation.
- [x] Added on-demand local incident analysis; model is unloaded after each run to release host RAM.
- [x] Changed supervisor order: local LLM first; explicitly configured cloud model only as fallback after local absence/failure.
- [x] Added Settings controls to download, remove and self-test the local model.
- [x] Bumped Android package version to 0.3.0 / versionCode 4.
- [x] Extended Android CI to build and package the native inference engine, debug APK and unsigned release APK.
- [ ] Verify native compilation and both APK artifacts in CI.
- [ ] Download the model and run self-test on the physical phone.
- [ ] Measure first-load time, tokens/sec, peak RAM, temperature and stability during repeated incident analysis.
- [ ] Configure a stable release signing key before distributing an installable release APK.

## ServerHost 0.4.0 — Modern Control Center UI (2026-12-11)

- [x] Replaced the default Material dark palette with a branded dark navy / mint / electric-blue visual system.
- [x] Added five-section navigation: Host, Files, AI Lab, Events, Settings.
- [x] Rebuilt the host dashboard with service state, start/stop controls, editable HTTP port, Quick Tunnel state and public URL copy.
- [x] Added live five-second telemetry sampling and trend charts for app-process CPU time, system RAM use and app storage use.
- [x] Added device-wide network throughput, clearly labelled as device traffic rather than server-only traffic.
- [x] Added device details including Android/API version, app memory, system memory, storage, battery temperature when available, and device uptime.
- [x] Added a dedicated local AI Lab screen with on-device Qwen3 download and a local llama.cpp chat call. The assistant is explicitly read-only and cannot execute hosting actions.
- [x] Bumped Android app version to 0.4.0 (versionCode 5).
- [ ] Verify the complete Android CI build, tests, APK assembly and native library packaging for the new UI.
- [ ] Install 0.4.0-debug on the physical Android device and inspect layout, scrolling, touch targets, telemetry refresh and thermal/memory impact.
- [ ] Download/install the 484 MB model and verify a real local chat inference on the phone.
- [ ] Extend incident history with structured persistent records and AI diagnosis detail; current dashboard surfaces the real existing supervisor log events.
- [ ] Add server request/response counters and server-scoped network metrics only after the Ktor runtime exposes reliable counters.

**Measurement scope:** CPU is the ServerHost app process, RAM and storage are Android device/app storage values, and network throughput uses Android device-wide TrafficStats. These values are intentionally labelled; they are not presented as server-only metrics. The local AI chat requires the downloaded model and has not yet been runtime-verified on the physical phone.


## ServerHost 0.4.1 — AI context, UI and repeatable debug installs

- [x] Root cause: Debug uses the separate package `com.example.serverhost.debug`; Release uses `com.example.serverhost`. The debug package suffix is intentionally retained so both variants can coexist.
- [x] CI previously generated a fresh default debug signing identity on each ephemeral runner, which could make successive Debug APKs fail Android's signature check.
- [x] Added a dedicated stable Debug signing key restored from GitHub Actions cache and reused for subsequent builds. First installation after this change requires removing the old Debug app once because its previous ephemeral signing key cannot be recovered; user data stored inside that old app will be removed by uninstall.
- [x] Debug builds now use the stable debug signing identity. Release remains unsigned until a persistent release key is deliberately configured.
- [x] Qwen3 output is sanitized to remove `<think>` blocks and chat-template tokens.
- [x] AI chat receives a fresh local device telemetry snapshot and current host/tunnel state.
- [x] AI Lab visual hierarchy, model status panel, live host/tunnel indicators and conversation panel refined.
- [x] App version bumped to 0.4.1 / versionCode 6.
- [ ] CI build and tests for this change.
- [ ] Physical-device validation of AI answers and stable Debug update installation.
- [ ] Configure production signing only after confirming the intended shared NULLARCH/ServerHost keystore; do not overwrite an existing identity.
