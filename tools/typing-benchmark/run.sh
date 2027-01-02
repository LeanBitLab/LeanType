#!/usr/bin/env bash
# Run from the checkout being measured. The suite can live in another checkout.
set -eu
export TYPING_SUITE="$(cd "$(dirname "$0")" && pwd)"
export TYPING_REPORT="$(realpath -m "${1:?supply output.tsv}")"
export TYPING_SPLIT="${2:-dev}"
make -f "$TYPING_SUITE/Makefile" -j4
./gradlew -I "$TYPING_SUITE/host.gradle" :app:testStandardRunTestsUnitTest --tests helium314.keyboard.TypingReplay
python3 "$TYPING_SUITE/report.py" "$TYPING_REPORT"
