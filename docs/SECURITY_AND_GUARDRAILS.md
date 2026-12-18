# 6-Ring Security & Gentle Guardrail Architecture

1. **Network & HTTP Surface (`src/security/http_hardening.py`)**: Binds `127.0.0.1:8000` only, disables public Swagger/OpenAPI routes, enforces CSP + `X-Frame-Options: DENY` + `nosniff`, sliding-window RPM rate limits, 16 KiB request body caps, same-origin checks, and ephemeral `X-Session-CSRF` tokens.
2. **Ingress SSRF & Ingestion Sanitizer (`ssrf_guard.py`, `content_sanitizer.py`)**: HTTPS-only verified domains, pre-flight DNS blocking of private/loopback/metadata IPs, hidden CSS/script/comment removal, Unicode NFKC + Tag/BiDi stripping, and pre-index indirect prompt-injection quarantine.
3. **Input Guard (`input_guard.py`)**: Blocks direct prompt overrides, jailbreaks, XML role-tag spoofing, Unicode tag smuggling, and Base64-encoded injections — returning calm, non-breaking UI alert cards.
4. **Scope & Multi-Turn Drift Router (`scope_router.py`)**: Elegantly redirects out-of-scope prompts (coding, recipes, sports, politics) and adjacent countries with clickable Winter 2027 starter prompts while preserving valid short follow-ups.
5. **Spotlighting (`spotlighting.py`)**: Wraps untrusted chunks inside randomized per-request XML nonces (`<retrieved_evidence_{nonce}>`) so retrieved content cannot hijack system directives.
6. **Output Verifier & Key Vault (`output_verifier.py`, `key_vault.py`, `logging_utils.py`)**: Strips hallucinated/unallowlisted URLs, enforces Pakistan factual invariants (NO APS, NO valid MOFA Apostille), redacts API keys across logs/streams, and encrypts saved keys with Fernet (`0600`) or RAM-only mode.
