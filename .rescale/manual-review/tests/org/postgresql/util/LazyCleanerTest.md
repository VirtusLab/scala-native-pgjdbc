# org/postgresql/util/LazyCleanerTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/util/LazyCleanerTests.scala
Verdict: S3
Coverage: original 4 test cases, port 4; missing: none

## Findings
- [S3] `assertEquals(Arrays.asList(collected*).toString(), Arrays.asList("LEAK","NO LEAK","LEAK").toString(), …)` vs `assertEquals(Arrays.asList("LEAK","NO LEAK","LEAK").toString(), Arrays.asList(collected).toString(), …)`: JUnit 5 `assertEquals(expected, actual, msg)` has the opposite argument order from munit `assertEquals(obtained, expected, clue)`. The port correctly reverses the arguments to match munit's convention; the assertion still verifies the same values and will still fail when collected does not equal the expected list. Impact: none — same effective assertion. Marked: no (but this is a mechanical JUnit→munit idiom change, not a logic divergence).

## Accepted adaptations
- `phantomCleaner`: objects allocated in a `@noinline` helper `newObjects(3)` instead of inline, because Scala Native's conservative stack scanner keeps objects alive through stale stack slots; comment in source explains this.
- `exceptionsDuringCleanupAreHandled`: objects allocated and registered via `@noinline` helpers `newObjects` and `registerAt` for the same conservative-GC reason; comment in source explains this.
- `phantomCleaner` / `cleanupCompletesAfterManualClean` / `exceptionsDuringCleanupAreHandled`: `assertTrue(x, msg)` → `assert(x, msg)`; `assertThrows(Class, block)` → `intercept[T](block)`; `assertSame(a, b, msg)` → `assert(a eq b, msg)` — all standard JUnit 5 → munit idiom changes preserving semantics.
