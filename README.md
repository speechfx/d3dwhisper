# d3dwhisper

Speech to text on the graphics card or the processor of a Windows PC, in one file of about a third of a megabyte. Written in Java and HLSL.

**Copy one file and it runs:** [download d3dwhisper.exe](https://github.com/speechfx/d3dwhisper/releases/latest). It is not signed, so Windows may warn at the first start. You also need [a model](#models). That is all there is to install:

| | what you need besides the model |
|---|---|
| **d3dwhisper**, graphics card and processor | **0.36 MB**, one exe |
| parakeet.cpp for the processor | 2.4 MB |
| jinfer for the processor | 25 MB |
| parakeet.cpp with Vulkan | 60 MB |
| parakeet.cpp with CUDA | 170 MB, and 807 MB of NVIDIA's libraries |
| Whisper with PyTorch and CUDA | 9.63 GB, as [measured by Const-me](https://github.com/Const-me/Whisper#features) |

No JVM, no Python, no CUDA, no C runtime to install, and no DLL that Windows does not have. The graphics driver you already have is enough, from NVIDIA or AMD.

**The idea comes from [Const-me/Whisper](https://github.com/Const-me/Whisper).** It showed that speech recognition on any graphics card needs only Direct3D and one small library: 431 KB of C++, no dependencies, and faster than PyTorch with CUDA in its author's test. We wanted the same in Java, and then went on: Parakeet models as well as Whisper, a way to work without a graphics card, and the reading of sound files and the program itself in the same 362 KB. It does not have everything Const-me's has, such as live sound from a microphone, and we have not compared their speed.

```
d3dwhisper tdt-0.6b-v3-q8_0.gguf interview.mp3
d3dwhisper tdt-0.6b-v3-q8_0.gguf film.mp4 --srt > film.srt
d3dwhisper ggml-base.bin talk.m4a --language de
```

## Models

It reads two families:

- **NVIDIA's Parakeet TDT**, 25 European languages in `tdt-0.6b-v3`, from [mudler/parakeet-cpp-gguf](https://huggingface.co/mudler/parakeet-cpp-gguf). Take `tdt-0.6b-v3-q8_0.gguf` to begin with.
- **OpenAI's Whisper**, from [ggerganov/whisper.cpp](https://huggingface.co/ggerganov/whisper.cpp): the `ggml-*.bin` files in f16 or q8_0.

Any sound or film that Windows can play goes in as it is.

## Not only an exe

The exe is one way to use it, neither the only nor the preferred one. It is ordinary Java, and the same sources run in three shapes. We tried each of them, with the same words as the result. All files are on the [download page](https://github.com/speechfx/d3dwhisper/releases/latest):

- **A program of its own,** `d3dwhisper.exe`, for people who want one file and nothing to install.
- **Inside your Java program.** Your app stays on the JVM, with JavaFX, Swing or a server, and loads the part made by j2llvm as a native library of 329 KB through Java's own foreign function API (FFM). It lies in the jar, with the Java class to call it, `ApiNative`. Programs in C and other languages take `d3dwhisper.dll` and `d3dwhisper.h`.
- **Only the JVM, without j2llvm.** The same class files, and nothing compiled ahead of time but the shaders and the two j2asm loops, which are the same bytes in every shape: `java --enable-native-access=ALL-UNNAMED -Djava.system.class.loader=j2n.Loader -cp littlejlib-d3dwhisper-0.1.jar;j2n-0.1.jar littlejlib.d3dwhisper.Main <model> <sound file>`. These are the names of release 0.1; a build of the current source names the jar `speechfx-d3dwhisper` and the package `speechfx.d3dwhisper`.

| times real time, 110m q8, higher is better | graphics card | processor |
|---|---|---|
| made with j2llvm | 200 | 77 |
| the same on the JVM, once it is warm | 205 | 28 |

On the graphics card it makes no difference, as the shaders do the work. On the processor the j2asm loops are the same too, but LLVM makes better vector code than the JVM of the Java loops around them. Whoever wants to stay on the JVM alone can write those loops with the [Java Vector API](https://openjdk.org/jeps/508), which is still in incubation, or with j2asm, or with both. We have not done that yet.

We draw no line between these ways. Take the JVM or GraalVM for the app, j2llvm for the part that has to be small or fast, j2asm for the last loops, or only one of them.

## How it works

- **The program is Java**, compiled ahead of time by [j2llvm](https://github.com/j2native/j2llvm). Direct3D 11 and Media Foundation are called straight from Java through [j2n](https://github.com/j2native/j2llvm), without a binding library.
- **The work is done by compute shaders.** A small Java tool compiles them with Windows' own shader compiler while the project is built, and their bytecode lies in the program.
- **The card also decides.** Choosing the next word needs a loop. It runs on the card as a whole, so that nobody waits for an answer at each step, for Parakeet and for Whisper, and the program only looks now and then whether it is done.
- **It also runs without a graphics card** (`--cpu`, Parakeet only). The threads, the scheduling and all vector loops are plain Java; the two innermost loops, 150 and 204 bytes of machine code, are written in Java with [j2asm](https://github.com/j2native/j2asm), because there LLVM does not find the best instructions by itself. This needs a processor with AVX2, as the whole program does.
- **The weights lie in panels.** How the matrices are ordered in memory made more difference than how the shader was written: with the outputs of a group of threads side by side the big model became nearly twice as fast. `tools/kernels` has the measurement.

## How fast

Times real time, on one laptop (Ryzen 7 5800H, RTX 3060 Laptop, Windows 11), with NVIDIA's Parakeet models in q8. *

| | 110m | 0.6b-v3 |
|---|---|---|
| **On the graphics card** | | |
| **d3dwhisper, j2llvm + HLSL** | **262** | **80** |
| [parakeet.cpp](https://github.com/mudler/parakeet.cpp), CUDA | 70 | 54 |
| parakeet.cpp, Vulkan | 41 | 29 |
| **On the processor, 8 threads** | | |
| **d3dwhisper, j2llvm + j2asm** | **70** | **13.5** |
| [jinfer](https://github.com/qxoticai/qxotic), Java + C kernels | 30 | 7.2 |
| jinfer, Java only | 18 | 5.6 |
| parakeet.cpp, C++ | 20 | 4.3 |

All of them make about the same number of mistakes. The program has 363,008 bytes, for card and processor together.

\* The middle of three runs that lay far apart, as the laptop was hot and busy. The processor ran at 2.0 of its 3.2 GHz and has no AVX-512; on one that has, the authors of the others measured much more, and the order may be another. jinfer's matrix kernels alone are faster than ours. All ranges, q4 files, sizes and conditions are in [BENCHMARKS.md](BENCHMARKS.md).

Whisper base: 98 times real time over 15 minutes in one file, on the card. Its large-v3-turbo is still slow, 7 times real time on short clips, as each is heard as 30 seconds.

## Build

JDK 25 and Maven on Windows:

```
mvn package
```

`target/d3dwhisper.exe` is the program; `native/windows-x64/d3dwhisper.dll` in the jar is the same as a library, for the graphics card and the processor, with three functions: `d3dw_open`, `d3dw_transcribe`, `d3dw_answer`.

The two loops in j2asm are in the sources as finished bytes (`Asm_Bytes.java`, `Asm_Dots.java`). `tools/CompileKernels.java` makes them, with a build of j2asm from its repository.

## Not there yet

- Only Windows, on a processor with AVX2. Whisper needs a graphics card with Direct3D 11.
- Whisper: no second try when the model repeats itself, no check for silence, q5 files are not read.
- Live sound from a microphone.
- The library does not give back the memory of its texts before it ends, and works for one thread at a time.

Apache License 2.0. Those it learned from are named in [NOTICE](NOTICE).
