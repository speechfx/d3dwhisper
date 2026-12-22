#!/usr/bin/env bash
# bench.sh <model.gguf> <out.tsv> [more arguments]: the first 100 utterances of LibriSpeech test-clean, 901 s
L=${LIBRISPEECH:?the folder LibriSpeech/test-clean}; m=$1; o=$2; shift 2
"$(dirname "$0")/target/d3dwhisper.exe" "$m" $(find "$L" -name '*.flac' | sort | head -100) --tsv --time "$@" > "$o"
