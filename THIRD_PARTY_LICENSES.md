# Third-party components

Layla Open is original code licensed under Apache-2.0. It links against or uses the following open-source components at build/runtime. Their licenses apply to those components.

| Component | Version / revision | License | Project |
| --- | --- | --- | --- |
| llama.cpp (llama, ggml, common) | `b13435` | MIT | https://github.com/ggml-org/llama.cpp |
| stable-diffusion.cpp | `4aaf34b9868d73d60405e241e1f448428e38f941` (with ggml submodule) | MIT | https://github.com/leejet/stable-diffusion.cpp |
| Sherpa-ONNX Android (static link w/ ONNX Runtime) | `v2.0.4` (`sherpa-onnx-static-link-onnxruntime-2.0.4.aar`) | Apache-2.0 | https://github.com/k2-fsa/sherpa-onnx |
| ONNX Runtime Android | `1.20.0` | MIT | https://github.com/microsoft/onnxruntime |
| AndroidX / Jetpack Compose / Material 3 / Navigation / Room / Lifecycle / DataStore / Activity | via BOM and version catalog | Apache-2.0 | https://developer.android.com/jetpack |
| Kotlin, kotlinx.coroutines, kotlinx.serialization | 2.0.21 / 1.9.0 / 1.7.3 | Apache-2.0 | https://kotlinlang.org |
| OkHttp | 4.12.0 | Apache-2.0 | https://square.github.io/okhttp/ |
| Coil | 2.7.0 | Apache-2.0 | https://coil-kt.github.io/coil/ |
| Apache Commons Compress | 1.27.1 | Apache-2.0 | https://commons.apache.org/proper/commons-compress/ |
| JUnit 4 | 4.13.2 | EPL-1.0 | https://junit.org/junit4/ |

Model weights are not distributed with this project; see [MODELS.md](MODELS.md) for their sources and licenses.

## Trademarks and affiliation

Layla Open is an independent project. It is not affiliated with, sponsored by, or endorsed by Layla Network or the authors of any third-party project listed above. "Android" and "Google Play" are trademarks of Google LLC.
