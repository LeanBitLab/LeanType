# Correcting directional input

## Evidence from resolved keys

A tap and a flick can start in the same place. A finger can also land on the
wrong key. The tracker retains the displacement that armed the final action,
including when the finger retreats. A short movement below the threshold
carries weak evidence of an intended flick. Dispatch still belongs to
`KeyFlick`. Letter and apostrophe emissions on alphabet swipe keys
supply spelling evidence. Commands, blanks and output strings keep the
existing dispatch path. Labels never substitute for emitted codes.

A flick that emits a closing delimiter also records its nearest letter
alternative. The editor initially commits the delimiter as usual. If the
very next letter on the same layout completes a dictionary word with
that alternative, the editor can resume the literal text before adding
an automatic space. An opening partner, explicit space, selection or
changed prefix prevents this. The main suggestion must replace only
that delimiter. The ordinary threshold, rejection and undo controls
still apply. For example, on Two-Hands English a downward flick and a
down-left flick on the same key can distinguish `b}t` from `but`.

For a slash or backslash, only the same flick direction on a neighboring
key can supply a replacement letter. The start must be within half a key
of its touch area. An interior separator can rejoin its prefix after at
least two following letters on the same layout. This keeps short forms
such as `w/o` literal. At the start of a token, the editor keeps the
separator in the composing word so the decoder sees the original stroke.
A known word after that separator stays intact. A separator without a
measured flick cannot trigger either repair.

On Two Hands English, `/` and `u` are southwest flicks, while `\` and
`w` are southeast flicks. This lets the same rule recover `just` from
`j/st` and `whatever` from `\hatever`, without treating `/hatever` as
the same input.

For a tap that approaches the flick boundary and retreats, the last point
can be near zero. Each pointer keeps its furthest displacement and squared
radius until release or cancellation. Look at up to the last eight historical
points in a batched MOVE as well as current samples. History cannot arm a
flick. A peak from half a threshold up to but excluding the threshold
supplies the spelling vector when the endpoint is less than 80% as far
out and the peak resolves to a word action. Crossing the threshold in
history alone disables this inference. Once a live point arms a flick
the final armed vector always wins, even after a change of direction.
Single-sample dispatch and evidence stay the same. No path, timing
history or new state crosses into JNI or the dictionary.

For each observation `SwipeTypingProximity` inspects the resolved source key
and the active keyboard's precomputed nearest-key cell at the corrected down
point. It uses the actual key rectangle. Let D be squared center distance
in key widths and heights and r be displacement in recognition thresholds.
The source starts at zero loss. A neighbor costs
`0.045 + 0.82 max(0, D - min(D_source, 0.5))`. Skip it when the difference
exceeds 0.86. This is a Gaussian-shaped relative cost with a small floor
for changing keys. It has no layout, language or character assignment table.

The angle cost for a slot is `(0.46 + 0.14 min(r, 3)) (1 - cos(error))`.
A recognized flick adds `0.06 + 0.85 max(0, r - 1)` to the tap hypothesis.
For an unarmed gesture let `s = max(0, 1 - r)`. On the pressed key add
`0.06 + 0.55 s + 1.5 s³` to each slot hypothesis. The angle loss still
applies. A straight movement halfway to the threshold now costs 0.5225,
inside the native retrieval cutoff of 185/255. The previous cost of 0.81
could exclude that letter before the ranker saw it. Very small movements
still saturate. Neighboring keys retain the stricter `0.06 + 1.5 s` term.
No movement gives no directional hint. These are empirical losses. They
have no normalization as probabilities over people or gestures. The
bounded neighbor search can miss a distant start. For duplicate lowercased
scalars, keep the least loss across paths. Sort by quantized loss then
scalar, so changing enumeration order cannot change a retained result.
Exact ties across the cutoff are sensitive to scalar reassignment.

## Encoding and lifetime

A row contains 16 signed 32-bit integers. The header has a 21-bit lowercase
Unicode scalar, a centered flag at bit 21 and a flick flag at bit 30.
The new flag describes the literal. It requires the down point within
0.30 normalized units of the key center and either a tap shorter than
0.75 thresholds or a flick beyond 1.25 thresholds within 11.25 degrees
of its resolved slot. C++ accepts this bit and leaves its interpretation
to the Kotlin ranker. All other unused header bits still invalidate the row.
Up to 14 alternatives follow,
each with its scalar in bits 0 to 20 and truncated loss times 255 in bits
21 to 28. Zero terminates the list. Cost 255 records a saturated action
and cannot supply a spelling discount. The last integer is a layout stamp,
never a candidate. Each key has at most nine actions, with at most eight
different alternatives after removing the primary. A competitive neighbor
can displace a weak source action. The row cannot represent every action
on every nearby key simultaneously.

The stamp hashes the subtype, key geometry and case-folded slot codes once
per keyboard. A keyboard reload also clears the pending correction and
rows. This hash is a consistency check and can collide. Composition uses
code point positions, validates the row header, discards incompatible rows
and flattens only the current prefix for lookup. A generation number rejects
pending directional results after an incompatible edit, cursor move,
restart, reset or switch. Batch and resumed text do not reuse the rows.
The JNI side requires an unchanged prefix of codes, coordinates, evidence
and the same proximity object before reusing the search.

The bundled library reads the active row prefix after the five standard
options. Keep the Kotlin and C++ stride in sync and rebuild both together.
Ordinary input, gesture mode and imported libraries keep the original
options. The snapshot and the reusable options tail each fit 48 positions
in 3,072 bytes. A non-gesture lookup of 48 or more scalars is refused at
the native boundary. Gestures have a separate limit of 4,096 samples.

When a native glide library is active, it keeps the
standard JNI bindings. LeanType binds a separate set of read-only
methods on `BundledTyping`. Both libraries map the same read-only main
and n-gram files on the loader thread. Only keyboards with flick keys
build a second proximity grid. The first directional lookup creates
a separate traversal session under the existing session lock. Each
library receives only its own handles. Each lookup runs one search per
dictionary, using the same input and result buffers. Ordinary taps,
batch gestures and writable dictionaries stay with the original
library. No second copy of personal data is maintained.

The typing pointer prepares each row once per lookup. It keeps the raw
slots for exact prefix checks, including weak alternatives and the layout
stamp. A bit mask rejects impossible matches cheaply. A hit still requires
a full code point comparison and the lowest cost among matching accents.
Prepared rows occupy 144 bytes per reserved position on the host. The
vector grows on demand and retains capacity across words. A session that
only handles ordinary input never allocates these rows.

## Retrieval, ranking and commit

1. The native trie admits physical branches through cost 185. Weaker finite
   observations remain available for alignment. For directional words past
   the first scalar, cap the existing active search budget at 144. Preserve
   smaller locale budgets. The native score still controls dictionary merging.
   In single-word directional results the low byte retains the kind, bits
   8 to 16 carry dictionary probability plus one (zero means absent), and
   bit 17 records the existing contextual link. Existing high flags remain.
2. For supported main dictionaries compare complete spellings in a width-two
   restricted Damerau alignment. The fit applies to eligible lowercase words
   of 4 to 24 BMP letters in English, Spanish or Russian. English keeps its
   ASCII guard. Surrogate pairs and combining sequences bypass this ranker.
   Other languages retain the usual final policy. There is no new grapheme
   segmentation, transliteration or normalization layer.
3. The suggestion balance preset weights dictionary sources before merging
   their results. Undo that multiplier when comparing main entries so the
   native exact-match bonus, edit costs and margins stay on the same scale.
   The final user threshold still checks the original weighted suggestion.
   For eligible words average two estimates on a common score scale. One is
   the native score divided by 1,000. The other uses the dictionary value,
   an 80-point link bonus and the negative alignment cost. The native score
   already contains proximity. The pool is a predictive ensemble of correlated
   estimates. A pure language-plus-edit model and the previous additive
   adjustment are experimental controls. Short words, contractions, automatic
   titles and results without language features retain the older margins.
   An extra comparison between the two spellings now adds 35 points for
   one supported change on an uncertain stroke. A centered flick loses
   25, while a centered tap gains 10 because a short flick can still
   land inside the tap radius. Two adjacent supported changes add 40
   if both strokes were uncertain, subtract 25 if both were centered
   and otherwise add zero. A supported change requires a finite
   alternative in a matching primary row. Swaps add 10. A single
   repeated letter with cost 65 adds 25 and a simple missing letter
   with cost 170 adds 20. These bounded adjustments
   affect relative order, including the runner-up.

   For eligible lowercase words, count exact one-letter expansions
   among the returned proposals. Require every observed letter to remain
   in order. A unique, auto-correctable insertion between two matching
   portions gains `10 × min(length + 2, 12)` when compared with a weaker
   explanation of the strokes. A leading or trailing insertion can
   signal competition but receives no bonus. Protect a direct uncertain
   slip, a centered tap, a swap, a paired change, a repeated action and
   a more complex expansion. Protect a centered flick too below six
   letters. Update the runner-up as well as the winner.

   One omission and one separated substitution can explain a longer
   candidate. For lowercase expansions of cost 195 through 424, strip
   matching ends and compare the interior at both offsets. The first or
   last mismatch must be a finite alternative on the matching uncertain
   stroke. The rest must match exactly. The best eligible such proposal
   can win a close contest with a complex edit costing at least 195.
   Add 40 only if that changes the winner, and keep the former winner as
   runner-up. A simple gap, single recognized slip, adjacent pair, repeat
   or swap retains its lead. A change of winner alone therefore cannot
   establish a large margin.

   For at least seven observed letters, also keep the highest scoring
   auto-correctable lowercase proposal among direct slips, short taps,
   internal single gaps and the supported expansions above. If an
   equal-length winner costs at least 195 and needs an unclassified
   edit, a centered pair or a mixed pair, give the supported proposal
   80 points when that would put it strictly ahead. Retain the displaced
   winner as runner-up. This preference cannot create a 200-point lead.
4. A ridge logistic fit estimates proposal quality from length, gap, cost,
   native score and edit features. Two omission coefficients come from the
   augmented calibration set. Adjust the winner for physical support and
   uncertainty. A single supported change on an uncertain stroke adds 0.8.
   An unsupported change on a centered stroke subtracts 2. For a single
   substitution a gap below 55 subtracts 0.012 for each point short of that margin,
   except for a supported change to a centered tap. For two adjacent
   supported substitutions add 1 if both gestures were centered and 2
   otherwise. If one or both alternatives are missing, a separate 1.5
   discount against the edit penalty requires two matching, uncertain
   primary rows, at least six letters and a lead above 140. This can
   recover distant consecutive slips but also admit unrelated pairs.
   Transpositions keep their separate treatment.

   For a single missing letter with cost 170, subtract up to 0.8 from
   confidence if both dictionary value and lead are low. The amount is
   `0.0002 × clamp(90 − value, 0, 40) × clamp(150 − lead, 0, 100)`.
   For an internal insertion with native score below 250,000 also add
   `0.1 × clamp(length − 8, −4, 1)` and subtract 0.3 if multiple
   one-letter expansions fit. These adjustments use the typed length.
   An expansion by one with cost
   at least 195 gets a separate check. If one uncertain action could
   represent either of two adjacent letters and the entire prefix and
   suffix match, add 0.5. Also use 0.5 for a supported separated
   substitution with a lead of at least 100. Otherwise add
   `clamp(0.025 × (250 − cost), −2, 0.6)`. Subtract 1.5 for a centered
   separated substitution costing at least 250 with a lead below 200,
   or a single centered stroke split into two letters in a token of
   at most five observed letters. Also subtract 1.5 for an equal-length
   centered pair below seven letters with cost at least 195 and lead
   below 150. For a supported separated substitution with one omission,
   add 1.5 when at least six letters were observed, the lead is at least
   60, cost at most 350 and dictionary value at least 100. These are
   adjustments to the fitted score. The offsets are empirical.
   The resulting scores have no probability
   guarantee. The additional comparisons are linear in the bounded
   token length and reuse the same rows.
   At log odds below zero the literal stays,
   with alternatives still available. A nonnegative result only requests a
   correction. At the default strength only, use 0.0335 instead of 0.067
   for the first normalized score check when all the following hold.

   * At least five letters were observed, and the decision has no
     literal dictionary entry. Every primary row matches its letter.
   * The proposal leads by at least 200. It restores a unique internal
     gap or explains a gap and a separated uncertain stroke. From seven
     observed letters, a lowercase direct slip, short tap, supported
     pair, swap of cost 70 or removal of a repeat at cost 65 also qualifies.

   The long-word fallback keeps its original threshold. Field, explicit
   rejection, personal entry, case and shortcut checks still apply. The
   other strength settings keep their thresholds but can see a different
   ranking or confidence. Titles have a separate check below.
   The fit describes synthetic trials and needs human validation.

The [regression suite](../tools/typing-benchmark/README.md) checks the
native search, the replacement decision and ordinary taps. See the
[archived multilingual experiments](https://github.com/Kommynct/LeanType/tree/f919a6d78495c276b9b81de652fe83792eea221d/tools/flick-lab)
for the fitting scripts, search budget comparisons, held-out results and
known regressions. A legitimate but unfamiliar word can still be changed,
and an intended replacement of a valid word can be missed.

## Feedback and learning

In single-language English typing, history can hide a main dictionary candidate
by duplicating its spelling or supplying a lowercase variant. Before removing
duplicates, check the main dictionary separately for these conflicts. A
replacement must have at least three input letters, one measured flick
substitution and a score of at least 200. Calibrated words also need a lead
of at least 80. Other words keep their usual margin. A history result
that already leads keeps its normal correction policy. Further down the
list, prefer the main correction over a same-locale history duplicate.
Otherwise, learning a phrase can hide its final word from flick ranking.
When a positive history result also backs the leading main correction,
keep that leader in a close contest if a single flick supports it. It
must score at least 200 and finish within 80 of the alternative. This
tie break cannot replace an exact dictionary match.
The same preference applies to next-word duplicates from the same
locale or its parent language. The usual
confidence and threshold checks still apply. A match in the personal
dictionary stays protected.

For either Shift mode, a known English title can change only if the same
main dictionary lacks the lowercase spelling and contains the proposed
lowercase word. Its leading correction must explain exactly one measured
flick, lead the title by at least 128 on the native 0–255 language scale
and remain at least 200 ahead of the next alternative after alignment.
An unknown manually capitalized name stays protected. A built-in dictionary
shortcut cannot override a known title.

The final shortcut check uses the original stroke for every substituted
letter. This applies even outside the fitted languages and to lowercase
words with no matching name. On a flick layout, each substitution needs
a matching primary code and a finite alternative on that row. Ordinary tap
layouts can check neighboring keys independently in #1358. Unsupported
shortcuts remain available to select. Personal shortcuts keep their own
setting and override rules.

When personalization is allowed, choosing the typed word over a pending directional correction suppresses that pair for the current field. Picking the proposed word again clears the veto. This uses the existing bounded rejection history.

Forcing suggestions on does not permit learning in restricted fields.
A field restart refreshes the learning policy if its IME options changed.
Queued writes recheck the input session, settings, dictionaries and blocked
words. A write already sent to Android can finish after a field switch.

The decoder adds no persistent profile, private text collection, network
use or periodic work.
