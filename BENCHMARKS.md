# Measurements

December 2026. What is ours is named by what made it:

- **j2llvm + HLSL**: d3dwhisper on the graphics card. The program is Java through [j2llvm](https://github.com/j2native/j2llvm), the work on the card is done by HLSL shaders.
- **j2llvm + j2asm**: d3dwhisper on the processor (`--cpu`). Java through j2llvm, with two inner loops written in Java as machine code with [j2asm](https://github.com/j2native/j2asm).
- **j2llvm only**: the same kind of inner loop as a plain Java loop, which LLVM turned into vector code.

The others: [jinfer](https://github.com/qxoticai/qxotic) 0.4.1 with its own benchmark class and flags, Java with its kernels in C (or with the C library switched off, then all Java through the Vector API); [parakeet.cpp](https://github.com/mudler/parakeet.cpp) 0.6.1, C++, its official Windows files.

## Speech recognition

Numbers are times real time: seconds of sound worked through in a second, without loading the model. The middle of three runs, and in brackets the lowest and the highest.

### On the processor, 8 threads

| | 110m q8 | 110m q4 | 0.6b-v3 q8 | 0.6b-v3 q4 |
|---|---|---|---|---|
| **d3dwhisper, j2llvm + j2asm** | **70** (34 to 71) | **76** (62 to 82) | **13.5** (12.7 to 19.0) | **16.0** (12.6 to 19.1) |
| jinfer, Java + C kernels | 30 (28 to 36) | 20 (17 to 41) †  | 7.2 (3.8 to 9.4) | 10.3 (5.1 to 10.6) |
| jinfer, Java only | 18 (18 to 20) | | 5.6 (3.4 to 5.7) | |
| parakeet.cpp, C++ | 20 (18 to 21) | 18 (5 to 18) | 4.3 (4.2 to 6.0) | 3.1 (1.3 to 5.3) |

† Probably disturbed: two of the three runs were at 17 and 20, one at 41. In an earlier series, with 100 clips and longer rests, jinfer reached 38.5 here, and 34 (110m q8), 9.9 (0.6b-v3 q8) and 12.0 (0.6b-v3 q4) in the other columns. d3dwhisper on the processor did not exist yet then.

One thread, 110m q8: d3dwhisper (j2llvm + j2asm) 15.6 (14.5 to 16.6), jinfer with C kernels 10.2 (5.4 to 10.9), parakeet.cpp 5.0 (4.5 to 5.1).

### On an RTX 3060 Laptop

| | 110m q8 | 0.6b-v3 q8 |
|---|---|---|
| **d3dwhisper, j2llvm + HLSL**, Direct3D 11 | **262** (149 to 272) | **80** (40 to 104) |
| parakeet.cpp, CUDA | 70 (66 to 79) | 54 (25 to 66) |
| parakeet.cpp, Vulkan | 41 (40 to 68) | 29 (20 to 31) |

jinfer is not in this table, as it does not use graphics cards on Windows.

### Size of the program, in bytes

| | |
|---|---|
| **d3dwhisper**, processor and card in one | **363,008** |
| parakeet.cpp for the processor | 2,412,544 |
| jinfer (with everything else it can do) | 25,168,128 |
| parakeet.cpp, Vulkan | 59,839,488 |
| parakeet.cpp, CUDA, without NVIDIA's libraries | 170,375,680 |

### Do they hear the same?

Yes. On the 30 clips every engine has 0.35 to 0.69% word errors, where one word is 0.17%. Over the first 100 clips (901 seconds) d3dwhisper has 1.99% (110m q8) and 2.04% (0.6b-v3 q8) on the processor, and 1.99 to 2.08% on the card.

### j2llvm and the JVM

The same class files of d3dwhisper, compiled by j2llvm and run by the JVM (Oracle JDK 25, HotSpot), 110m q8, 30 clips after 10 to warm up, in turn. On the graphics card 191 and 210 with j2llvm, 203 and 206 on the JVM. On the processor with 8 threads 74 to 79 with j2llvm, 27 to 29 on the JVM, three runs each; two earlier runs in a busier hour gave 22 and 47 with j2llvm and 14 on the JVM. The words were the same in all of them.

## The matrix products alone

Thousand million products a second, a matrix of 4096 x 1024 with 120 rows. One core, and 8 threads. The best time counts here, and the laptop was hotter in some runs than in others, which is why there are ranges.

| | 1 thread | 8 threads |
|---|---|---|
| jinfer's C kernel, q4 | 45 to 46 | 276 to 277 |
| jinfer's C kernel, q8 | 31 to 34 | 186 to 189 |
| **j2llvm + j2asm**, 8 bits (in use) | 27 to 46 | 139 to 158 |
| jinfer's Java Vector API, q8 | 17 to 33 | 112 to 135 |
| **j2llvm + j2asm**, 16 bits | 29 to 35 | 66 to 140 |
| **j2llvm only**, 16 bits | 16 | 61 to 76 |

**jinfer's C kernels are the fastest here.** The comparison even favours ours: `tools/dots` times only the sums of whole numbers, while jinfer's call also turns the inputs into whole numbers, packs the weights and scales the results. That d3dwhisper is ahead in the whole program must then come from the work around the products; we conclude this and have not measured it by itself. And a plain Java loop is not enough: LLVM did not find the best instructions for it, and with them written out in j2asm it became about twice as fast.

## Please read this with it

- **One laptop.** Ryzen 7 5800H, which has AVX2 but not AVX-512, and an RTX 3060 Laptop. Windows 11.
- **It was hot and not idle.** The processor was held at 2.0 of its 3.2 GHz, other programs used up to half of it, and the graphics card slowed itself down. That is why the runs lie far apart. Where the ranges overlap, as with CUDA and 0.6b-v3, do not read a winner into it.
- **On other processors the order may be another.** The authors of jinfer measured 81 (110m) and 25 (0.6b-v3) with q4 on a Ryzen 7 PRO 8840U with AVX-512, and parakeet.cpp reached 46 and 13 there. d3dwhisper has no AVX-512 kernel and has not been tried on such a machine.
- **Weights are rounded.** On the processor d3dwhisper turns the weights of every file into 7 bits a number, with one scale for each row. That is coarser than what q8 files hold. The word errors did not grow, but it is not the same calculation.
- **The JVM for jinfer was Oracle JDK 25 with HotSpot.** Its authors measured with GraalVM.
- **Short clips.** 30 utterances of LibriSpeech, 214 seconds, after 10 to warm up. For one recording of 15 minutes d3dwhisper reached 43 on the processor (110m q8) and 104 on the card (0.6b-v3 q8).
- **We made one of the programs.** jinfer and parakeet.cpp were run as their authors publish them, but nobody but us has checked this. If a setting was unfair to them, please open an issue.
- **They do more.** jinfer runs many kinds of models, on Linux, macOS and ARM too. d3dwhisper runs speech recognition on Windows.

## How it was measured

40 clips for every engine in the same order, all in one process. The first 10 are not counted. Three rounds, the order of the engines shuffled in each, 15 seconds of rest before every run. jinfer: `TranscriptionBench` with `-Djinfer.threads`, and `-Djam.native.disabled=true` for Java only. parakeet.cpp: `parakeet-cli bench --decoder tdt`. `tools/Score.java` counts the word errors the same way for all, `bench.sh` runs d3dwhisper, and `tools/dots` holds the small tests for the products on the processor (`PlainBench`, `DotBench`, `ByteBench`, and `JamBench` for jinfer), `tools/kernels` those for the card.
