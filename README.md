# Skydive for Android

An open-source, voice-controlled Android device automation agent inspired by **OpenAI GPT Skydive**.  
Speak naturally over any app, watch Skydive see your screen, draw live pointer cues, operate controls safely via `AccessibilityService`, and pause for confirmation before irreversible actions.

## Key Features

- **Voice-to-Action Cockpit & Floating Bubble** — Draggable overlay pill that works across any app. Single-tap to speak or steer mid-task; **double-tap** for instant Emergency Stop.
- **ACT Mode & GUIDE Mode**
  - **Act Mode**: Dispatches real taps, double-taps, long-presses, swipes, scrolls, text input, global keys (`BACK`, `HOME`, `RECENTS`, `NOTIFICATIONS`), and fuzzy app launches.
  - **Guide Mode**: Never taps anything — draws glowing yellow circles and callout tooltips directly on screen to teach you where to tap.
- **Hybrid Screen Perception**
  - Compact indexed **Accessibility UI Tree** (`UiTreeExtractor`)
  - Live **Vision Screenshots** via zero-prompt `AccessibilityService.takeScreenshot()` on Android 11+ (with optional `MediaProjection` fallback for Android 8–10 or continuous frames)
  - Selectable modes: `Hybrid`, `UI Tree Only`, or `Vision Screenshot Only`
- **Pluggable AI Backends**
  - **OpenAI** (default, e.g. `gpt-4o-mini` / `gpt-4o`)
  - **Google Gemini** (`gemini-2.5-flash` multimodal JSON mode)
  - **Custom OpenAI-Compatible Endpoint** (NVIDIA Nemotron / NemoClaw / OpenShell, Ollama, vLLM, LM Studio)
- **Guardian-Style Safety Guard**
  - Pauses before sensitive actions (**Send / Publish**, **Delete / Uninstall**, **Pay / Purchase**, **Phone Calls**, **Security / Credentials**)
  - Responds to **voice confirmation** (`"Yes"` / `"Cancel"`) or floating overlay buttons
  - Hard-blocks automatic typing into password/PIN/OTP fields and user-configured protected apps (password managers, wallets)
  - **Touch-to-Takeover**: pauses automatically when you manually tap the screen
  - **Prompt-Injection Defense**: treats on-screen content as untrusted data
- **Encrypted Key Storage** — API keys stored locally via `EncryptedSharedPreferences` (Android Keystore AES-256).

## Architecture

```text
app/src/main/java/com/skydive/android/
├── agent/          # AgentAction, SkydiveAgentEngine, SafetyGuard, ActionParser, SystemPromptBuilder
├── llm/            # LlmClient, OpenAiCompatibleClient, GeminiClient, LlmFactory
├── accessibility/  # SkydiveAccessibilityService, UiTreeExtractor, AppLauncher
├── capture/        # ScreenCaptureManager (API 30+ Accessibility screenshot + MediaProjection)
├── voice/          # VoiceInputManager (SpeechRecognizer), VoiceOutputManager (TextToSpeech)
├── overlay/        # OverlayController (floating pill + safety card), SkydivePointerView (canvas)
├── service/        # SkydiveForegroundService
├── data/           # SkydiveSettings, SettingsRepository, ActivityLogRepository
└── ui/             # Jetpack Compose Material 3 theme & Cockpit / Setup / Log / Settings screens
```

## Permissions Setup (On Device)

1. **Microphone** — Voice commands, confirmations, and mid-task steering.
2. **Accessibility Service** — Enable *Skydive Voice Control* in Android Settings → Accessibility.
3. **Display Over Other Apps** — Required for the floating pill, tap ripples, guide circles, and safety confirmation card.
4. **Screen Capture (Optional)** — Android 11+ captures screenshots through Accessibility automatically; MediaProjection is optional for Android 8–10.
5. **Notifications (Android 13+)** — Persistent foreground control bar with Speak & Stop buttons.

## Build & Run

Requirements: JDK 17+, Android SDK 35, Gradle 8.8+.

```bash
gradle testDebugUnitTest assembleDebug
```

Install the debug APK onto a connected Android device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Safety Disclaimer

Skydive can interact with apps on your device on your behalf. Keep **Confirm Sensitive** (or **Always Confirm**) enabled, add banking/password apps to **Protected App Packages**, and always review sensitive actions before approving.
