# test/hostchooser/MultiHostsConnectionTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/MultiHostsConnectionTests.scala
Verdict: S3
Coverage: original 13 test cases, port 13; missing: none

## Findings

- [S3] `HostStatusTrackerAccess.hostStatusMap()` vs reflection (`getDeclaredField("hostStatusMap").setAccessible(true).get(null)`): Scala Native has no runtime reflection, so a dedicated accessor replaces the reflective field read. Impact: none; semantics identical. Marked: yes (comment at lines 50–51).

- [S3] `sortedList` comparison vs `assertEquals(new HashSet<>(asList(...)), connectedHosts)` in all load-balancing tests: `HashSet.containsAll` (and therefore `HashSet.equals`) throws `UndefinedBehaviorError` in Scala Native 0.5.12's javalib for non-empty arguments, so set equality is checked by sorting both sides and comparing as lists. Impact: equivalent correctness check, different failure message. Marked: yes (comment at lines 107–112).

- [S3] `override val munitTimeout = Duration(120, "s")` added (no timeout in JUnit original): munit's default 30 s timeout is too short for the load-balancing tests (up to 20 reconnects, some to the unreachable fake1). Impact: none; extends the window to what the tests actually need. Marked: yes (comment at line 36–38).

- [S3] `while` loop + `done` flag replaces `for`-with-`break` in all load-balancing tests: Scala has no labeled `break`; the equivalent while loop is the standard idiom. Logic is identical. Marked: no (plain idiom mapping, no comment needed).

- [S3] `assert(hostStatusMap.get(spec) == null)` replaces `assertNull(hostStatusMap.get(spec))`: munit idiom for a null check; semantically identical. Marked: no (plain idiom mapping).

## Accepted adaptations

- Reflection access to `GlobalHostStatusTracker.hostStatusMap` replaced by `HostStatusTrackerAccess.hostStatusMap()` (Scala Native has no `setAccessible` reflection).
- `HashSet` equality replaced by sorted-list equality due to javalib 0.5.12 `HashSet.containsAll` bug (TODO comment to revert when fixed upstream).
- `munitTimeout` raised to 120 s to cover load-balancing loops that pgjdbc's JUnit ran without any per-test timeout.
- `assertEquals` argument order flipped throughout to match munit's `(obtained, expected)` convention vs JUnit's `(expected, actual)`; semantics unchanged.
- `isMaster` string comparison uses `==` (Scala value equality on `String`) instead of `.equals()`; equivalent for non-null, same behavior for null.
