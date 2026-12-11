# ServerHost AI Supervisor

## Product decision

ServerHost uses a hybrid supervisor. Deterministic local monitoring is always active while the hosting foreground service is running. A generative model is an optional analysis layer; it is not the source of truth for safety and does not need to run on every telemetry sample.

## Current implementation

- Samples app/process memory, system RAM, internal storage and process CPU time every 15 seconds.
- Checks low-memory, low-storage, high app-memory, sustained high CPU and stopped-server conditions.
- Emits only state transitions to the ServerHost log bus, avoiding repeated alert spam.
- Publishes a compact status string for the dashboard.
- Continues operating without network access or a configured AI model.
- Does not collect file contents, user content, network payloads, location or installed-app inventory.
- Does not execute shell commands or modify project files.

## Model integration contract

The next model adapter should implement an incident-analysis interface and receive only a minimized incident bundle: finding codes and severity, a short window of numeric resource samples, relevant redacted ServerHost log lines, and service/tunnel state.

The adapter must never receive bot tokens, webhook secrets, API keys, cookies, uploaded project files or player/customer payloads.

Execution policy:
1. Local rules sample continuously.
2. The model is called only for a new critical incident, a repeated unresolved incident, or an operator request.
3. The model returns a diagnosis, confidence, evidence references and a suggested action.
4. A separate policy engine validates the suggestion.
5. Automatic actions are limited to explicitly enabled reversible operations such as restarting a ServerHost-managed process. File deletion, configuration changes, package installation, database migrations and arbitrary command execution require operator confirmation.

## Model options

- Local model: best privacy and offline behavior, but memory footprint, thermal load and Android background limits must be measured before enabling it. Do not run inference every 15 seconds.
- Remote OpenAI-compatible endpoint: easier to update and more capable, but requires network access, a user-configured endpoint and securely stored credentials. Send only redacted incident summaries.
- Hybrid: local rules always; local model for short explanations when available; remote model only for complex incidents when explicitly enabled.

No provider or API key is enabled by default. Provider selection and secure credential storage are intentionally separate from the always-on monitoring core.

## Android lifecycle

The supervisor is owned by ServerHostService and runs only while the user-started hosting service is active. It is cancelled on clean shutdown and service destruction. Android may still terminate background processes under system pressure; the foreground-service notification and recovery policy remain necessary.
