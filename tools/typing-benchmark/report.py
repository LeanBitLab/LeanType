"""Summarize seeded replay TSV files produced by TypingReplay."""
import math
import statistics
import sys
from collections import defaultdict


def summarize(rows):
    errors = [r for r in rows if r[3] != r[4]]
    good = len(rows) - len(errors)
    wrong = sum(r[3] != r[5] for r in rows)
    fixed = sum(r[3] == r[5] for r in errors)
    false = wrong - len(errors) + fixed
    bad = sum(r[5] not in r[3:5] for r in errors)
    top = [sum(r[3] in r[8][:k] for r in errors) for k in (1, 3, 18)]
    latency = sorted(int(r[6]) / 1e6 for r in rows)
    def rate(a, b):
        return f"{a*100/b:.2f}" if b else "-"
    return [len(rows), rate(wrong, len(rows)), rate(fixed, len(errors)), bad,
            f"{false}/{good}", *(rate(v, len(errors)) for v in top),
            *(round(latency[math.ceil(k*len(rows))-1], 3) for k in (.50, .95, .99)),
            round(statistics.mean(int(r[7]) for r in rows))]


def read(path):
    rows = []
    with open(path) as stream:
        for line in stream:
            row = line.rstrip("\n").split("\t")
            row[8] = [item.rsplit(":", 1)[0] for item in row[8].split("|") if item]
            rows.append(row)
    return rows


def control(row):
    return row[0] in ("example", "case", "protect", "validContext", "title", "foreign")


def report(path):
    rows = read(path)
    groups = defaultdict(list)
    for row in rows:
        groups[row[0]].append(row)
        if control(row):
            continue
        groups["corpus"].append(row)
        groups["len<=3" if len(row[3]) <= 3 else "len4-7" if len(row[3]) <= 7 else "len8+"].append(row)
        groups["mode-" + row[1]].append(row)
    print(path, "N WER% recall% wrong_changes false/clean top1% top3% present% p50 p95 p99 mean_bytes")
    for name in sorted(groups):
        print(name, *summarize(groups[name]))
    return [r[:5] for r in rows]


if __name__ == "__main__":
    first = report(sys.argv[1])
    for filename in sys.argv[2:]:
        assert report(filename) == first, "unpaired trials"
