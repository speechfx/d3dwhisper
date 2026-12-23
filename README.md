# d3dwhisper

Speech to text on the graphics card or the processor of a Windows PC, in one file of about a third of a megabyte. Written in Java and HLSL: no JVM to install, no C, no CUDA, no Python, no other DLL than those of Windows.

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
- **The card also decides.** Choosing the next word needs a loop. It runs on the card as a whole, so that nobody waits for an answer at each step, for Parakeet and for Whisper, and the program only looks now and then whether it is done.
- **It also runs without a graphics card** (`--cpu`, Parakeet only). The threads, the scheduling and all vector loops are plain Java; the one innermost loop, 204 bytes of machine code, is written in Java with [j2asm](https://github.com/j2native/j2asm), because there LLVM does not find the best instructions by itself. This needs a processor with AVX2, as the whole program does.
- **The weights lie in panels.** How the matrices are ordered in memory made more difference than how the shader was written: with the outputs of a group of threads side by side the big model became nearly twice as fast. `tools/kernels` has the measurement.

## How fast

One laptop: Ryzen 7 5800H, held at 2.0 of its 3.2 GHz by heat and busy with other programs, RTX 3060 Laptop, Windows 11. 30 clips of LibriSpeech after 10 to warm up, three rounds in shuffled order; times real time, the middle of three runs. The runs spread widely, so take small differences for nothing.

| | tdt_ctc-110m q8 | tdt-0.6b-v3 q8 |
|---|---|---|
| **On the RTX 3060** | | |
| d3dwhisper | 262 | 80 |
| [parakeet.cpp](https://github.com/mudler/parakeet.cpp) 0.6.1, CUDA | 70 | 54 |
| parakeet.cpp, Vulkan | 41 | 29 |
| **On the processor, 8 threads** | | |
| d3dwhisper | 70 | 13.5 |
| [jinfer](https://github.com/qxoticai/qxotic) 0.4.1 | 30 | 7.2 |
| parakeet.cpp | 20 | 4.3 |

All of them make about the same mistakes: over 100 clips d3dwhisper has 2.0% word errors with either model. The authors of jinfer and parakeet.cpp measured much more on a newer processor with AVX-512, where d3dwhisper has not been tried. With q4 files jinfer is faster than with q8 (20 and 10 here).

Whisper base: 98 times real time over 15 minutes in one file on the card. Its large-v3-turbo is still slow, 7 times real time on short clips, as each is heard as 30 seconds.

## Build

JDK 25 and Maven on Windows:

```
mvn package
```

`target/d3dwhisper.exe` is the program; `native/windows-x64/d3dwhisper.dll` in the jar is the same as a library, with three functions: `d3dw_open`, `d3dw_transcribe`, `d3dw_answer`.

## Not there yet

- Only Windows, on a processor with AVX2. Whisper needs a graphics card with Direct3D 11.
- Whisper: no second try when the model repeats itself, no check for silence, q5 files are not read.
- Live sound from a microphone.
- The library does not give back the memory of its texts before it ends, and works for one thread at a time.

Apache License 2.0. Those it learned from are named in [NOTICE](NOTICE).
