# Pocket Live 0.80 APK signing

Version code 94, minimum API 24, target API 36. Android 16 is the [Google Play target requirement for phone updates](https://developer.android.com/google/play/requirements/target-sdk). A target declaration alone does not establish platform compatibility. Test edge-to-edge layouts, notification and microphone permission flows, background starts, accessibility overlays and 16 KB devices on API 36 before distribution. The output here is a sideloadable APK. Play submission, app bundle production, policy review and uploading are separate work.

## Prepare

Work from a clean, trusted checkout of live/ using Linux, JDK 17 and the [normal build dependencies](README.md#rebuild-and-verify). Set ANDROID_HOME to the SDK. Prefer platform 36. Platforms 35 and 34 can compile the existing sources if 36 is missing. Build Tools 35.0.0 are the default. Set ANDROID_BUILD_TOOLS to the full build-tools directory to use a different compatible installation.

Run the debug build first to populate checksum-checked dependency caches. Run the JVM tests and verify the app before injecting any signing secrets.

    bash build.sh
    bash offline/check.sh
    python3 offline/verify.py

## Sign

Use a separate protected signing environment. Inject the following through the secret manager of the signing job. Do not enable shell tracing, save passwords in the checkout, or reuse a historical debug key. Restrict the identity and trusted certificate pin to authorized releases.

| Variable | Purpose |
| --- | --- |
| POCKET_RELEASE_KEYSTORE | Absolute path to a private signing keystore outside the repository |
| POCKET_RELEASE_ALIAS | Explicit signing entry name |
| POCKET_RELEASE_STORE_PASS | Keystore password |
| POCKET_RELEASE_KEY_PASS | Optional private key password, defaults to store password |
| POCKET_RELEASE_CERT_SHA256 | Trusted certificate SHA-256 digest, hexadecimal with optional colons |

Use a digest from the independently approved signing record. Never derive the expected identity from the APK being checked. Set BOARD_SPEECH to 0 or leave it unset. This profile accepts the standard source assets, license notices, generated check clip and checksum-pinned public Vosk speech archive only.

    bash build.sh release

Only collect build/PocketLive-release.apk and its .sha256 file after a successful exit. The build directory is replaced on the next build. PocketHarness.apk remains the development output. The pipeline checks the APK before signing and verifies the signature, certificate digest and packaging after signing. It does not create release keys. A signing error or certificate mismatch must fail the job.

## Recheck independently

With only the trusted certificate digest and SDK environment configured, in a matching clean checkout run

    python3 offline/verify.py build/PocketLive-release.apk --release
    (cd build && sha256sum -c PocketLive-release.apk.sha256)

The verifier checks the package, version, minimum and target SDK, signing identity, debug flags, backup policy, cleartext flag, harness exclusions, selected assets, ZIP alignment and native ELF load segments. A checksum detects accidental changes. The verified certificate establishes the signing identity.
