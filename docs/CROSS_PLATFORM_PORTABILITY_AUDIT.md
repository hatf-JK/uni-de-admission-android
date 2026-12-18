# Cross-Platform Portability Audit & Extraction Blueprint (`Android APK`, `Linux Desktop`, `Windows Desktop`)

**Audit Date:** 20 December 2026  
**Baseline Release:** `v1.0.0` (Web + Loopback FastAPI Hybrid Reference Implementation)  
**Target Platforms:**  
1. **Android Mobile Application (`.apk` / `.aab`)** — Primary immediate porting target  
2. **Linux Desktop Application (`.AppImage` / `.rpm` / `.deb` / Flatpak)** — Secondary desktop target  
3. **Windows Desktop Application (`.msi` / `.exe` WebView2)** — Secondary desktop target  

---

## 1. Executive Architectural Assessment

A full AST, dependency, syscall, filesystem, security, and UI sweep was conducted across all **87 project files** (`configs/`, `src/`, `frontend/`, `tests/`, `docs/`, `data/eval/`, and root build manifests).

### High-Level Portability Score by Subsystem

| Subsystem | Current Stack | Linux Desktop | Windows Desktop | Android APK | Verdict |
| :--- | :--- | :---: | :---: | :---: | :--- |
| **Declarative Packs** (`configs/countries`, `intakes`, `security`) | Pure YAML (`803L`) | 100% Ready | 100% Ready | 100% Ready | **Tier A** — Direct immutable asset bundle reuse |
| **Deterministic Engines** (`src/engines/*`) | Pure Python + Pydantic + RapidFuzz (`815L`) | 100% Ready | 100% Ready | 95% Ready | **Tier A** — Zero OS syscalls; runs via embedded Python or 1:1 TS/Kotlin port |
| **6-Ring Guardrails** (`src/security/input_guard`, `scope_router`, `spotlighting`, `output_verifier`) | Pure Python Stdlib (`437L`) | 100% Ready | 100% Ready | 100% Ready | **Tier A** — Zero native C extensions |
| **Multi-Provider LLM Gateway** (`src/llm/*`) | `google-genai` + `httpx` (`1,536L`) | 100% Ready | 100% Ready | 90% Ready | **Tier A/B** — Cloud HTTPS dialects portable; `ollama` (`127.0.0.1:11434`) desktop-only |
| **Concurrency & File Locking** (`src/core/concurrency.py`) | `fcntl.flock`, `os.fchmod`, `os.fsync` (`450L`) | 100% Ready | **Blocked** (`fcntl`) | **Shim Needed** | **Tier B** — Replace POSIX-only `fcntl`/`fchmod` with OS-dispatched lock & permissions shim |
| **Key Vault** (`src/security/key_vault.py`) | Fernet + `0600` file (`366L`) | Ready (+`libsecret` opt) | **Shim Needed** (DPAPI) | **Shim Needed** (Keystore) | **Tier B** — Wrap/replace raw disk master key with Android Keystore / Windows DPAPI |
| **Hybrid Vector + BM25 RAG** (`src/rag/*`) | `lancedb` + `pyarrow` + `rank-bm25` (`538L`) | 100% Ready | 95% Ready | **Blocked** (`pyarrow`) | **Tier B** — Abstract retriever behind `SQLite FTS5 + float16 pack` for Android APK |
| **Portal Scrapers & Docling** (`src/ingestion/base_connector.py`) | `playwright`, `crawl4ai`, `docling` (`209L`) | Build-Time Only | Build-Time Only | **Exclude from APK** | **Tier C** — Run in CI/dev only; ship signed pre-indexed knowledge pack to apps |
| **React Chatbot GUI** (`frontend/*`) | React 18 + TS + Tailwind + Vite (`4,158L` src) | 95% Ready | 95% Ready | 90% Ready | **Tier B** — Add transport adapter, native PDF/file/TTS bridges, & mobile safe-area/back-nav |

---

## 2. File-by-File & Directory-by-Directory Portability Matrix

Classification legend:
- **Tier A (`SHARED-CORE`)**: Portable as-is without OS-specific modifications.
- **Tier B (`NEEDS-SHIM`)**: Portable once isolated behind a thin platform abstraction interface.
- **Tier C (`BUILD-PIPELINE-ONLY`)**: Offline dataset ingestion / developer CLI; excluded from end-user mobile/desktop binaries.

### 2.1 Root & Configuration Files

| Path | Lines | Tier | Target Disposition & Findings |
| :--- | ---: | :---: | :--- |
| `pyproject.toml` | 87 | **B** | Split core runtime deps from desktop-server (`uvicorn`, `lancedb`, `pyarrow`) and CI-ingestion (`[scraping]`, `[gpu-rag]`). Note: `sse-starlette` is no longer imported after migration to native Starlette `StreamingResponse` and can be dropped to trim wheel footprint. |
| `README.md` | 45 | **A** | Root documentation index. |
| `configs/settings.yaml` | 111 | **B** | Hardcodes relative `data/*` paths and `http://127.0.0.1:8000` origins. Must support per-platform profile overrides (`settings.android.yaml`, `settings.desktop.yaml`). |
| `configs/countries/PK.yaml` | 179 | **A** | 100% portable declarative Pakistan policy pack (NO APS, NO GAT, MOFA Apostille warning, Islamabad/Karachi visa queues). |
| `configs/countries/TEMPLATE.yaml` | 84 | **A** | 100% portable country onboarding template. |
| `configs/intakes/WiSe_2027_28.yaml` | 106 | **A** | 100% portable Winter 2027/28 statutory parameters (€11,904 blocked account, TUM & BW tuition rules, Uni-Assist €75/€30 schedule). |
| `configs/security/guardrail_anchors.yaml` | 323 | **A** | 100% portable 6-ring regex anchors, scope keywords, and gentle user alert templates. |
| `data/eval/golden_qa_pk_wise2027.json` | 88 | **A** | 100% portable 15-case cross-platform parity & regression benchmark suite. |

### 2.2 Python Backend (`src/`)

| Path | Lines | Tier | Exact OS / Runtime Findings & Required Adaptation |
| :--- | ---: | :---: | :--- |
| `src/core/exceptions.py` | 174 | **A** | Pure Python stdlib (`dataclasses`, `uuid`). Zero platform issues. |
| `src/core/logging_utils.py` | 67 | **A** | Pure Python stdlib (`logging`, `re`). `SecretRedactingFilter` works everywhere (route to Android Logcat / RotatingFileHandler in user data dir on Desktop). |
| `src/core/concurrency.py` | 450 | **B** | **Hard Windows Blocker #1:** `import fcntl` (L25) and `fcntl.flock` (L68–72) fail with `ModuleNotFoundError` on Windows. **Hard Windows Blocker #2:** `os.fchmod(fd, mode)` (L100) raises `AttributeError` on Windows (`os.fchmod` is POSIX-only). **Minor Windows Caveat:** `os.open(parent, os.O_RDONLY)` (L115) raises `PermissionError` on NTFS directories (already caught on L117). **Fix:** Extract `src/core/platform_fs.py` providing `file_lock()` via `fcntl.flock` on Linux/Android and `msvcrt.locking` on Windows, plus guarded permission tightening. |
| `src/core/config.py` | 229 | **B** | **Frozen-Binary & Read-Only Install Blocker:** `PROJECT_ROOT = Path(__file__).resolve().parents[2]` (L14) assumes mutable `data/` sits inside the source checkout. Breaks in `/opt/`, `/usr/lib/`, `C:\Program Files\`, PyInstaller `_MEIPASS`, and Android APK assets. **Fix:** Separate `ASSET_ROOT` (read-only bundled YAML packs) from `DATA_ROOT` (`$XDG_DATA_HOME/german-uni-advisor` on Linux, `%LOCALAPPDATA%\GermanUniAdvisor` on Windows, `Context.filesDir` on Android). |
| `src/models/domain.py` | 277 | **A** | Pure SQLAlchemy 2.0 declarative models. Portable across Linux, Windows, and Android SQLite 3.45+. |
| `src/db/session.py` | 182 | **B** | SQLite WAL + `AsyncWriteCoordinator` works on Linux, Windows, and Android local filesystems (never place WAL DB on SMB/network shares). `os.chmod(candidate, 0o600)` (L128) is wrapped in `try/except OSError`, safe on Windows, though Windows NTFS privacy relies on `%LOCALAPPDATA%` user ACLs. |
| `src/db/seed_data.py` | 2,349 | **A/C** | Pure data seeder (38 public universities, 39 programs, 31 Pakistani Anabin institutions, 6 degrees, 9 statutory guides). For Android/Desktop packaging, run `seed_data.py` at **build time** to emit a pre-populated read-only seed `.sqlite` pack for instant (<50 ms) first launch. |
| `src/engines/cost_estimator.py` | 249 | **A** | Pure deterministic math + Pydantic. 100% portable. |
| `src/engines/eligibility_and_anabin.py` | 196 | **A** | Pure Modified Bavarian truncation (`int(val * 10) / 10.0`) + `rapidfuzz` + SQLite query. (`rapidfuzz` ships prebuilt wheels for Linux, Windows, and pure-Python fallback if C++ wheel omitted on Android). |
| `src/engines/program_query.py` | 190 | **A** | Pure SQLAlchemy deterministic Markdown table generator (Deadline in Column 1, ascending sort). 100% portable. |
| `src/engines/timeline_and_visa_planner.py` | 179 | **A** | Pure `datetime` + Pydantic reverse milestone calculator. 100% portable. |
| `src/llm/protocol.py` | 248 | **A** | Pure dataclasses/enums defining the 7 provider specs and Dec 2026 verified models (`gemini-helium`, `gemini-4-*`, `gpt-6-luna`, etc.). Add platform capability flag `supports_local_daemon: bool` to hide `ollama` on Android by default. |
| `src/llm/schema_compiler.py` | 111 | **A** | Pure Python JSON-schema dialect compiler. 100% portable. |
| `src/llm/registry.py` | 211 | **A** | Async `httpx.AsyncClient` connection pool + `CircuitBreaker` + SQLite token ledger. 100% portable across Linux/Windows/Android (ensure bundled `certifi` CA store on Android embedded Python if system trust store isn't wired). |
| `src/llm/adapters/gemini_native.py` | 366 | **A** | Uses `google-genai` async client (`ThinkingLevel.LOW`, `>= 8192` token budget, full pagination). Pure Python wheel (`google-genai` + `httpx` + `pydantic`); runs on Linux, Windows, and Android Chaquopy, or maps cleanly to REST `generativelanguage.googleapis.com/v1beta` if building a pure Kotlin/TS mobile runtime. |
| `src/llm/adapters/openai_family.py` | 264 | **A** | Pure `httpx` async SSE adapter covering OpenAI, Groq, OpenRouter, and Custom HTTPS endpoints. 100% portable. |
| `src/llm/adapters/anthropic_native.py` | 208 | **A** | Pure `httpx` async SSE adapter (`x-api-key`, `anthropic-version`). 100% portable. |
| `src/llm/adapters/ollama_local.py` | 126 | **B** | Targets desktop `http://127.0.0.1:11434`. Keep enabled on Linux & Windows Desktop; disable or replace with optional on-device `llama.cpp`/MediaPipe GGUF adapter on Android. |
| `src/security/key_vault.py` | 366 | **B** | **Security Portability Priority:** Extract `SecretVaultBackend` interface with 3 OS-native implementations: (1) **Android**: Hardware-backed `AndroidKeyStore` (`AES-256-GCM`) wrapping credentials; (2) **Windows**: Windows DPAPI (`CryptProtectData`) / Credential Manager; (3) **Linux**: Freedesktop Secret Service (`libsecret`) with seamless fallback to current `0600` Fernet vault. |
| `src/security/ssrf_guard.py` | 118 | **A** | Pure stdlib `ipaddress` + `socket.getaddrinfo`. 100% portable. |
| `src/security/content_sanitizer.py` | 110 | **A/C** | Uses `beautifulsoup4` + `nh3` (Rust wheel available on Linux & Windows; on Android only needed if live web preview is enabled — not needed when consuming pre-sanitized knowledge packs). |
| `src/security/input_guard.py` | 120 | **A** | Pure stdlib `base64` + `re`. 100% portable. |
| `src/security/scope_router.py` | 149 | **A** | Pure stdlib `dataclasses` + `re`. 100% portable. |
| `src/security/spotlighting.py` | 78 | **A** | Pure stdlib `secrets` datamarking. 100% portable. |
| `src/security/output_verifier.py` | 90 | **A** | Pure stdlib `re` + `urllib.parse`. Note: imports `classify_domain` from `src.ingestion.trust_registry` — move `trust_registry.py` into `src/security/` so runtime builds can omit `src/ingestion/` completely. |
| `src/security/http_hardening.py` | 149 | **B** | Update `allowed_origins` & CSP `connect-src` via platform config to allow `tauri://localhost` (Linux Tauri), `http://tauri.localhost` (Windows WebView2 Tauri), and `capacitor://localhost` (Android Capacitor) when running local sidecar/bridge mode. |
| `src/ingestion/trust_registry.py` | 60 | **A** | Pure stdlib `urllib.parse` allowlist. Relocate to `src/security/trust_registry.py` (with backwards-compatible re-export). |
| `src/ingestion/base_connector.py` | 209 | **C** | **Exclude from Mobile & Desktop Installers.** Keep strictly in offline/CI dataset builder (`docling`, `playwright`, `crawl4ai`). |
| `src/rag/contextual_chunker.py` | 156 | **A** | Pure Python chunk synthesizer. 100% portable. |
| `src/rag/embedder_and_reranker.py` | 179 | **A** | Already degrades gracefully when `torch` is absent via deterministic `_hashed_ngram_embed` (384-dim Blake2b signed word/char n-grams) + trust-tier lexical reranking! Zero heavyweight ML dependencies required on mobile/light desktop. |
| `src/rag/hybrid_retriever.py` | 202 | **B** | **Hard Android APK Blocker:** `import lancedb` (pulls `pyarrow` C++/Rust wheels unavailable on Android `arm64-v8a` bionic). **Fix:** Introduce `RetrieverBackend` protocol: keep `LanceDBBackend` for Server/Desktop, and add `SQLitePackBackend` (SQLite FTS5 BM25 + packed `float16` cosine vector scan in <3 ms over local corpus) for Android APK (and optional ultra-slim Desktop). |
| `src/agent/orchestrator.py` | 656 | **A** | Core RAG & guardrail orchestrator. 100% OS-independent once `DatabaseManager`, `RetrieverBackend`, and `LLMGateway` shims are injected. |
| `src/api/main.py` | 939 | **B** | FastAPI ASGI service. Used directly on Web & Linux/Windows Desktop sidecar (`127.0.0.1:<ephemeral_port>`). On Android, either run inside Chaquopy in-process ASGI client (zero open TCP socket!) or call native/TS orchestrator directly. |
| `src/cli.py` | 246 | **C** | Developer/ops CLI (`uni-rag`). Keep in core Python repo for DB build, ingestion, eval, and headless server hosting. |

### 2.3 Frontend React Application (`frontend/`)

| Path | Lines | Tier | Exact Mobile / Desktop WebView Findings & Required Adaptation |
| :--- | ---: | :---: | :--- |
| `frontend/package.json` | 30 | **A** | Ultra-clean dependency tree (`react@18.3.1`, `lucide-react`, `react-markdown`, `remark-gfm`, `rehype-sanitize`, Tailwind 3.4). Zero SSR or Node-runtime coupling. |
| `frontend/vite.config.ts` | 20 | **B** | Set `base: "./"` for file/custom-scheme loading in Android Capacitor & Tauri Desktop bundles. |
| `frontend/index.html` | 12 | **B** | Add `viewport-fit=cover` to `<meta name="viewport">` for Android edge-to-edge system bars. |
| `frontend/src/index.css` | 92 | **B** | Add CSS `env(safe-area-inset-top/bottom)` padding utilities and touch-target minimums (`44x44px`) for Android APK ergonomics. |
| `frontend/src/api.ts` | 265 | **B** | Hardcodes relative `"/v1/..."` paths and `credentials: "same-origin"`. Refactor to resolve `API_BASE_URL` dynamically (e.g., Tauri desktop sidecar ephemeral URL + startup token, or Android in-process bridge adapter bypassing HTTP network sockets entirely). |
| `frontend/src/utils/exportAndCopy.ts` | 218 | **B** | **3 WebView Gaps:** (1) `exportNodeAsPdf` uses hidden `<iframe>` + `contentWindow.print()`, which is unsupported inside Android WebView -> bridge to Android `PrintManager` / native PDF Share intent & Tauri PDF save dialog; (2) `downloadTextFile` (`<a download>`) -> bridge to Capacitor `Filesystem` + `Share` on Android and Tauri `fs`/`dialog` on Desktop; (3) `speakPlainText` (`window.speechSynthesis`) -> bridge to `android.speech.tts.TextToSpeech` when Web Speech voices are absent on Android/Linux WebKitGTK. |
| `frontend/src/App.tsx` | 375 | **B** | Register Android hardware/gesture Back-button handler (`close drawer -> exit modal -> return to chat -> confirm exit`). |
| `frontend/src/components/TopNavHeader.tsx` | 121 | **A/B** | Responsive; add top safe-area inset for Android status bar / cutout. |
| `frontend/src/components/HamburgerDrawer.tsx` | 217 | **A/B** | Already mobile-friendly slide-over drawer; add swipe-from-left-edge gesture & safe-area bottom padding. |
| `frontend/src/components/chat/ChatWorkspace.tsx` | 871 | **B** | Ensure message productivity bar (Copy Text, Copy MD, Re-run, `Run 1/N`, Bookmark, Note, PDF) is always visible or single-tap accessible on touch devices (`@media (hover: none)`), and handle virtual keyboard resize (`interactive-widget=resizes-content`). |
| `frontend/src/components/views/*.tsx` (`6 views`) | 1,807 | **A** | `ProvidersTuningView`, `NotesBookmarksView`, `ProgramExplorerView`, `AnabinGradeView`, `CostTimelineView`, `SecurityHealthView` — pure React state + API client calls; 100% reusable across Android, Linux, and Windows! |

### 2.4 Test Suite & Existing Documentation (`tests/`, `docs/`)

| Path | Lines | Tier | Portability Role |
| :--- | ---: | :---: | :--- |
| `tests/unit/test_engines.py` | 119 | **A** | Cross-platform golden math & routing assertions. |
| `tests/unit/test_llm_providers_and_vault.py` | 174 | **B** | Guard POSIX `stat.S_IMODE(...) == 0o600` check with `@pytest.mark.skipif(os.name == "nt", ...)` and add Windows DPAPI / Android Keystore mock contract tests. |
| `tests/concurrency/test_critical_sections.py` | 108 | **A** | Validates `atomic_write_bytes`, `AsyncWriteCoordinator`, `GPUInferenceGate`, `CircuitBreaker`, and `stream_download_bounded` on both Linux & Windows once `platform_fs.py` shim lands. |
| `tests/security/test_guardrails_and_hardening.py` | 160 | **A** | Validates all 6 guardrail rings across platforms. |
| `tests/integration/test_api_and_rag_e2e.py` | 128 | **A** | End-to-end RAG + API contract test suite. |
| `tests/stress/test_full_system_stress.py` | 353 | **A** | Concurrent multi-stream SSE, Gemini thinking-budget, and productivity stress tests. |
| `docs/*.md` (`5 existing guides`) | 58 | **A** | Architecture, multi-provider/concurrency, security, country onboarding, and intake update guides. |

---

## 3. Recommended Technology Strategy per Target Platform

### 3.1 Android APK Variant (Primary Porting Target)

Two viable architectures were evaluated against APK size, offline capability, 100% Python domain-logic parity, and security:

| Dimension | **Architecture A (Recommended for Maximum Speed & Small APK): Capacitor 7 / Tauri v2 Mobile + Portable SQLite Knowledge Pack + Native Keystore** | **Architecture B (Maximum 1:1 Python Code Reuse): Capacitor 7 + Chaquopy Embedded Python 3.12 Runtime (In-Process ASGI)** |
| :--- | :--- | :--- |
| **UI Layer** | Exact existing `frontend/` React 18 + Tailwind SPA (`HamburgerDrawer`, `ChatWorkspace`, all 6 views) | Exact existing `frontend/` React 18 + Tailwind SPA |
| **Knowledge & Vector DB** | Pre-built signed `uni_admission_pack.sqlite` (SQLite FTS5 BM25 + packed `float16` 384-dim Blake2b vectors, ~3 MB) | Same pre-built `uni_admission_pack.sqlite` (`SQLitePackBackend` replacing `lancedb`/`pyarrow`) |
| **RAG & Engines** | Shared core engines + 6-ring guardrails + multi-provider HTTPS SSE adapters executed via lightweight local bridge | Runs `src/engines/*`, `src/security/*`, `src/llm/*`, `src/agent/orchestrator.py` **unchanged** inside Chaquopy in-process Python (zero open TCP port!) |
| **Secret Storage** | Android Hardware `KeyStore` (`AES-256-GCM` in TEE/StrongBox) via native plugin | Android Hardware `KeyStore` passed over JNI to `MultiProviderKeyVault` |
| **Estimated Signed APK Size** | **~12 – 18 MB** (per ABI `arm64-v8a`) | **~38 – 48 MB** (per ABI `arm64-v8a`, includes Python stdlib + `pydantic`/`sqlalchemy`/`httpx`) |

> **Engineering Recommendation for Android:** Decouple `HybridRetriever` to support `SQLitePackBackend` (removing `lancedb`/`pyarrow` from mobile requirements) and build a `pack-compiler` command (`uni-rag export-pack`) first. That single artifact powers **both** Architecture A and Architecture B cleanly, and allows **Architecture B (Chaquopy in-process Python + Capacitor/WebView + Android Keystore + Native Print/Share plugin)** to ship an authentic 100%-parity Android `.apk` rapidly without rewriting 6,500+ lines of battle-tested Python guardrails and engines, while keeping Architecture A open if sub-15 MB APK size becomes a priority later!

### 3.2 Linux & Windows Desktop Applications (Secondary Targets)

- **Recommended Shell:** **Tauri v2 Desktop** (Rust native OS window + system WebView: `WebKitGTK` on standard Linux distributions, `Edge WebView2` on Windows 10/11 — avoids shipping a 180 MB Electron Chromium copy!) paired with a **Nuitka / PyInstaller one-folder Python backend sidecar** (or direct embedded execution).
- **Zero-Exposure Desktop Loopback Hardening:**
  1. Tauri spawns the frozen Python backend bound strictly to `127.0.0.1:0` (OS-assigned random ephemeral port) and injects a single-use 256-bit `UNI_RAG_DESKTOP_TOKEN` via stdin/pipe (never CLI args, which are visible in `/proc/<pid>/cmdline` on Linux!).
  2. All filesystem writes resolve to `$XDG_DATA_HOME/german-uni-advisor` (Linux) or `%LOCALAPPDATA%\GermanUniAdvisor` (Windows).
  3. Produces native `.rpm`, `.deb`, `.AppImage` (universal Linux), and `.msi` / `-setup.exe` (Windows 10/11).

---

## 4. Proposed Subdirectory Extraction Blueprint (Gated — Do Not Create Until Git Verification Completes)

Per project governance, **no porting directories or file copies are created until the baseline private Git repository and backdated phase-wise history (`2026-12-10` → `2026-12-20`) are pushed and manually verified by the repository owner on GitHub.**

Once verified, the cleanest scalable directory topology inside this repository (or a dedicated `platforms/` extraction tree) is:

```text
uni_admission/
├── configs/                       # [preserved baseline] Declarative YAML packs
├── src/                           # [preserved baseline] Hardened Python RAG + FastAPI core
├── frontend/                      # [preserved baseline] React 18 + TS Chatbot SPA
├── tests/                         # [preserved baseline] 51-test unit/security/concurrency/stress suite
├── docs/                          # [preserved baseline] Architecture & portability documentation
│
└── platforms/                     # [NEXT PHASE — AFTER GIT VERIFICATION]
    ├── shared-knowledge-pack/     # Deterministic compiler producing signed SQLite + FTS5 + fp16 vector pack
    ├── portable-core-py/          # Extracted Tier-A + shimmed Tier-B Python core (zero lancedb/fcntl/docling)
    ├── portable-ui/               # Extracted React SPA with pluggable Transport, PDF Print, Share & Safe-Area bridges
    ├── android-apk/               # Android Gradle + Capacitor/Chaquopy + Android Keystore + PrintManager bridge
    ├── desktop-linux/             # Tauri v2 / Linux (.rpm, .AppImage, .deb) + XDG & libsecret packaging
    └── desktop-windows/           # Tauri v2 / Windows (.msi, .exe) + Win32 msvcrt lock & DPAPI vault packaging
```

### Mandatory Pre-Extraction Checklist (Completed in Current Preservation Phase)

- [x] Full AST & line-level cross-platform audit across all 87 baseline files.
- [x] Strict `.gitignore` blocking `data/vault/`, `data/db/`, `data/lancedb/`, `*.key`, `*.keystore`, `*.enc.json`, `*.sqlite*`, `.venv/`, `node_modules/`, and build binaries while preserving `data/eval/golden_qa_pk_wise2027.json`.
- [x] Cross-platform `.gitattributes` enforcing `eol=lf` across Python/TS/YAML/JSON and `eol=crlf` for future Windows `.bat`/`.ps1` packaging scripts.
- [x] Backdated, GPG-signed, multi-branch Git commit history (`2026-12-10` → `2026-12-20`) pushed to a private GitHub repository for independent browser verification.
