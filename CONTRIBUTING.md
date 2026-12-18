# Contributing to Layla Open

Thanks for your interest! Contributions are welcome under the Apache-2.0 license.

## Ground rules

- **Clean-room only.** Do not copy code, assets, branding, prompts, or character content from the proprietary Layla app or any other project unless it is compatible with Apache-2.0 and properly attributed.
- **Keep it local.** Features must work fully on-device; do not add telemetry, accounts, or cloud dependency.
- **Respect model licenses.** Do not bundle model weights in the repository or APK.

## Development setup

1. Install JDK 17, Android SDK 35, NDK `27.0.12077973`, and CMake `3.22.1`.
2. Download the Sherpa-ONNX static-link AAR into `app/libs/`:
   ```bash
   mkdir -p app/libs
   curl -fL "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-static-link-onnxruntime-2.0.4.aar" \
     -o app/libs/sherpa-onnx-static-link-onnxruntime-2.0.4.aar
   ```
3. Use Gradle 8.10.2 (the CI workflow does this automatically via `gradle/actions/setup-gradle@v4`).
4. Build and test:
   ```bash
   gradle assembleRelease testReleaseUnitTest
   ```

The first native build fetches llama.cpp and stable-diffusion.cpp via CMake and compiles for `arm64-v8a`, which takes a while.

## Pull requests

- Keep changes focused and consistent with the existing package structure (`data`, `domain`, `ui`).
- Add JVM unit tests for pure Kotlin logic (card codec, macros, prompt building, ranking, tokenization, audio helpers).
- Make sure `gradle assembleRelease testReleaseUnitTest` passes; CI runs this on every push and publishes a GitHub Release from `main`.
- Describe user-visible changes and any new model URLs (with license and size) in the PR.

## Reporting issues

Please include your device model, Android version, RAM, the model you were using, and steps to reproduce. Never paste private chat content you want to keep confidential.
