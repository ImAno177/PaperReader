---
name: bench
description: Measure a change's speed or allocation gain, base against head, with a throwaway JVM probe or the UI macrobenchmarks. Use for "benchmark this", "how much faster", or "estimate the gain".
---

# Bench

Vet every number with `cstack:benchmark-checklist`. The committed harnesses are in the
[manual checks](../../../docs/TESTING.md#manual-checks).

For `logic` code that no harness covers, write a scratch probe:

1. Put one test class under `logic/src/test/kotlin/dev/paperreader/logic/scratchprobe/`. It warms up, then prints the median time,
   allocated bytes from `com.sun.management.ThreadMXBean`, and a hash of the output.
2. Run the same file at base and head, three times each, with
   `./gradlew :logic:testDebugUnitTest --rerun --tests "dev.paperreader.logic.scratchprobe.*" -i`.
3. The hashes must match. If they differ, the change altered behavior.
4. Delete the probe. Never commit it.

Report base, head, and ratio per case, with input size, runs, spread, and both SHAs. Do not turn a micro-benchmark into a
user-visible claim without a UI measurement.
