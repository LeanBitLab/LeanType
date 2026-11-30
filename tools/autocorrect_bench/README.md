# Auto-correction benchmark

Reproducible measurement of auto-correction, for the loop: measure, change, measure on new cases.

A debug-only receiver (`app/src/debug/.../bench/AutocorrectBenchReceiver.kt`) replays touch points through the
unshifted keyboard, the native decoder and `Suggest`, and reports what space would commit. It uses its own
dictionaries without learned history, contacts and apps. The same seed and code give identical scores.
Checked against real taps on Waydroid (2026-11-30): 39 of 40 committed words matched.

## Setup

- Waydroid session (or `--serial`) with the debug app installed and selected as keyboard.
- The keyboard was shown once since the app started (open any text field).
- Profile: English (US) selected without a multilingual language (or the ones given with `--locales`), emoji and
  multi-word suggestions on. `bench.py` refuses to run otherwise, `--any-profile` skips the check.
- The word list for generating cases is downloaded once to `~/.cache/autocorrect_bench/`.

## Loop

```sh
B="python3 tools/autocorrect_bench/bench.py"
$B run --suite fixed --seed 1 --label base-fixed   # hand written cases, fixed_cases.tsv
$B run --label base                                # new generated cases, note the printed seed
$B show base --stage ranked_low                    # why cases fail, with candidates and scores
# change the code, build, install
$B run --seed <same seed> --label change
$B compare base change
# a rule tuned on one seed must also win on seeds it has not seen: run before and after on a new one
```

Without `--seed`, each run takes a new one, so the cases are rewritten every iteration. Results are saved in `out/`
(not committed) with all candidates, so re-ranking rules can be tried on them without a device.
`--threshold` runs another auto-correction aggressiveness.

## Cases

- Typos: one or two neighbor key slips (touch point just past the key border), swapped, missing, extra and doubled
  letters, short words, a missing space or a letter hit instead of it, typos after a likely previous word.
  Typos that are dictionary words are skipped.
- Keep: common to rare words that must not change.
- Slovak (`--suite slovak`): typos, words typed without accents, missing space, correct words.
- Fixed: common misspellings, apostrophes, slang, names, romanized Malayalam and Hindi.

`ok%` is the committed word. For misses, `no_sugg`: the word is not among the first candidates, `low`: it is
ranked below another word, `gated`: it is first but the auto-correct decision said no.

The mix of typo types is not that of real typing (substitutions and omissions are more frequent than swaps there),
so compare per category, not only the total.

## Gotchas

- Never use the keyboard on screen for the replay: with the auto-shifted keyboard the same input scored 78%
  instead of 90%.
- Compare runs of the same suite, seed and word list only.

## Multilingual

Set the second language on the keyboard, then pass `--locales en_US,sk`. `--history "words"` feeds committed words
first, which sets the confidence of each language like typing does. Measure fresh (no history, a tie), after words of
each language, with `--suite generated` (English) and `--suite slovak`.

Learned (2026-11-30, English + Slovak):
- Below a language weight of 0.99 the native decoder corrects no missing space and searches less.
- Giving both tied languages the full weight halved the English result: only the leading one gets it.
- The experimental Slovak list has 97 of the 100 most frequent English words, many at its top frequency, and no
  bigrams. After 21 English words the confidences were 21 and 19. With English leading, about 90% of the failed
  English typos came from Slovak entries (a Slovak word chosen, or the typo counted as valid).

## Open

- Multilingual with English leading: typos 76% (seed 2003), English alone about 91% (seed 1003). Needs a cleaner
  Slovak word list; not tried with another second language.
- No missing space is found for the language that is not leading.
- Unknown words meant to stay are often changed: 57 of 169 in the fixed set (names, slang, other languages).
- Swaps in 3 letter words are often not suggested at all ("yuo", "fwe").
- Shift lock typing uses the shifted keyboard, gestures: not measured.
