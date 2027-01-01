"""Compare paired outcomes, resampling entire target words to keep their errors together."""
import random
import sys
from collections import Counter, defaultdict

from report import control, read

before, after, dev = map(read, sys.argv[1:])
assert [row[:5] for row in before] == [row[:5] for row in after], "unpaired trials"
groups = defaultdict(list)
for a, b in zip(before, after):
    if not control(a):
        groups[a[3]].append(int(a[3] != a[5]) - int(b[3] != b[5]))
assert set(groups).isdisjoint(r[3] for r in dev if not control(r)), "overlapping development targets"
counts = Counter(i for group in groups.values() for i in group)
print(len(groups), "held-out targets,", counts[1], "fixed,", counts[-1], "regressed,", counts[0], "same correctness")
rng = random.Random(20261226)
values = [(sum(group), len(group)) for group in groups.values()]
boot = []
for _ in range(3000):
    delta, n = zip(*rng.choices(values, k=len(values)))
    boot.append(sum(delta) / sum(n))
boot.sort()
print("95% bootstrap interval for absolute WER gain in percentage points:",
      round(100 * boot[75], 2), round(100 * boot[2924], 2))
