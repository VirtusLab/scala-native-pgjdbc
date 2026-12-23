# test/core/QueryExecutorTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/QueryExecutorTests.scala
Verdict: OK
Coverage: original 1 test case, port 1; missing: none

## Findings
None.

## Accepted adaptations
- `assertBinaryForReceive`/`assertBinaryForSend` inherited from `BaseTest4` are redefined locally with an explicit `con: Connection` parameter (JUnit instance state -> munit fixture parameter); logic is identical to `BaseTest4` originals.
- munit `assertEquals(obtained, expected, clue)` argument order is the inverse of JUnit 5 `assertEquals(expected, actual, message)`; functionally equivalent (symmetric equality check), only affects failure message phrasing.
- `Supplier<String>` lazy message -> plain `String` eager message; no test-correctness impact.
- `for (int oid : oidsReceive)` -> `while (iter.hasNext())` explicit iterator; equivalent iteration.
- Port wraps `getBinaryReceiveOids()`/`getBinarySendOids()` in `new java.util.HashSet(...)` for an explicit snapshot copy; Java comment says "make a copy of them" but only stores the reference — the port's copy is at least as correct and may be more defensive if the method returns the internal set directly.
- `@SuppressWarnings("deprecation")` dropped; no Scala equivalent needed.
