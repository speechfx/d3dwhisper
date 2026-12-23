#!/usr/bin/env bash
set -e; cd "$(dirname "$0")/../.."
java --enable-native-access=ALL-UNNAMED tools/CompileShaders.java tools/kernels/hlsl target/kernels-gen
rm -rf target/kernels; mkdir -p target/kernels; cp -r src/main/java/speechfx target/generated-sources/shaders/speechfx target/kernels-gen/speechfx target/kernels/; cp tools/kernels/KernelBench.java target/kernels/speechfx/d3dwhisper/
java --enable-native-access=ALL-UNNAMED -jar target/tool/j2llvm-all.jar target/kernels -o target/kernels.exe --main speechfx.d3dwhisper.KernelBench -O 2
timeout 60 target/kernels.exe
