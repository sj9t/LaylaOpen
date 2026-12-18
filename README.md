# Layla Open

Layla Open is an independent, clean-room, open-source Android app for **private, on-device character chat**. It runs a local GGUF language model with llama.cpp, imports/export TavernAI V2 character cards, remembers you across conversations, talks with you using on-device speech recognition and Android text-to-speech, and can draw images from `/imagine` prompts with Stable Diffusion 1.5 — all fully offline once the optional models are downloaded.

Everything is original code written for this project. Layla Open contains no code, assets, branding, prompts, or characters from the proprietary Layla app. **Layla Open is not affiliated with, sponsored by, or endorsed by Layla Network.**

## Features

- **Character cards** — import and export TavernAI `chara_card_v2` JSON and PNG cards (with embedded `chara` metadata). Three original sample characters are bundled on first launch; you can also create, edit, and delete your own.
- **Local LLM chat** — llama.cpp (`b13435`) compiled with arm64-v8a NEON/KleidiAI CPU kernels and dynamic GGML backends. Uses the GGUF model's own chat template for Qwen2.5 / Llama 3.2 Instruct models. Streaming replies, stop, regenerate, edit, and delete.
- **Personas** — tell characters who you are via a default persona (`{{user}}`, description, avatar).
- **Macros** — `{{char}}`, `{{user}}`, `{{time}}`, `{{date}}`, `{{weekday}}`, `{{newline}}`, `{{trim}}`, `{{random:a,b,c}}`, `{{uuid}}`, and comment blocks `{{// ...}}`.
- **Long-term memory** — after a configurable number of messages the chat model writes short memory notes; relevant notes are recalled using BGE-small-en-v1.5 ONNX embeddings (with a keyword fallback), shown in chat's memory panel, and can be edited/deleted/cleared.
- **Speech** — speech-to-text with Sherpa-ONNX Whisper `tiny.en`, and text-to-speech with your device's Android TTS engine (tap the speaker icon or enable auto-speak).
- **Image generation** — `/imagine <description>` (or the image button) runs Stable Diffusion 1.5 GGUF via stable-diffusion.cpp with progress and cancel support. Optional per-character style prefix; results are saved in app storage and shown inline.
- **Fully local & transparent** — models are downloaded straight from Hugging Face / GitHub releases into the app's private files directory, with resumable downloads. Nothing is uploaded anywhere; there is no analytics, account, or telemetry.

## Requirements

- Android 8.0+ (API 28+) on an **arm64-v8a** device.
- A language model is required to chat; memory embeddings, speech recognition, and image generation are optional.
- 4 GB+ RAM is recommended for the 0.5B model; 8 GB+ for image generation. See [MODELS.md](MODELS.md).

## Building

The project is built with Gradle (no wrapper is committed; GitHub Actions provisions Gradle 8.10.2), JDK 17, Android SDK 35, NDK `27.0.12077973`, and CMake `3.22.1`.

```bash
# 1. Download the Sherpa-ONNX static-link AAR used for Whisper STT
mkdir -p app/libs
curl -fL "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-static-link-onnxruntime-2.0.4.aar" \
  -o app/libs/sherpa-onnx-static-link-onnxruntime-2.0.4.aar

# 2. Build the release APK and run JVM unit tests
gradle assembleRelease testReleaseUnitTest
```

Native dependencies are fetched at configure time via CMake `FetchContent`:

- [llama.cpp](https://github.com/ggml-org/llama.cpp) tag `b13435`
- [stable-diffusion.cpp](https://github.com/leejet/stable-diffusion.cpp) commit `4aaf34b9868d73d60405e241e1f448428e38f941` (with its `ggml` submodule)

The release APK is signed with the debug keystore so it can be sideloaded for testing; replace the signing config with your own key for production distribution.

## Project layout

```
app/                          Android app module (Compose Material 3 UI, Room, DataStore, repos)
  src/main/cpp/               JNI bridge + FetchContent for llama.cpp
  src/main/java/com/laylaopen/
    data/ai/                  LlamaEngine, EmbeddingEngine, Sherpa STT, AudioRecorder, TTS
    data/local/               Room entities, DAOs, database
    data/repository/          Characters, sessions, memories, models, settings, image store
    domain/model/             Card schema, catalog, prompt/chat models
    domain/util/              Card codec, macros, prompt builder, tokenizer, memory ranker
    ui/                       Compose screens (Characters, Chat, Models, Settings, Personas, Edit)
sdengine/                     Library module wrapping stable-diffusion.cpp behind a small C API
```

## Models and licensing

Model files are **not** bundled in this repository or APK; the app downloads them on demand and the user is responsible for complying with each model's license (for example, Llama 3.2 uses the Llama 3.2 Community License and Stable Diffusion 1.5 uses CreativeML OpenRAIL-M). See [MODELS.md](MODELS.md) for URLs, sizes, and licenses, and [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) for bundled open-source components.

## License

Layla Open is released under the [Apache License 2.0](LICENSE).
