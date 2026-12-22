# d3dwhisper

Speech to text on the graphics card of a Windows PC, in one file of about a quarter of a megabyte. Written in Java and HLSL: no JVM to install, no C, no CUDA, no Python, no other DLL than those of Windows.

```
d3dwhisper tdt-0.6b-v3-q8_0.gguf interview.mp3
d3dwhisper tdt-0.6b-v3-q8_0.gguf film.mp4 --srt > film.srt
d3dwhisper ggml-base.bin talk.m4a --language de
```

It reads two families of models:

- **NVIDIA's Parakeet TDT**, 25 European languages in `tdt-0.6b-v3`, from [mudler/parakeet-cpp-gguf](https://huggingface.co/mudler/parakeet-cpp-gguf). Take `tdt-0.6b-v3-q8_0.gguf` to begin with.
- **OpenAI's Whisper**, from [ggerganov/whisper.cpp](https://huggingface.co/ggerganov/whisper.cpp): the `ggml-*.bin` files in f16 or q8_0.

Any sound or film that Windows can play goes in as it is.

## How it works

- **The program is Java**, compiled ahead of time by [j2llvm](https://github.com/j2native/j2llvm). Direct3D 11 and Media Foundation are called straight from Java through [j2n](https://github.com/j2native/j2llvm), without a binding library.
- **The work is done by compute shaders.** A small Java tool compiles them with Windows' own shader compiler while the project is built, and their bytecode lies in the program.
- **The card also decides.** Choosing the next word needs a loop, and asking the card for each step and waiting for the answer would take longer than the step. So the whole loop runs on the card, for Parakeet and for Whisper, and the program only looks now and then whether it is done.
- **The weights lie in panels.** How the matrices are ordered in memory made more difference than how the shader was written: with the outputs of a group of threads side by side the big model became nearly twice as fast. `tools/kernels` has the measurement.

## Build

JDK 25 and Maven on Windows:

```
mvn package
```

`target/d3dwhisper.exe` is the program; `native/windows-x64/d3dwhisper.dll` in the jar is the same as a library, with three functions: `d3dw_open`, `d3dw_transcribe`, `d3dw_answer`.

## Not there yet

- Only Windows, and a graphics card with Direct3D 11.
- Whisper: no second try when the model repeats itself, no check for silence, q5 files are not read.
- Live sound from a microphone.
- The library does not give back the memory of its texts before it ends, and works for one thread at a time.

Apache License 2.0. Those it learned from are named in [NOTICE](NOTICE).
