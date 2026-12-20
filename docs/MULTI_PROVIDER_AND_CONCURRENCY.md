# Multi-Provider LLM Gateway & Concurrency Hardening

## Why Dialect Adapters Are Segregated

Although providers often market "OpenAI compatibility," real-world APIs diverge on:
- Auth headers (`x-goog-api-key` vs `Authorization: Bearer` vs `x-api-key`).
- Tool schema restrictions (Gemini rejects `$defs`, `$ref`, `additionalProperties`, `default`; OpenAI strict tools require `additionalProperties: false` and `strict: true`; Anthropic nests under `input_schema`).
- Parameter names (`max_output_tokens` on Gemini, `max_completion_tokens` on OpenAI reasoning models, `max_tokens` mandatory on Anthropic, `options.num_predict` on Ollama).
- Rate-limit headers & usage accounting (`usage_metadata` vs `usage` vs `message_start`/`message_delta`).

Every call is expressed once as a provider-neutral `CanonicalChatRequest` (`src/llm/protocol.py`) and translated inside its dedicated adapter under `src/llm/adapters/`.

## Classical Critical-Section Protections

- **SQLite Lost Updates / `SQLITE_BUSY`**: `PRAGMA journal_mode=WAL`, `PRAGMA busy_timeout=10000`, `AsyncWriteCoordinator` bounded mutex, and optimistic `row_version` columns.
- **Torn Config / Key Vault Files**: `fcntl.flock` on sibling `.lock` inode + temp file `0600` + `os.fsync` + POSIX atomic `os.replace` + directory `fsync`.
- **Local GPU VRAM Exhaustion**: `GPUInferenceGate` (`BoundedSemaphore(1)` + single worker thread) catches CUDA OOM, clears cache, halves batch size recursively down to `1`, and falls back cleanly to CPU.
- **I/O Stuffing**: Bounded `asyncio.Queue(maxsize=...)` crawlers, 16 KiB HTTP body cap, incremental streaming byte cap (`stream_download_bounded`), and SSE disconnect watchdog.
- **Cascading Failures**: Per-provider and per-domain `CircuitBreaker` (`CLOSED -> OPEN -> HALF_OPEN`).
