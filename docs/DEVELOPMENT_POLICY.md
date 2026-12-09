# Rumi Development Policy

**Status:** Permanent project requirement
**Goal:** Free-First, Offline-First Android assistant

This policy applies to application code, dependencies, models, build automation, and future feature proposals. Preserve the existing Sherpa-ONNX wake-word path and verify Android builds after each project change.

## Free-only rules

1. Do not use paid APIs, subscriptions, hosted AI services, or paid AI features.
2. Do not add Google, OpenAI, or any other paid-service API key.
3. Prefer Android's built-in `SpeechRecognizer` and `TextToSpeech`, together with free offline tools.
4. Implement and improve the free offline intent system before considering any local AI model.
5. Before considering a local model, assess the Vivo Y29 5G's RAM, available storage, battery use, and latency.
6. Before adding a model or library, verify its license, redistribution terms, download size, and whether downloading it costs money.
7. If a feature cannot be delivered for free, defer it and investigate a genuinely free alternative.
8. The project baseline must remain free of paid services, subscriptions, and API keys. Do not add these without explicit owner permission; this is not permission to add them now.
9. Keep GitHub Actions usage within its free allowance. Prefer necessary builds, cache stable dependencies where appropriate, and avoid redundant scheduled workflows.
10. For each development step, document what is free and any practical limits, including network dependence, device support, language/model availability, storage, battery, or usage quotas.

## Design guidance

- Keep wake-word detection on-device and isolated from later assistant features.
- Treat Android speech recognition as provider-dependent: language support, offline availability, accuracy, and network use vary by device and installed recognition service.
- Use Android TTS without a paid voice service. Voice quality and language coverage depend on installed voice data.
- Keep the initial assistant brain deterministic and on-device. Do not imply that a phrase router is generative AI.
- Require clear confirmation before future actions that change device state or expose private information.
- For notifications, calls, accessibility, and messaging, request only the Android permission that the selected feature needs, explain the user-visible behavior, and keep sensitive content private by default.
- Local model proposals must include a license review, download size, runtime/resource estimate for Vivo Y29 5G, and a no-model fallback.

## Change review checklist

Before a new dependency, model, or external service is added, record:

- its license and redistribution requirements;
- whether use and downloads are free, including any quota or account limits;
- whether it sends data off-device or needs an API key;
- expected download/storage, memory, battery, and network costs;
- its effect on GitHub Actions free usage;
- an offline or built-in Android alternative.

Reject any proposal that violates the free-only rules. Do not put secrets in source code, repository history, APK assets, or GitHub workflow files.

## Current limitations and cost status

- **Wake-word detection:** Sherpa-ONNX runs on-device using bundled model assets. No per-use fee; model license and asset origin remain relevant when updating model files.
- **Speech recognition:** Android `SpeechRecognizer` is free to call, but the installed recognition provider may need internet or may lack Bengali, English, Hindi, or language-switching support. Rumi does not guarantee fully offline transcription on every phone.
- **Speech output:** Android `TextToSpeech` has no Rumi API charge; installed voices determine language coverage and quality.
- **Offline intent system:** Runs locally with no API key, paid service, or usage charge. It is intentionally limited and is not a generative model.
- **GitHub Actions:** Builds use the repository's available free allowance; usage can be limited by account and repository settings.
