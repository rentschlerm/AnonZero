#!/bin/bash
# Downloads the on-device voice library and models (not kept in git).
set -euo pipefail
cd "$(dirname "$0")/.."
V=2.0.4; R=https://github.com/k2-fsa/sherpa-onnx/releases/download
K=sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01
mkdir -p app/libs app/src/main/assets/voice build/m
get(){ [ -s "$2" ] || curl -fL --retry 4 -o "$2" "$1"; }
get $R/v$V/sherpa-onnx-$V.aar app/libs/sherpa-onnx.aar
get $R/kws-models/$K.tar.bz2 build/m/kws.tar.bz2
[ -d build/m/$K ] || tar xjf build/m/kws.tar.bz2 -C build/m
A=app/src/main/assets/voice
cp build/m/$K/encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx $A/encoder.onnx
cp build/m/$K/decoder-epoch-12-avg-2-chunk-16-left-64.onnx $A/decoder.onnx
cp build/m/$K/joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx $A/joiner.onnx
cp build/m/$K/tokens.txt $A/; cp build/m/$K/bpe.model build/m/
get $R/speaker-recongition-models/wespeaker_en_voxceleb_CAM++.onnx $A/speaker.onnx
ls -la app/libs $A
