# Android APK Porting & Build Blueprint (100% IDE-Agnostic & Google AI Studio Ready)

This directory is a **complete, standalone, deep-copied, privacy-sanitized reflection** of the German Public University Admissions Hybrid RAG application (`Winter 2027/28 — Pakistan First, Globally Scalable`), pre-configured for building an **Android `.apk` / `.aab`** in **Google AI Studio**, CLI Gradle/Capacitor/Tauri Mobile, Android Studio, VS Code, or any standard toolchain without IDE lock-in.

---

## 1. Zero-PII & Zero-Telemetry Security Guarantee

- **No Secrets or Personal Metadata:** Contains zero API keys, zero `.git` commit identities, zero workstation/hardware fingerprints, and zero runtime SQLite/vault files.
- **Strict Zero Telemetry:** `configs/settings.yaml` and `configs/platform_profile.yaml` enforce `telemetry_enabled: false`, `analytics_enabled: false`, and `crash_reporting_enabled: false`. Do **not** add Firebase Analytics, Crashlytics, AdMob, Sentry, or third-party tracking SDKs.
- **Minimal Android Manifest Surface:**
  - Request **only** `<uses-permission android:name="android.permission.INTERNET" />` (required solely for user-initiated HTTPS calls to their chosen LLM provider such as Google Gemini).
  - Set `android:allowBackup="false"`, `android:fullBackupContent="false"`, and `android:usesCleartextTraffic="false"` so encrypted user API keys never leak to cloud backups or plaintext HTTP.

---

## 2. Included Portable Assets Ready for Google AI Studio & Any Build Tool

1. **Pre-Compiled Zero-Dependency Knowledge Pack (`data/pack/portable_knowledge_pack_wise2027_pk.json`)**:
   - Generated deterministically by `scripts/export_portable_knowledge_pack.py`.
   - Bundles all **38 German public universities** (including all 9 TU9), **39 WiSe 2027/28 programs & intake offerings** across all 5 application channels (`DIRECT_PORTAL`, `UNI_ASSIST_FULL`, `UNI_ASSIST_VPD`, `HYBRID_CHOICE`, `EXTERNAL_GATEWAY`), **31 Pakistani Anabin institutions**, **6 Pakistani qualification routes**, **9 statutory guides**, **79 contextualized RAG chunks**, **PK country rules** (`configs/countries/PK.yaml`), **WiSe 2027/28 statutory parameters** (`configs/intakes/WiSe_2027_28.yaml`), and **6-ring guardrail anchors** (`configs/security/guardrail_anchors.yaml`).
   - Can be bundled directly into Android `assets/` and queried either via TypeScript/Kotlin in-app hybrid search or via `src/rag/portable_pack_retriever.py` (`PortableSQLitePackRetriever` using stdlib SQLite FTS5 + 384-dim Blake2b vectors — **zero `lancedb`/`pyarrow` required!**).
2. **Mobile-Ready React 18 + TypeScript + Tailwind SPA (`frontend/`)**:
   - Configured with `base: "./"` (`frontend/vite.config.ts`) and `viewport-fit=cover` (`frontend/index.html`).
   - Exposes `window.__UNI_RAG_HOST_BRIDGE__` (`frontend/src/platform/runtimeBridge.ts`) so an Android WebView/Capacitor/Tauri shell can hook native `PrintManager` PDF export, Android Share Sheet (`Intent.ACTION_SEND`), and `android.speech.tts.TextToSpeech` with zero React code rewrites.
3. **Complete Reference Backend, Deterministic Calculators & 51-Test Suite (`src/`, `tests/`, `data/eval/`)**:
   - `src/engines/*`: Exact reference implementations for EUR/PKR + Uni-Assist `75 + 30*(n-1)` fee math, Anabin fuzzy matching + Modified Bavarian CGPA truncation (`int(val * 10) / 10.0`), Islamabad vs. Karachi visa reverse timelines, and sorted deadline-first program tables.
   - `src/llm/adapters/*`: Exact segregated multi-provider dialect logic (`GeminiNativeAdapter` primary with `gemini-helium` / `gemini-4-*` thinking-budget handling, plus OpenAI, Groq, OpenRouter, and Anthropic).
   - `src/security/*`: Full 6-ring prompt-injection, scope-routing, datamarking spotlighting, and citation/Pakistan-invariant output verification (`NO APS`, `NO HEC GAT`, `German Hague Article 12 Apostille warning`).

---

## 3. Two Standard IDE-Independent Android APK Build Paths

### Path A — Google AI Studio / WebView + Portable Pack (Ultra-Slim ~15 MB APK, Zero Native Python Wheels)
1. Bundle `frontend/` + `data/pack/portable_knowledge_pack_wise2027_pk.json` inside a standard Capacitor (`npx cap add android`) or native Android `WebView` Gradle project.
2. Port or invoke the 4 small deterministic pure functions (`src/engines/*`) and 6-ring guardrails (`configs/security/guardrail_anchors.yaml`) directly against `portable_knowledge_pack_wise2027_pk.json`, calling the user's configured LLM API key (`Gemini` primary via `generativelanguage.googleapis.com/v1beta`, or OpenAI/Groq/OpenRouter/Anthropic) over HTTPS TLS 1.3.
3. Store manual API keys exclusively in **Android Hardware Keystore** (`AES/GCM/NoPadding` via `KeyGenParameterSpec` / `Jetpack Security` or RAM-only session state).
4. Build via standard CLI from any terminal or IDE:
   ```bash
   npm --prefix frontend install && npm --prefix frontend run build
   # Inside standard Gradle wrapper:
   ./gradlew assembleRelease
   ```

### Path B — Embedded Python Runtime via Chaquopy + In-Process ASGI (~42 MB APK, 100% Direct Python Reuse)
1. Include `src/core`, `src/models`, `src/db`, `src/engines`, `src/llm`, `src/security`, `src/rag/portable_pack_retriever.py`, and `src/agent/orchestrator.py` inside a standard Gradle + Chaquopy (`com.chaquo.python`) module (excluding desktop/CI-only `lancedb`, `pyarrow`, `playwright`, `crawl4ai`, `docling`, and `torch`).
2. Set `UNI_RAG_DATA_DIR` to Android `context.filesDir.absolutePath` and pass Android Keystore-wrapped credentials to `MultiProviderKeyVault`.
3. Attach `window.__UNI_RAG_HOST_BRIDGE__` in WebView to bridge PDF export (`PrintManager`), file share (`FileProvider` + `ACTION_SEND`), and hardware Back-button drawer dismissal.
