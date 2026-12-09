# Rumi — Personal Voice Assistant

Rumi is an Android voice-assistant prototype. Wake-word detection uses the existing Sherpa-ONNX model; that path is kept separate from speech recognition and the assistant-brain interface.

## Current prototype

- Offline wake-word detection for “Rumi” through Sherpa-ONNX.
- Android `SpeechRecognizer` with Bengali, English, Hindi/Hinglish selection and Android 14+ automatic language switching when supported by the phone's recognition service.
- An offline command-brain interface is included as an extension point. `OfflineAssistantBrain` is the no-key baseline; it is not a generative AI model.
- GitHub Actions builds a debug APK and publishes it as the `Rumi-APK` artifact.

Speech recognition is provided by the Android recognition service selected on the phone. Language availability and accuracy depend on that service and its installed language models; auto-switch may be ignored or fail if models are missing. The standard Android recognizer may use internet access, mobile data, or provider services. The wake-word model itself remains on-device.

## Build

The GitHub Actions workflow installs Gradle 8.13, Java 17, Android SDK platform 36, downloads the wake-word model, then runs `gradle assembleDebug`. Download the APK from the latest successful workflow's `Rumi-APK` artifact.

## AI brain and feature roadmap

`AssistantBrain` is the boundary between recognized speech and assistant behavior. A future local model or remote provider can implement the same interface. No paid service or API key is included. Ask before adding a hosted model, since it may require an API key, network access, and usage charges.

Suggested implementation order:

1. Intent and action registry with confirmations for actions that change device state.
2. Reminders and alarms using local storage, notification channels, exact-alarm permission only when necessary, reboot recovery, and user-visible scheduling.
3. Caller announcement with explicit call-state and contact permissions, a quiet-hours switch, and a setting to avoid reading sensitive data aloud.
4. WhatsApp notification reading through Android Notification Listener access, granted by the user in Settings; read aloud only when enabled.
5. YouTube search/playback by opening the official YouTube app or web links. Direct YouTube Data API access would require an API key and quota; request approval before adding it.

No future feature is enabled by this prototype yet.

## Permanent development policy: Free-Only, Offline-First

Rumi must remain free to use and free to develop. This is a permanent project requirement:

1. Do not add paid APIs, subscriptions, hosted AI services, or paid AI features.
2. Do not add Google, OpenAI, or any other paid-service API keys.
3. Prefer Android's built-in speech recognition and text-to-speech, plus free offline tools.
4. Build the free offline intent system before considering a local AI model.
5. Evaluate Vivo Y29 5G RAM, storage, and battery use before considering any local model.
6. Check a model or library's license and download cost before proposing or adding it.
7. If a feature cannot be provided for free, defer it and look for a genuinely free alternative.
8. Never add a paid service, subscription, or API key without the owner's explicit permission; the project baseline remains paid-service-free.
9. Keep GitHub Actions usage within its free allowance and avoid unnecessary workflows/builds.
10. Document each development step's cost status and practical limits.

The product goal is a **Free-First, Offline-First Android assistant**. Android speech recognition may depend on the recognizer installed on the phone and may use network access; offline recognition and available languages are not guaranteed. Android TTS is free to use, while voice and language quality depend on installed voice data. The offline intent router runs on-device and has no API key or usage charge. See [docs/DEVELOPMENT_POLICY.md](docs/DEVELOPMENT_POLICY.md) for the durable policy and review checklist.
