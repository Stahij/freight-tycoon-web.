# ServerHost AI Supervisor

## Architecture

ServerHost uses a local-first, hybrid supervisor. Deterministic rules remain the safety and availability baseline. A real on-device language model is the primary generative diagnostician; an optional cloud endpoint is used only when the local model is absent or inference fails.

### Runtime flow

1. Device telemetry and deterministic health rules run every 15 seconds while the foreground host service is active.
2. Only new state-transition findings start generative analysis; routine samples do not invoke the model.
3. The local Qwen3-0.6B Q4_K_M model is loaded on demand through a pinned llama.cpp ARM64 JNI engine.
4. Inference uses CPU only, a 2,048-token context, up to four threads and a maximum of 220 generated tokens.
5. The model receives a minimized incident summary and numeric host telemetry. It does not receive game files, Telegram credentials, API keys, request bodies or raw log history.
6. The model can explain, estimate confidence and suggest a safe next check. It cannot call tools, execute commands, edit files or change host configuration.
7. The model is unloaded after each incident analysis to return memory to the Android host.
8. If local inference is unavailable or fails, the operator-configured cloud endpoint may be used as an explicit fallback. Cloud analysis remains disabled by default.

## Local model

- Model: Qwen3 0.6B GGUF, Q4_K_M quantization (approximately 484 MB).
- Model weights are downloaded by the operator from Hugging Face into app-private filesDir/models; they are not embedded in the APK.
- The download uses HTTPS, a temporary .part file, a size ceiling and GGUF magic validation before promotion.
- Runtime: llama.cpp pinned to commit d3178706c44cca43ac5f4c37b60715f9aa254938, built for Android arm64-v8a with the NDK.
- CPU-only first pass: no GPU/DSP offload; runtime performance and thermal behavior must be measured on the physical phone.
- Model inference is on-demand, not every telemetry cycle.

## Safety and privacy

- Deterministic local rules remain authoritative for threshold detection.
- Model output is diagnostic text only; no generated action is executed.
- Local model input contains finding code/severity/summary and numeric RAM, storage, CPU, server and tunnel state.
- Cloud analysis is a fallback, opt-in and protected by Android Keystore credentials. It receives a minimized incident report only.
- If model loading, generation or the native library fails, ServerHost continues deterministic monitoring.

## Release and validation boundary

The Android workflow builds debug and release variants and verifies that the ARM64 APKs contain the Quick Tunnel JNI bridge, llama.cpp JNI engine and C++ runtime. The release APK is unsigned until a stable release signing key is configured. CI success proves packaging/compilation, not real inference speed, quality, memory pressure or thermal stability. Those require installation and a physical-device test.
