#!/usr/bin/env bash
set -e; cd "$(dirname "$0")/../.."
java --enable-native-access=ALL-UNNAMED tools/CompileShaders.java tools/kernels/hlsl target/kernels-gen
rm -rf target/kernels; mkdir -p target/kernels; cp -r src/main/java/littlejlib target/generated-sources/shaders/littlejlib target/kernels-gen/littlejlib target/kernels/; cp tools/kernels/KernelBench.java target/kernels/littlejlib/d3dwhisper/
java --enable-native-access=ALL-UNNAMED -jar target/tool/j2llvm-all.jar target/kernels -o target/kernels.exe --main littlejlib.d3dwhisper.KernelBench -O 2
timeout 60 target/kernels.exe
