# test/jdbc3/GeneratedKeysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/GeneratedKeysTests.scala
Verdict: OK
Coverage: original 19 test methods, port 19; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@ParameterizedClass` / `@MethodSource("data")` replaced by MUnit `for params <- allParams do ... genkeysFixture(params).test(...)` loop — identical parameter matrix (ReturningInQuery x BinaryMode).
- `BinaryMode.values()` stream replaced by explicit `List(BinaryMode.Regular, BinaryMode.Force)` — same two values, no behaviour change.
- JUnit `assertEquals(expected, actual)` argument order flipped to MUnit `assertEquals(obtained, expected)` throughout — semantically identical.
- Early-return inside catch blocks (`return; // just as expected`) replaced by an `expectedException` flag — idiomatic Scala (no non-local return in closures); logic is equivalent.
- Java `switch` with `default: fail("Unexpected test kind: ...")` in `assertCB1`/`assertCB2` replaced by exhaustive Scala `match` covering all 4 enum cases — the Scala compiler enforces exhaustiveness, so the safety net is at least as strong.
- `assertNotNull(rs, msg)` → `assert(rs != null, msg)` and `assertTrue`/`assertFalse` → `assert`/`assert(!...)` — framework idioms, same semantics.
- `assumeTrue(...)` (JUnit Assumptions) → `assume(...)` (MUnit) — identical skip-on-false contract.
- Private helper methods (`assert1a2`, `assertCB1`, `assertCB2`, `prepareSelect`) now take `riq` and `returningClause` as explicit parameters instead of reading instance fields — necessary because tests are closures; no logic change.
