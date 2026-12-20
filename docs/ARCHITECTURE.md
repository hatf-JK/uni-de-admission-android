# System Architecture

## Modular Overview

1. **Core Infrastructure (`src/core/`)**: Typed zero-swallow exception hierarchy (`UniRagError`), redacted logging filter, YAML config/policy loader, and classical concurrency primitives (`AsyncWriteCoordinator`, `atomic_write_bytes`, `GPUInferenceGate`, `CircuitBreaker`, `SlidingWindowRateLimiter`, `stream_download_bounded`).
2. **Domain Persistence (`src/models/`, `src/db/`)**: Async SQLAlchemy 2.0 ORM backed by SQLite WAL (`0600` file mode, `busy_timeout=10000`, foreign keys enforced). Swappable to PostgreSQL via `DATABASE_URL`.
3. **Deterministic Advisory Engines (`src/engines/`)**: Pure read-only calculators preventing LLM arithmetic hallucinations (`cost_estimator.py`, `eligibility_and_anabin.py`, `timeline_and_visa_planner.py`).
4. **Segregated Multi-Provider LLM Gateway (`src/llm/`, `src/security/key_vault.py`)**: Canonical neutral IR dispatching to `GeminiNativeAdapter` (primary), `OpenAIFamilyAdapter` (OpenAI / Groq / OpenRouter / Custom), `AnthropicNativeAdapter`, and `OllamaLocalAdapter`.
5. **6-Ring Security & Guardrail Stack (`src/security/`)**: `ssrf_guard`, `content_sanitizer`, `input_guard`, `scope_router`, `spotlighting`, `output_verifier`, and `http_hardening`.
6. **Hardened Ingestion (`src/ingestion/`)**: 4-tier source authority gate, bounded producer/consumer crawler queue, atomic checkpoints, and optional `Crawl4AI` + `IBM Docling` PDF statute parsing.
7. **Hybrid RAG & Orchestrator (`src/rag/`, `src/agent/`)**: Contextualized chunks stored in serverless **LanceDB** + **BM25 (`rank_bm25`)** merged via RRF (`hybrid_alpha` tunable live) and reranked via `BAAI/bge-reranker-v2-m3` (with zero-download offline fallback).
8. **Single-Origin API, CLI & Chatbot GUI (`src/api/`, `src/cli.py`, `frontend/`)**: Loopback FastAPI (`127.0.0.1:8000`) serving REST/SSE endpoints and the compiled React 18 + TypeScript + Tailwind SPA with top-left Hamburger Menu (`☰`).
