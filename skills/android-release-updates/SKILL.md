---
name: android-release-updates
description: >
  Build ANY Android app into an installable APK and ship self-updating releases
  with ONE unified signing key: in-app OTA updates install on top of the app
  (user data preserved) and download update-only delta patches. Trigger when the
  user asks to build/ship an Android app, add an update system, or release
  updates. Keywords: build android app, apk, release, update system, OTA,
  delta update, signing key, بناء تطبيق أندرويد, apk, التحديثات, تحديث فوق
  التطبيق, توقيع موحّد. R8 shrinking ONLY when the user explicitly asks for it.
---

# Android Build + Unified-Signature Self-Updates

## Definition of done
1. A signed, sideloadable release APK.
2. EVERY release signed with ONE keystore → updates install ON TOP of the
   first install (same signature + higher versionCode) and keep user data.
3. After the first install, devices download **updates only**: a compact delta
   patch applied over the installed APK (full APK kept as fallback).
4. Releases are automated in CI and every asset ships checksums.
5. R8 is **opt-in**: only when the user asks; then gate releases on an
   emulator smoke test.

## Hard rules
- **One keystore, forever.** Create it ONCE (alias `upload`), use it for every
  build (CI + local), and on every CI run compare the APK signer cert digest
  with the keystore cert digest — reject the release on mismatch. Never rotate
  the key after the first release (updates would stop installing).
- **Version source** `version.properties` (`VERSION_CODE`, `VERSION_NAME`).
  Every release MUST raise VERSION_CODE. The app compares it against the
  latest release to detect updates.
- **Release assets** on GitHub Releases:
  `App-vX.Y.Z.apk` (full), `update-from-vA.B.C-to-vX.Y.Z.patch` (delta built
  from the PREVIOUS release's APK — not a local rebuild), `update.json`
  (manifest read by the app), `checksums.txt` (sha256 + sizes).
- **In-app updater contract:**
  - Auto-check on app start (dismissible dialog) + a manual "Updates" screen.
  - Offer the delta patch ONLY when `patch.baseSha256` == SHA-256 of the
    currently installed APK file; else download the full APK.
  - Verify every download by SHA-256, and verify the downloaded APK's signing
    cert equals the installed app's cert BEFORE installing.
  - Install over the app via a `PackageInstaller` session (MODE_FULL_INSTALL,
    `setAppPackageName`). The status PendingIntent **MUST use FLAG_MUTABLE** —
    the system delivers status + the confirmation dialog through the send()
    fill-in intent and FLAG_IMMUTABLE silently drops it (the install dialog
    never appears → "the update does not install"). Do NOT close a committed
    session. Fallback: `ACTION_VIEW` + MIME `application/vnd.android.package-archive`
    + FileProvider + a `<queries>` intent entry.
- **Delta patch format** (tiny, dependency-free; generator and app MUST match):
  header: magic `"ABKDIFF1"`(8) + u64 new_size + 32B sha256(new) + u32 op_count;
  payload: zlib stream of ops — `INSERT 0x00,u32 len,bytes` |
  `COPY 0x01,u64 old_off,u32 len`. After applying, verify sha256; on any
  mismatch fall back to the full APK.
- **CI skeleton** (write the YAML yourself): build (JDK 21 + accept Android
  SDK licenses) → verify signature + version → fetch previous release APK →
  generate delta + update.json + checksums → [smoke test if R8] → publish
  GitHub Release → commit a `releases/snapshot/` copy of assets to the branch.
  Use `gh` for run status/annotations; run `run:` scripts with `set +e` in
  error-reporting blocks (Actions uses `bash -e`).

## update.json schema (stable — do not redesign)
```json
{ "schema": 1, "versionCode": 2, "versionName": "1.0.1", "tag": "v1.0.1",
  "apk":   { "name": "...", "url": "...", "sha256": "...", "size": 123 },
  "patch": { "name": "...", "url": "...", "sha256": "...", "size": 45,
             "baseSha256": "...", "fromVersionName": "1.0.0", "fromVersionCode": 1 } }
```

## R8 — ONLY on explicit user request
When (and only when) the user asks for size optimization:
- `isMinifyEnabled = true` + `isShrinkResources = true`.
- Keep rules: the whole update package, ViewModel constructors
  (`<init>(...)` for `ViewModel`/`AndroidViewModel`), manifest entry points
  (FileProvider, receivers), and `-keepattributes SourceFile,LineNumberTable`.
- **Mandatory smoke gate before publishing:** emulator run that (1) installs
  the previous release APK, (2) `adb install -r` the new APK ON TOP of it —
  this proves the update path and signature — (3) launches the app and fails
  the release on any FATAL exception or dead process.

## Known pitfalls (hard-won — do not rediscover)
- PackageInstaller callback = `FLAG_MUTABLE`. The #1 cause of "in-app update
  does not install".
- In `build.gradle.kts`, bare `java` resolves to the Gradle toolchain
  extension — write `import java.util.Properties` for `java.util.Properties()`.
- Sign with **v1+v2+v3**: some file-manager installers reject v2-only APKs as
  "package invalid" (حزمة غير صالحة).
- "Package invalid" at install = truncated download or the wrong file (a
  `.patch` is not installable) → always publish checksums + expected sizes.
- If the environment has no Android SDK/network to Google repos, build through
  GitHub Actions on the repo and read results via `gh` (annotations survive
  even when log storage is unreachable).

## Interaction rules
- Never regenerate or rotate the keystore after the first release.
- Keep the pipeline out of the user's way: show results (sizes, hashes, test
  outcomes), not the machinery. Only expose R8 when asked.
