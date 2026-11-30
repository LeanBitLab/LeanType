#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Reproducible auto-correction benchmark, run on Waydroid or a device with the debug app. See README.md."""

import argparse
import hashlib
import json
import random
import re
import subprocess
import sys
import tempfile
import time
import unicodedata
import urllib.request
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE / "out"
CACHE = Path.home() / ".cache" / "autocorrect_bench"
WORDLIST_URL = "https://codeberg.org/Helium314/aosp-dictionaries/raw/branch/main/wordlists/main_en_US.combined"
PACKAGE = "com.leanbitlab.leantype.debug"
RECEIVER = f"{PACKAGE}/helium314.keyboard.latin.bench.AutocorrectBenchReceiver"
REMOTE = f"/sdcard/Android/data/{PACKAGE}/files"
# the settings results are comparable in
PROFILE = ("emojis=true", "multiword=true")
DEFAULT_SERIAL = "192.168.240.112:5555"

QWERTY = ("qwertyuiop", "asdfghjkl", "zxcvbnm")
ROW_SHIFT = (0.0, 0.5, 1.5)
ROW_HEIGHT = 1.35  # key height relative to key width
POSITIONS = {c: (ROW_SHIFT[r] + i, r * ROW_HEIGHT) for r, row in enumerate(QWERTY) for i, c in enumerate(row)}
NEIGHBORS = {a: [b for b, (bx, by) in POSITIONS.items() if a != b and abs(ax - bx) <= 1.1 and abs(ay - by) <= 1.4]
             for a, (ax, ay) in POSITIONS.items()}


SLOVAK_URL = WORDLIST_URL.replace("main_en_US", "main_sk__experimental")


def load_wordlist(name="en_US", url=WORDLIST_URL):
    """words as (word, frequency) sorted by frequency, and bigrams as word -> following words"""
    path = CACHE / f"{name}.combined"
    if not path.exists():
        CACHE.mkdir(parents=True, exist_ok=True)
        urllib.request.urlretrieve(url, path)
    words, bigrams, current = {}, defaultdict(list), None
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.lstrip().startswith("word="):
            fields = dict(f.split("=", 1) for f in line.strip().split(",") if "=" in f)
            current = fields["word"]
            if fields.get("possibly_offensive") == "true" or fields.get("not_a_word") == "true":
                current = None
                continue
            words[current] = int(fields["f"])
        elif line.startswith("  bigram=") and current:
            bigrams[current].append(line.strip().split(",")[0].split("=", 1)[1])
    digest = hashlib.sha256(path.read_bytes()).hexdigest()[:12]
    return sorted(words.items(), key=lambda w: (-w[1], w[0])), bigrams, digest


class Generator:
    def __init__(self, seed):
        self.rng = random.Random(seed)
        ranked, self.bigrams, self.digest = load_wordlist()
        self.valid = {w.lower() for w, _ in ranked}
        plain = [w for w, _ in ranked if re.fullmatch(r"[a-z]+", w)]
        self.common = plain[:3000]
        self.medium = plain[3000:20000]
        self.rare = plain[20000:80000]

    def jitter(self, text):
        """normal touch noise that stays on the typed key"""
        def one(sigma):
            return max(-0.42, min(0.42, self.rng.gauss(0, sigma)))
        return [(one(0.17), one(0.15)) for _ in text]

    def slip(self, offsets, index, typed, intended):
        """touch point between the two keys, just on the side of the typed one: 0.5 is the border, 1 the center"""
        (ix, iy), (tx, ty) = POSITIONS[intended], POSITIONS[typed]
        share = self.rng.uniform(0.54, 0.78)
        dx = (ix - tx) * (1 - share) + self.rng.gauss(0, 0.05)
        dy = (iy - ty) / ROW_HEIGHT * (1 - share) + self.rng.gauss(0, 0.05)
        offsets[index] = (max(-0.45, min(0.45, dx)), max(-0.45, min(0.45, dy)))

    # every typo returns (typed, offsets) or None if the word does not fit
    def sub(self, word, count=1):
        spots = [i for i, c in enumerate(word) if c in POSITIONS]
        if len(spots) < count:
            return None
        typed, changes = list(word), []
        for i in self.rng.sample(spots, count):
            typed[i] = self.rng.choice(NEIGHBORS[word[i]])
            changes.append((i, typed[i], word[i]))
        text = "".join(typed)
        offsets = self.jitter(text)
        for change in changes:
            self.slip(offsets, *change)
        return text, offsets

    def transpose(self, word):
        spots = [i for i in range(len(word) - 1) if word[i] != word[i + 1]]
        if not spots:
            return None
        i = self.rng.choice(spots)
        text = word[:i] + word[i + 1] + word[i] + word[i + 2:]
        return text, self.jitter(text)

    def omit(self, word):
        i = self.rng.randrange(1, len(word))
        text = word[:i] + word[i + 1:]
        return text, self.jitter(text)

    def insert(self, word):
        i = self.rng.randrange(1, len(word) + 1)
        base = word[i - 1]
        if base not in NEIGHBORS:
            return None
        extra = self.rng.choice(NEIGHBORS[base])
        text = word[:i] + extra + word[i:]
        offsets = self.jitter(text)
        self.slip(offsets, i, extra, base)
        return text, offsets

    def double(self, word):
        i = self.rng.randrange(len(word))
        text = word[:i] + word[i] + word[i:]
        return text, self.jitter(text)

    def cases(self, per_typo=60, per_keep=80):
        cases = []

        def add(category, previous, typed, expected, offsets=None):
            cases.append({"id": f"{category}-{len(cases)}", "category": category, "previous": previous,
                          "typed": typed, "expected": expected,
                          "offsets": offsets or self.jitter(typed)})

        def typos(category, make, pool, minimum, count):
            made = 0
            while made < count:
                word = self.rng.choice(pool)
                if len(word) < minimum:
                    continue
                result = make(word)
                if result is None:
                    continue
                typed, offsets = result
                # a typo that gives another word cannot be told apart without context
                if typed in self.valid:
                    continue
                add(category, "", typed, word, offsets)
                made += 1

        for name, make, minimum in (("sub1", self.sub, 4), ("sub2", lambda w: self.sub(w, 2), 7),
                                    ("transpose", self.transpose, 4), ("omit", self.omit, 5),
                                    ("insert", self.insert, 4), ("double", self.double, 4)):
            typos(f"{name}.common", make, self.common, minimum, per_typo)
            typos(f"{name}.medium", make, self.medium, minimum, per_typo // 2)
        for name, make in (("sub1", self.sub), ("transpose", self.transpose)):
            typos(f"short.{name}", make, [w for w in self.common[:600] if len(w) == 3], 3, per_typo // 2)

        # typos after a word the dictionary knows to come before the intended one
        pairs = [(first, second) for first, followers in sorted(self.bigrams.items()) for second in followers
                 if re.fullmatch(r"[a-z]{4,}", second) and re.fullmatch(r"[A-Za-z]+", first)]
        made = 0
        while made < per_typo:
            first, second = self.rng.choice(pairs)
            make = self.rng.choice((self.sub, self.transpose, self.omit, self.insert))
            result = make(second)
            if result and result[0] not in self.valid:
                add("context", first, result[0], second, result[1])
                made += 1

        # space missed, or the key above it hit instead
        for category, joiner in (("space.missing", ""), ("space.hit_letter", None)):
            for _ in range(per_typo // 2):
                first, second = self.rng.choice(self.common[:800]), self.rng.choice(self.common[:800])
                between = self.rng.choice("cvbnm") if joiner is None else joiner
                text = first + between + second
                if text in self.valid:
                    continue
                offsets = self.jitter(text)
                if between:
                    offsets[len(first)] = (self.rng.gauss(0, 0.15), self.rng.uniform(0.3, 0.45))
                add(category, "", text, f"{first} {second}", offsets)

        # correctly typed words must stay
        for category, pool in (("keep.common", self.common), ("keep.medium", self.medium), ("keep.rare", self.rare)):
            for word in self.rng.sample(pool, per_keep):
                add(category, "", word, word)
        return cases


def slovak_cases(generator, per_typo=60, per_keep=80):
    """typos and correct words in Slovak, for the second language of the multilingual setup"""
    ranked, _, _ = load_wordlist("sk", SLOVAK_URL)
    everything = {w.lower() for w, _ in ranked} | generator.valid
    # the Slovak list also has most English words: leave those out, they test nothing Slovak
    own = [w for w, _ in ranked if w.islower() and w.isalpha() and w not in generator.valid]
    plain = [w for w in own if w.isascii()]
    cases = []

    def add(category, typed, expected):
        cases.append({"id": f"{category}-{len(cases)}", "category": category, "previous": "", "typed": typed,
                      "expected": expected, "offsets": offsets or generator.jitter(typed)})

    for name, make, minimum in (("sub1", generator.sub, 4), ("transpose", generator.transpose, 4),
                                ("omit", generator.omit, 5), ("double", generator.double, 4)):
        made = 0
        while made < per_typo:
            word = generator.rng.choice(plain[:3000])
            result = make(word) if len(word) >= minimum else None
            if result and result[0] not in everything:
                offsets = result[1]
                add(f"{name}.slovak", result[0], word)
                made += 1
    offsets = None
    # typed without accents, like most people do
    accented = [(unicodedata.normalize("NFD", w).encode("ascii", "ignore").decode(), w)
                for w in own[:60000] if not w.isascii()]
    accented = [(bare, w) for bare, w in accented if len(bare) == len(w) >= 4 and bare not in everything]
    for bare, word in generator.rng.sample(accented, min(per_typo, len(accented))):
        add("accents.slovak", bare, word)
    for _ in range(per_typo // 2):
        first, second = generator.rng.choice(plain[:600]), generator.rng.choice(plain[:600])
        if first + second not in everything:
            add("space.slovak", first + second, f"{first} {second}")
    for word in generator.rng.sample(plain[:20000], per_keep):
        add("keep.slovak", word, word)
    return cases


def fixed_cases(generator):
    """hand written cases from fixed_cases.tsv: category, previous words, typed, expected"""
    cases = []
    for number, line in enumerate((HERE / "fixed_cases.tsv").read_text(encoding="utf-8").splitlines()):
        if not line.strip() or line.startswith("#"):
            continue
        category, previous, typed, expected = line.split("\t")
        cases.append({"id": f"{category}-f{number}", "category": category, "previous": previous,
                      "typed": typed, "expected": expected, "offsets": generator.jitter(typed)})
    return cases


def adb(serial, *args, check=True):
    return subprocess.run(["adb", "-s", serial, *args], capture_output=True, text=True, check=check).stdout


def replay(serial, cases, threshold, history=""):
    """returns {id: (typed, committed, candidates)} and the header written by the app"""
    with tempfile.TemporaryDirectory() as tmp:
        source = Path(tmp) / "bench_in.tsv"
        source.write_text("".join(
            "\t".join((c["id"], c["previous"], c["typed"],
                       ",".join(f"{x:.3f}:{y:.3f}" for x, y in c["offsets"]))) + "\n" for c in cases),
            encoding="utf-8")
        adb(serial, "shell", "mkdir", "-p", REMOTE)
        adb(serial, "push", str(source), f"{REMOTE}/bench_in.tsv")
        adb(serial, "shell", "rm", "-f", f"{REMOTE}/bench_out.tsv")
        extra = ["--es", "threshold", str(threshold)] if threshold is not None else []
        if history:
            if not re.fullmatch(r"[\w ]+", history):
                sys.exit("history: words and spaces only")
            extra += ["--es", "history", f"'{history}'"]
        adb(serial, "shell", "am", "broadcast", "-n", RECEIVER, *extra)
        deadline = time.time() + 600
        while "bench_out.tsv" not in adb(serial, "shell", "ls", REMOTE, check=False):
            if time.time() > deadline:
                sys.exit("no result: is the debug app the active keyboard? check logcat -s AutocorrectBench")
            time.sleep(1)
        target = Path(tmp) / "bench_out.tsv"
        adb(serial, "pull", f"{REMOTE}/bench_out.tsv", str(target))
        lines = target.read_text(encoding="utf-8").split("\n")
    if lines[0].startswith("#error"):
        sys.exit(f"app: {lines[0]}")
    if "#done" not in lines:
        sys.exit("incomplete result")
    results = {}
    for line in lines[1:]:
        if line and not line.startswith("#"):
            identifier, typed, committed, candidates = line.split("\t")
            results[identifier] = (typed, committed, [c.rsplit("~", 4) for c in candidates.split("|")])
    timing = next((f"\tmsPerKey={line.split(chr(9))[1]}" for line in lines if line.startswith("#time")), "")
    return results, lines[0] + timing


def score(case, typed, committed, candidates):
    """outcome, and for a missed typo where the pipeline lost the expected word"""
    expected = case["expected"]
    if case["category"].startswith("keep"):
        return ("ok", "") if committed == typed else ("false_correction", "")
    if committed == expected:
        return "ok", ""
    others = [c[0] for c in candidates if c[0] != typed]
    if others and others[0] == expected:
        stage = "not_committed"  # ranked first, but the auto-correct decision said no
    elif expected in others:
        stage = "ranked_low"
    else:
        stage = "not_suggested"
    return ("missed" if committed == typed else "wrong"), stage


def summarize(rows):
    table = defaultdict(Counter)
    for row in rows:
        group = row["category"].split(".")[0]
        for key in (row["category"], "TOTAL keep" if group == "keep" else "TOTAL typo"):
            table[key][row["outcome"]] += 1
            if row["stage"]:
                table[key][row["stage"]] += 1
            if row["top3"]:
                table[key]["top3"] += 1
            table[key]["n"] += 1
    return table


def print_summary(table):
    print(f"{'category':22}{'n':>5}{'ok%':>7}{'top3%':>7}{'missed':>7}{'wrong':>6}{'false':>6}"
          f"{'no_sugg':>8}{'low':>5}{'gated':>6}")
    for name in sorted(table, key=lambda k: (k.startswith("TOTAL"), k)):
        c = table[name]
        top3 = f"{100 * c['top3'] / c['n']:7.1f}" if not name.endswith("keep") and not name.startswith("keep") else " " * 7
        print(f"{name:22}{c['n']:5}{100 * c['ok'] / c['n']:7.1f}{top3}{c['missed']:7}{c['wrong']:6}"
              f"{c['false_correction']:6}{c['not_suggested']:8}{c['ranked_low']:5}{c['not_committed']:6}")


def git_state():
    def git(*args):
        return subprocess.run(["git", "-C", str(HERE), *args], capture_output=True, text=True).stdout.strip()
    return git("rev-parse", "--short", "HEAD") + ("+changes" if git("status", "--porcelain", "--", "../../app") else "")


def next_seed():
    seeds = [json.loads(p.read_text())["seed"] for p in OUT.glob("*.json")]
    return max(seeds, default=1000) + 1


def run(args):
    seed = args.seed if args.seed is not None else next_seed()
    generator = Generator(seed)
    suites = {"fixed": lambda: fixed_cases(generator), "generated": generator.cases,
              "slovak": lambda: slovak_cases(generator)}
    cases = suites[args.suite]()
    results, header = replay(args.serial, cases, args.threshold, args.history)
    profile = (f"locales={args.locales}", *PROFILE)
    missing = [setting for setting in profile if setting not in header.split("\t")]
    if missing and not args.any_profile:
        sys.exit(f"keyboard settings differ from the benchmark profile, expected {missing}: {header}")
    rows = []
    for case in cases:
        typed, committed, candidates = results[case["id"]]
        outcome, stage = score(case, typed, committed, candidates)
        others = [c[0] for c in candidates if c[0] != typed]
        rows.append({**{k: case[k] for k in ("id", "category", "previous", "expected")}, "typed": typed,
                     "committed": committed, "outcome": outcome, "stage": stage,
                     "top3": case["expected"] in others[:3], "candidates": candidates})
    OUT.mkdir(exist_ok=True)
    label = args.label or f"{args.suite}-s{seed}"
    (OUT / f"{label}.json").write_text(json.dumps(
        {"suite": args.suite, "seed": seed, "code": git_state(), "wordlist": generator.digest,
         "history": args.history,
         "device": header, "rows": rows}, ensure_ascii=False, indent=0))
    print(f"{label}: suite={args.suite} seed={seed} code={git_state()}\n{header}")
    print_summary(summarize(rows))
    print(f"saved {OUT / label}.json")


def load(label):
    path = Path(label) if label.endswith(".json") else OUT / f"{label}.json"
    return json.loads(path.read_text())


def compare(args):
    before, after = load(args.before), load(args.after)
    if (before["suite"], before["seed"], before["wordlist"]) != (after["suite"], after["seed"], after["wordlist"]):
        sys.exit("the runs used different cases")
    old = {r["id"]: r for r in before["rows"]}
    worse, better = [], []
    for row in after["rows"]:
        previous = old[row["id"]]
        pair = (previous["outcome"], row["outcome"])
        if pair[0] == pair[1]:
            continue
        # leaving a typo is less harmful than replacing it with another word
        rank = {"ok": 0, "missed": 1, "wrong": 2, "false_correction": 2}
        (worse if rank[pair[1]] > rank[pair[0]] else better).append((previous, row))
    print(f"{before['code']} -> {after['code']}: {len(better)} better, {len(worse)} worse")
    for title, changes in (("WORSE", worse), ("BETTER", better)):
        for previous, row in changes[: args.limit]:
            print(f"{title:6} {row['category']:18} [{row['previous']}] {row['typed']} (want {row['expected']}): "
                  f"{previous['committed']} -> {row['committed']}")


def show(args):
    rows = [r for r in load(args.run)["rows"] if r["outcome"] != "ok"
            and re.search(args.category, r["category"]) and (not args.stage or r["stage"] == args.stage)
            and (not args.outcome or r["outcome"] == args.outcome)]
    print(f"{len(rows)} failures")
    for r in rows[: args.limit]:
        candidates = "  ".join(f"{w}/{d}/{s}/{int(k) & 0xff}/{float(n):.2f}" for w, d, s, k, n in r["candidates"][:4])
        print(f"{r['category']:18} [{r['previous']}] {r['typed']} want {r['expected']} got {r['committed']} "
              f"{r['stage']} :: {candidates}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    p = commands.add_parser("run", help="generate cases, replay them in the app, save and summarize the result")
    p.add_argument("--suite", choices=("generated", "fixed", "slovak"), default="generated")
    p.add_argument("--locales", default="en_US", help="languages the keyboard must be set to, e.g. en_US,sk")
    p.add_argument("--history", default="", help="words committed before the cases, to set language confidence")
    p.add_argument("--seed", type=int, help="default: one higher than any saved run, so the cases are new")
    p.add_argument("--threshold", type=float, help="auto-correction threshold, default 0.067 (the app's default)")
    p.add_argument("--serial", default=DEFAULT_SERIAL)
    p.add_argument("--label")
    p.add_argument("--any-profile", action="store_true", help="run with other languages or settings than the profile")
    p.set_defaults(func=run)
    p = commands.add_parser("compare", help="cases that changed between two runs of the same suite and seed")
    p.add_argument("before")
    p.add_argument("after")
    p.add_argument("--limit", type=int, default=30)
    p.set_defaults(func=compare)
    p = commands.add_parser("show", help="failures of a run: word/dictionary/score/kind/normalized score")
    p.add_argument("run")
    p.add_argument("--category", default="")
    p.add_argument("--stage", choices=("not_suggested", "ranked_low", "not_committed"))
    p.add_argument("--outcome", choices=("missed", "wrong", "false_correction"))
    p.add_argument("--limit", type=int, default=20)
    p.set_defaults(func=show)
    args = parser.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
