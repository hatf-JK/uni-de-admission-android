# German Uni Advisor — Winter 2027/28 (Android Native)

Native **Android Kotlin + Jetpack Compose (Material 3)** rewrite of the German Public University Admissions Hybrid RAG advisor (`hatf-JK/DE_uni_admission_android`), tailored initially for **Pakistan** (`PK`) and architected for multi-country and future-intake expansion.

## Features Preserved

- **Hybrid RAG Chat Advisor (`ChatWorkspaceScreen`)**
  - On-device **384-dim signed hashing vector + Okapi BM25 + Reciprocal Rank Fusion (RRF)** retrieval over the bundled portable knowledge pack (`app/src/main/assets/portable_knowledge_pack_wise2027_pk.json`: 38 universities, 39 programs, 31 Anabin institutions, 79 contextual chunks).
  - Live **SSE streaming** for configured cloud/HTTPS LLM providers, with **Offline Verified Digest** fallback when no API key is configured.
  - Full message productivity bar: Copy Plain Text, Copy Markdown, Edit & Re-send prompt, Re-run with `Run 1/N` switcher, Bookmark, Save as Note modal, Share Markdown, A4 PDF export via native `PrintManager`, Read Aloud via Android `TextToSpeech`, and Thumbs Up/Down feedback.
  - Dynamic live header pill showing the active provider and exact model ID (`provider • model`).

- **Exact Deterministic Engines (`com.example.engines`)**
  - **Cost Estimator**: Uni-Assist tiered fees (`€75 + €30 × (n−1)`), Baden-Württemberg `€1,500/sem`, Bavaria BayHIG upper-band (including TUM WiSe 2027/28 hike), IBCC/HEC/MOFA PKR attestation estimates, `€11,904` blocked account + setup + SWIFT buffer, and configurable EUR→PKR rate.
  - **Anabin & Modified Bavarian Formula**: Fuzzy lookup for `H+`/`H+/-`/`H-` Pakistani institutions and exact 1-decimal truncated Bavarian CGPA conversion.
  - **Reverse Visa Timeline Planner**: Region-aware mission routing (Islamabad Embassy vs. Karachi Consulate) with queue lead-time advisories.
  - **Program Explorer**: Filterable directory across degree level, teaching language, application channel (Direct Portal, Uni-Assist Full, Hybrid VPD, DoSV, Dual Parallel), and `€0` tuition-only toggle, sorted earliest deadline first.

- **Bookmarks & Notes (`NotesBookmarksScreen`)**
  - SQLite WAL-backed offline dossier with search, inline note creation, tags, source-chat navigation, Markdown sharing, and XSS-safe A4 PDF export.

- **Multi-Provider BYO-Key Gateway & RAG Tuning (`ProvidersTuningScreen`)**
  - Segregated native HTTPS adapters for **Gemini** (primary native REST SSE with thinking-token headroom and live `/v1beta/models` discovery), **OpenAI**, **Groq**, **OpenRouter**, **Anthropic**, and **Custom OpenAI-Compatible HTTPS**.
  - Default model: `gemini-helium` (with live deprecation warnings).
  - API keys encrypted via **Android Hardware Keystore (AES-256-GCM)** with optional **RAM-only** session storage.
  - Generation and RAG fine-tuning sliders (Temperature, Top-P, Max Output Tokens, Top-K, Rerank Top-N, Hybrid Alpha, Abstention Floor, EUR→PKR rate, and token caps).

- **6-Ring Security & Guardrails (`SecurityHealthScreen`)**
  - `InputGuard`, `ContentSanitizer`, `ScopeRouter`, `SsrfGuard`, `Spotlighting`, `OutputVerifier` (including the Pakistan `NO-APS` invariant and phishing link stripping), and `SecretRedactor`.
  - Built-in **Live 7-Check Security Self-Test** runnable directly on-device.

## Privacy & Platform Hardening

- **Zero Telemetry**: No Firebase Analytics, Crashlytics, Ads, or Sentry SDKs.
- **Minimal Permissions**: Declares only `android.permission.INTERNET`.
- **Android Hardening**: `allowBackup="false"`, `fullBackupContent="false"`, and `usesCleartextTraffic="false"`.
- **Intentionally Omitted Desktop Features**: Local Ollama daemon (`enable_local_ollama_daemon: false`) and desktop Python/Chaquopy runtime are omitted per `configs/platform_profile.yaml`.

## Project Structure

- `app/src/main/java/com/example/` — Kotlin/Compose UI, ViewModel, deterministic engines, Hybrid RAG retriever, multi-provider LLM gateway, Keystore vault, 6-ring guardrails, and SQLite WAL database.
- `app/src/main/assets/portable_knowledge_pack_wise2027_pk.json` — Bundled verified WiSe 2027/28 PK knowledge pack.
- `configs/`, `data/`, `docs/`, `PORTING_GUIDE.md` — Preserved reference documentation, eval suites, and source YAML configs.

## Building & Running

Open in Android Studio (or run `./gradlew :app:assembleDebug`). To enable live LLM streaming, open **Menu → API Keys & RAG Tuning** inside the app and enter your own API key for Gemini, OpenAI, Groq, OpenRouter, Anthropic, or a custom HTTPS OpenAI-compatible endpoint.
