# GitHub Actions Release Guide — German Uni Advisor (Android)

This repository includes a complete, modular GitHub Actions CI/CD suite covering **all four practical ways** to build and distribute a release of `com.aistudio.germanuniadvisor.pkwise` without committing any keystores or secrets.

---

## Configuration Architecture

| File | Purpose |
| :--- | :--- |
| [`.github/release-config.toml`](../.github/release-config.toml) | Single source of truth for toolchain versions, artifact paths, signing secrets, and zero-telemetry policy. |
| [`.github/dependabot.yml`](../.github/dependabot.yml) | Weekly grouped updates for Gradle dependencies and GitHub Actions. |
| [`.github/labeler.yml`](../.github/labeler.yml) | Automatic PR labeling by subsystem (`ui`, `rag-and-data`, `engines`, `llm-gateway`, `security`, `ci`, `docs`). |
| [`.github/release-drafter.yml`](../.github/release-drafter.yml) | Automatic categorized release notes and SemVer resolution. |
| [`.github/actionlint.yaml`](../.github/actionlint.yaml) | Linter config for workflow self-checks. |
| [`.github/actions/setup-android-gradle/action.yml`](../.github/actions/setup-android-gradle/action.yml) | Composite action: Temurin JDK 21, Android SDK API 36, Gradle cache, `gradlew` check, and secure base64 keystore decoding into `$RUNNER_TEMP`. |
| [`.github/actions/sign-verify-apk/action.yml`](../.github/actions/sign-verify-apk/action.yml) | Composite action: `zipalign`, optional ephemeral QA signing, `apksigner verify --print-certs`, and `SHA256SUMS.txt`. |

---

## Four Practical Release Build Paths

| Path | Artifact | Secrets Needed? | Best For |
| :--- | :--- | :--- | :--- |
| **1. Signed Release APK** | `german-uni-advisor-<ver>-signed.apk` | Yes (4 secrets) | Direct GitHub Releases sideloading with upgrade continuity (v1/v2/v3/v4 signing). |
| **2. Signed Play App Bundle (AAB)** | `german-uni-advisor-<ver>.aab` | Yes (4 secrets) | Google Play Console upload with Play App Signing. |
| **3. Unsigned Release APK** | `german-uni-advisor-<ver>-unsigned.apk` | **No** | External/offline signing, HSMs, F-Droid reproducible builds, or quick verification. |
| **4. Ephemeral QA-Signed APK** | `german-uni-advisor-<ver>-ephemeral-qa.apk` | **No** | Immediate sideload/QA testing on a real phone using a throwaway build-time key (not for in-place upgrades). |

---

## Workflows

1. **`.github/workflows/ci.yml`** — Runs on push/PR to `main`, `develop`, `feature/**`, `release/**`, `hotfix/**` (and reusable via `workflow_call`). Validates TOML/YAML/JSON, checks byte-for-byte knowledge pack parity, enforces zero telemetry & minimal manifest permissions, runs `lintDebug`, and builds `assembleDebug`.
2. **`.github/workflows/release-build.yml`** — Manual `workflow_dispatch` (or `workflow_call`) with inputs:
   - `build_mode`: `all` | `signed-apk` | `signed-aab` | `unsigned-apk` | `ephemeral-signed-apk`
   - `enable_r8`: Toggle R8 minification and resource shrinking (`-PminifyRelease=...`)
   - `version_name` / `version_code`: Optional CI version overrides
3. **`.github/workflows/release-on-tag.yml`** — Automatically triggers on `git push origin v1.0.0` (matches `v*.*.*`). Runs CI gate first, computes `versionName` and deterministic `versionCode` (`MAJOR*10000 + MINOR*100 + PATCH`), builds all available artifacts, generates `SHA256SUMS.txt`, marks `-alpha`/`-beta`/`-rc` tags as prereleases, and publishes the GitHub Release.
4. **`.github/workflows/verify-release-setup.yml`** — Safe manual diagnostic that confirms all 4 signing secrets exist and prints **only** the public certificate owner/validity/SHA-256 fingerprint.
5. **`.github/workflows/workflow-lint.yml`** — Validates all TOML/YAML configs and runs `actionlint` on `.github/workflows/`.
6. **`.github/workflows/pr-labeler.yml`** — Applies path-based labels to pull requests.

---

## One-Time Release Signing Setup

1. **Generate a PKCS12 release keystore locally** (store securely outside the repo, back up offline):
   ```bash
   keytool -genkeypair -v \
     -storetype PKCS12 \
     -keystore german-uni-advisor-release.p12 \
     -alias german-uni-advisor \
     -keyalg RSA \
     -keysize 4096 \
     -validity 9125
   ```

2. **Encode the keystore to Base64** (single line, no line wraps):
   ```bash
   base64 -w 0 german-uni-advisor-release.p12 > keystore.base64.txt
   ```

3. **Add these 4 Repository Secrets** in GitHub → *Settings → Secrets and variables → Actions*:
   - `ANDROID_KEYSTORE_BASE64` — Contents of `keystore.base64.txt`
   - `ANDROID_KEYSTORE_PASSWORD` — Keystore password
   - `ANDROID_KEY_ALIAS` — `german-uni-advisor`
   - `ANDROID_KEY_PASSWORD` — Key password (same as keystore password for PKCS12)

4. **Delete `keystore.base64.txt`** from disk and run the **Verify Release Signing Setup** workflow once to confirm the certificate fingerprint.

---

## Local Verification Commands

```bash
# Unsigned release APK
./gradlew :app:assembleRelease

# With R8 minification & resource shrinking
./gradlew :app:assembleRelease -PminifyRelease=true

# Sign an unsigned APK locally
zipalign -f -p 4 app/build/outputs/apk/release/app-release-unsigned.apk aligned.apk
apksigner sign --ks /path/to/release.p12 --ks-key-alias german-uni-advisor --out german-uni-advisor-signed.apk aligned.apk
apksigner verify --print-certs german-uni-advisor-signed.apk

# Verify downloaded GitHub Release artifacts
sha256sum -c SHA256SUMS.txt
```
