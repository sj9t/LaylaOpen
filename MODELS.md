# Model catalog

Layla Open never bundles model weights. The **Models** tab downloads them directly from their public publishers into the app's private storage (`/data/user/0/com.laylaopen/files/models/`). Downloads are resumable via HTTP Range requests. You are responsible for following each model's license.

## Language models (GGUF, llama.cpp)

| Model | Size (approx.) | License | Download URL |
| --- | --- | --- | --- |
| Qwen2.5 0.5B Instruct Q4_K_M | 398 MB | Apache-2.0 | https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf |
| Llama 3.2 1B Instruct Q4_K_M | 808 MB | Llama 3.2 Community License | https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf |
| Qwen2.5 1.5B Instruct Q4_K_M | 986 MB | Apache-2.0 | https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf |

You can also import your own local GGUF file from the Models tab.

## Memory embeddings (ONNX)

| Model | Size (approx.) | License | Download URL |
| --- | --- | --- | --- |
| BGE small en v1.5 (quantized ONNX) | 34 MB | MIT | https://huggingface.co/Xenova/bge-small-en-v1.5/resolve/main/onnx/model_quantized.onnx |
| Vocabulary (`vocab.txt`) | ~232 KB | MIT | https://huggingface.co/Xenova/bge-small-en-v1.5/resolve/main/vocab.txt |

Without this model, long-term memories are still stored and recalled using keyword overlap.

## Speech recognition (Sherpa-ONNX)

| Model | Size (approx.) | License | Download URL |
| --- | --- | --- | --- |
| Whisper tiny.en (tar.bz2) | 118 MB | MIT (model weights: MIT from OpenAI Whisper) | https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.en.tar.bz2 |

The archive is extracted into `models/stt/sherpa-onnx-whisper-tiny.en/` and uses the int8 encoder/decoder files with `tiny.en-tokens.txt`.

## Image generation (GGUF, stable-diffusion.cpp)

| Model | Size (approx.) | License | Download URL |
| --- | --- | --- | --- |
| Stable Diffusion 1.5 GGUF Q4_0 | 1.75 GB | CreativeML OpenRAIL-M | https://huggingface.co/gpustack/stable-diffusion-v1-5-GGUF/resolve/main/stable-diffusion-v1-5-Q4_0.gguf |

Image generation runs on the CPU and can take several minutes per 512×512 image on a phone; 8 GB+ RAM and arm64 devices are recommended.
