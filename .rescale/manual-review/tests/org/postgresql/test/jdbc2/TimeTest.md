# test/jdbc2/TimeTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/TimeTests.scala
Verdict: S2
Coverage: original 3 test methods, port 3; missing: none

## Findings

- [S2] `timeTest` line 91 (Scala) vs `timeTest` line 253 (Java): `Time.valueOf("05:01:02")` replaces `Time.valueOf("5:1:2")`. Java's `Time.valueOf` spec requires `hh:mm:ss`; using single-digit fields is technically non-conforming but works on most JDK implementations. The port silently normalises to two-digit form. The two strings represent the same point in time, so the computed `localOffset` and expected result are identical — no observable behavior change. However, there is no comment explaining why the literal was changed. Marked: no.

## Accepted adaptations

- JUnit 5 `@BeforeEach`/`@AfterEach` with per-class connection field replaced by munit `FunFixture[Connection]` — equivalent setup/teardown per test, correct.
- Instance field `testSetTime: Boolean` replaced by a parameter of the same name on the extracted `timeTest(con, testSetTime)` helper — cleaner design, semantically identical.
- `assertNotNull(x)` replaced throughout by `assertNotEquals(x, null)` — munit idiom, functionally equivalent.
- `assertTrue(cond)` / `assertFalse(cond)` replaced by `assert(cond)` / `assert(!cond)` — munit idiom, equivalent.
- `extractMillis` integer literal `100` / `10` widened to `100L` / `10L` to match the `Long` return type explicitly — correct.
- `stmt.close()` and `rs.close()` added at the end of `getTimeZone` (original omitted `stmt.close()`) — harmless improvement, not a divergence.
