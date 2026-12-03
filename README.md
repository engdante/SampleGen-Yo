# SampleGen Yo

An Android app that turns a short text prompt into a sound-effect sample — *"dog barking"*,
*"old wooden door creaking open slowly"* — with an AI model that runs **entirely on the phone**.

- **Model:** [Stable Audio 3 Small SFX](https://huggingface.co/stabilityai/stable-audio-3-small-sfx)
  (Stability AI), GGUF **Q8_0**, run on the CPU through
  [sa3.cpp](https://github.com/betweentwomidnights/sa3.cpp) (GGML) via JNI
- **Cards:** every sound is a card with a prompt field, a Play button and a ⋯ menu
  (new variation, length, duplicate, move, share, save to Music, delete). Cards are kept between launches.
- **Variants:** each prompt is generated 3 times with different seeds; pick the take you like
  with the 1 / 2 / 3 buttons. Can be switched off in the **?** dialog.
- **Tips (?):** how to write prompts that work well with the model, plus tested examples
- **Share to app:** share any text to *Make a sound* to create a card and generate it

## Model download

On first start the app downloads the model (~1 GB, once) from Hugging Face:

| Part | File |
|---|---|
| DiT | `stable-audio-3-small-sfx-dit-0.5B-v1.0-Q8_0.gguf` |
| Audio decoder | `stable-audio-3-small-sfx-same-s-v1.0-F16.gguf` |
| Text encoder | `t5gemma-b-b-ul2-encoder-0.3B-v1.0-Q8_0.gguf` |
| Conditioner | `stable-audio-3-small-sfx-conditioner-v1.0-F32.gguf` |
| Vocabulary | `t5gemma-b-b-ul2-v1.0-vocab.gguf` |

Sources: [thepatch/stable-audio-3-small-sfx-GGUF](https://huggingface.co/thepatch/stable-audio-3-small-sfx-GGUF),
[thepatch/t5gemma-b-b-ul2-GGUF](https://huggingface.co/thepatch/t5gemma-b-b-ul2-GGUF).
Other precisions (F16, Q5_K_M, Q4_K_M) are recognised too and can be imported from the model dialog.

## Performance

Measured on a Dimensity 8400 phone (8 cores, 8 GB RAM), 3 s sample: about **15 s per take**
with the screen on (model load ~2 s, once). The app needs ~1 GB of RAM while generating.

## Requirements

- Android 10+, arm64 with ARMv8.2 (dotprod + fp16) — practically every phone from 2018 on
- 6 GB RAM or more recommended

## Build

```bash
git clone --recursive https://github.com/engdante/SampleGen-Yo.git
cd SampleGen-Yo
./gradlew assembleRelease        # needs JDK 17, Android SDK 35, NDK 27.2, CMake 3.31.6
```

Or open the folder in Android Studio. On Windows without Android Studio, `build.ps1 -Tools <folder>`
builds with a portable JDK + SDK folder.

The release build is signed with the debug key so the APK can be installed directly.

## Project layout

```
app/src/main/cpp/sa3_jni.cpp      JNI bridge to the libsa3 C API
app/src/main/cpp/CMakeLists.txt   builds sa3.cpp + ggml for arm64 (Release, -O3, armv8.2-a+dotprod+fp16)
app/src/main/cpp/sa3.cpp/         sa3.cpp as a git submodule
app/src/main/java/.../ml/         engine wrapper, model files, downloader
app/src/main/java/.../ui/         Compose UI: cards, variants, help and model dialogs
app/src/main/java/.../audio/      trimming / fades, WAV writer
```

## Licenses

- sa3.cpp: MIT (submodule)
- Model weights are **not** part of this repository. They are downloaded at runtime and are covered by the
  Stability AI Community License (Stable Audio 3) and the Gemma Terms of Use (T5Gemma text encoder).
