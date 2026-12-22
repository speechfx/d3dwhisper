#!/usr/bin/env bash
# The quick way while working: shaders, then the program, without Maven. mvn package does the same and is what counts.
set -e; cd "$(dirname "$0")"
java --enable-native-access=ALL-UNNAMED tools/CompileShaders.java src/main/hlsl target/generated-sources/shaders 2>&1 | grep -v 'X3556'
rm -rf target/all; mkdir -p target/all; cp -r src/main/java/littlejlib target/generated-sources/shaders/littlejlib target/all/
java --enable-native-access=ALL-UNNAMED -jar target/tool/j2llvm-all.jar target/all -o target/d3dwhisper.exe --main littlejlib.d3dwhisper.Main -O 2
ls -l target/d3dwhisper.exe
