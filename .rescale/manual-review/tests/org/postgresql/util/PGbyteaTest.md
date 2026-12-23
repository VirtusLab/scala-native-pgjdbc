# test/java/org/postgresql/util/PGbyteaTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PGbyteaTests.scala
Verdict: S2
Coverage: original 2 test cases, port 2; missing: none

## Findings
- [S2] `assert(java.util.Arrays.equals(decoded, data))` vs `assertArrayEquals(data, decoded)` (hexDecode_lower, hexDecode_upper): The port replaces JUnit's `assertArrayEquals` with a plain boolean `assert`. The equality check is correct (`Arrays.equals` is symmetric), but on failure `assert(boolean)` produces no diff of actual vs expected bytes, making test failures harder to diagnose. Argument order is also reversed (decoded, data) vs (data, decoded), which does not matter for `equals` but diverges from the JUnit convention of (expected, actual). No test is neutered — both tests still fail when the arrays differ — but diagnostic quality is reduced. Marked: no

## Accepted adaptations
- JUnit `@Test` -> munit `test("…")` structure change.
- `static final` byte array constants become instance `val` fields — idiomatic Scala, no behavioral difference.
- `for (int i = 0; i < data.length; i++)` loop rewritten as `for i <- data.indices do` — identical semantics.
