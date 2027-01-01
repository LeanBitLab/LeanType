# Replay directional typing locally

Run from the repository root on Linux with JDK 17, the Android build prerequisites, Clang, GNU make and Python 3. Set `JAVA_HOME` to the JDK. The script builds the checkout's JNI code for the host and adds the replay to this Gradle invocation only. All input is synthetic.

```sh
export CXX=clang++
suite="$PWD/tools/typing-benchmark"
make -f "$suite/Makefile" -j4 check
"$suite/run.sh" ../dev.tsv dev
"$suite/run.sh" ../test.tsv test
"$suite/run.sh" ../challenge.tsv challenge
```

The native check uses an empty grid to isolate slot costs. It covers uppercase and accented candidates, two slots with the same base letter, and a plain input after a directional one.

To test with an older decoder on a checkout that also enables per-layout
glide, build the pre-flick host library from the base revision in a
temporary directory. This exercises both JNI bindings without an
Android binary. The replay checks that the extra proximity grid exists
only on flick keyboards. It fails if the legacy library did not load.

```sh
legacy=$(mktemp -d)
git archive 3579b9b1109e1b9df8bb975be7288852b69268a5 app/src/main/jni | tar -x -C "$legacy"
make -C "$legacy" -f "$suite/Makefile" -j4
cp "$legacy/build/host-typing/libjni_latinime.so" "$legacy/libjni_latinimegoogle.so"
TYPING_LEGACY_DIR="$legacy" "$suite/run.sh" ../legacy.tsv test
```

The separate `learnedFlicks` test loads the US dictionary and temporary typing history through the app's dictionary manager. It checks learned phrases, previously learned misspellings, delimiter slips, straight and off-center flicks, automatic and manual Shift, disabled corrections and undo. This test adds no rows to the timed sample.

To compare two revisions with compatible input APIs, run the same suite from both checkouts, writing different output files. The first command below checks that group, keyboard, previous word, target and typed text match row for row. The second checks for overlapping development targets and resamples whole target words for a paired interval.

```sh
python3 "$suite/report.py" ../before.tsv ../test.tsv
python3 "$suite/paired.py" ../before.tsv ../test.tsv ../dev.tsv
```

## Samples

* **dev** and **test** partition the en-US dictionary by word hash and use different fixed seeds. Each includes 500 frequent and 500 sampled lower-ranked words of 3 to 14 lowercase ASCII letters. Every target has a clean trial and applicable errors. These include changes between slots, taps and flicks, missing and repeated letters, transpositions, combinations, and a QWERTY neighbor tap. Motions start at key centers on full, split, one-handed, floating or QWERTY keyboards. Angular errors lean toward the intended direction. Context trials use frequent dictionary links. This favors recoverable mistakes and gives no estimate of everyday error rates.
* **Controls** stay outside these corpus totals. Fixed examples check sentence capitalization, corrections disabled, a rejected replacement and reversal of that rejection. Other probes cover contractions, names and valid words in context. Each split also includes 250 title-case words and 250 Spanish dictionary words absent from English. Only English is enabled. This measures unfamiliar vocabulary, not bilingual use.
* **challenge** is a separate hand-written sample of 46 cases on each of the four directional keyboards. It includes 38 intentional spellings and eight omissions per keyboard. The cases cover mixed capitalization, names, abbreviations, words from other languages, valid words in context and ambiguous missing letters. The four copies of each case are related.

## Reading the results

Word error rate counts incorrect final tokens. Recall counts corrupted inputs corrected to the target. Wrong changes replace a corrupted input with another error. False changes alter clean inputs. Top-1 and top-3 count intended alternatives to the literal. The last column estimates allocation on the calling JVM thread, including instrumentation. Latency measures one call to `Suggest.getSuggestedWords` per word after up to 300 warmups. The test reads the choice for commit from `InputLogic`. Editor communication, UI, first load, native allocation and background work are outside these measurements.

## Reproduce the larger studies

The [research snapshot](https://github.com/Kommynct/LeanType/tree/f919a6d78495c276b9b81de652fe83792eea221d/tools/flick-lab)
includes the multilingual simulator, scoring experiments, timing comparisons
and per-study instructions. Use the pinned revisions for the published
measurements. To run the same simulator against this checkout, extract it
outside the source tree and run it from the repository root. The short
example uses a single generated board and no target exclusions.

```sh
export CXX=clang++
snapshot=f919a6d78495c276b9b81de652fe83792eea221d
work=$(mktemp -d)
git archive "$snapshot" tools/flick-lab tools/typing-benchmark | tar -x -C "$work"
touch "$work/exclude.txt"
"$work/tools/flick-lab/run.sh" new dev 1 "$work/replay.tsv" "$work/exclude.txt"
```

If the snapshot is absent from local history, fetch the history of
[PR #1191](https://github.com/LeanBitLab/LeanType/pull/1191) first with
`git fetch https://github.com/LeanBitLab/LeanType.git refs/pull/1191/head`.
