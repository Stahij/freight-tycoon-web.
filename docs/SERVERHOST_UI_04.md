# ServerHost 0.4.0 — Control Center

## Visual direction
- Deep navy foundation (#080D16), elevated panels (#111B2A), mint status accent (#53E0C1), electric blue telemetry accent (#63A9FF), amber warnings.
- Mobile-first Compose UI, rounded control surfaces, high-contrast status hierarchy and restrained gradients.
- Five primary destinations: Host, Files, AI Lab, Events, Settings.

## Implemented in this iteration
- Live host state and service controls backed by ServerHostService.
- HTTP port selection persisted through the existing ServerHost preferences.
- Cloudflare Quick Tunnel state, public URL display/copy and start/stop actions.
- Five-second charts for process CPU time, system RAM use and app storage use.
- Device-wide network throughput from Android TrafficStats.
- Android/device/app memory/storage/uptime and battery temperature where exposed by Android.
- Dedicated local AI Lab chat invoking the existing llama.cpp native inference engine and Qwen3 0.6B GGUF model.
- Existing Web Root file manager, event log and Telegram/model/cloud settings retained.

## Important measurement boundaries
- CPU is process CPU time for ServerHost, not total device CPU.
- RAM and storage are Android device/app storage measurements.
- TrafficStats is device-wide network traffic, not HTTP-server-only traffic.
- AI chat is local and read-only; it cannot start/stop services, modify files or execute commands.
- The model must be downloaded separately. Real inference on the target phone remains a required acceptance test.

## Next engineering work
1. Verify build and physical-device UI.
2. Add structured persistent incidents and expose local AI diagnoses as separate incident detail.
3. Add server-scoped request/response counters and throughput from the Ktor server core.
4. Add service diagnostics, safe operational actions, and exportable support bundles.
5. Validate local inference performance, memory pressure, battery and thermal behavior on the target Android device.
