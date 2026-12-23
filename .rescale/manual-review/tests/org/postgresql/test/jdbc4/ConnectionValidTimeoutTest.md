# test/jdbc4/ConnectionValidTimeoutTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ConnectionValidTimeoutTests.scala
Verdict: S1
Coverage: original 1 test method (parameterized, 4 cases), port 4 generated tests; missing: none

## Findings

- [S1] class-level `@DisabledIfServerVersionBelow("9.4")` annotation absent in port: The original guards the entire
  test class against PostgreSQL servers older than 9.4. The port has no equivalent guard and no comment explaining the
  omission. Impact: tests will run against servers < 9.4 that may not support `isValid` semantics tested here, producing
  misleading results (unexpected pass or confusing failure). Marked: no.

- [S2] `TestUtil.setTestUrlProperty(props, PGProperty.PG_HOST, "localhost")` / `PGProperty.PG_PORT` replaced by direct
  `PGProperty.PG_HOST.set(props, "localhost")` / `PGProperty.PG_PORT.set(...)`: These are different APIs — the original
  routes property assignment through a TestUtil helper (which may apply URL-aware normalization), while the port writes
  to the Properties map directly. No comment explaining the change. Impact: likely equivalent in practice since
  PGProperty.set uses the same property key, but the helper contract is bypassed silently. Marked: no.

- [S2] `TestUtil.openDB(props)` replaced by `TestUtil.openDB("localhost", proxyServer.getServerPort(), props)`: The
  port uses a different overload that takes explicit host/port in addition to props. The original relies on props alone
  (which already contain the host/port set above). No comment explaining the change. Impact: likely equivalent in this
  context, but it is an unmarked deviation from the original call signature. Marked: no.

- [S2] Assertion failure messages dropped on three of four assertions: Original `assertTrue(..., "Connection through
  proxy should be valid")`, `assertTrue(..., "Connection through proxy should still be valid")`, and
  `assertFalse(result, "Broken connection should not be valid")` all carry descriptive messages; the port's
  corresponding `assert(...)` calls carry none. Impact: test logic is unchanged, but failures are harder to diagnose.
  Marked: no.

## Accepted adaptations

- JUnit 5 `@ParameterizedTest` + `@MethodSource("data")` replaced by munit `for … do test(…)` loop — idiomatic
  munit equivalent, semantically identical (4 test cases, same parameter values).
- `@Timeout(30)` replaced by `override val munitTimeout = Duration(30, "s")` — correct munit timeout mechanism.
- try-with-resources (`StrangeProxyServer`, `Connection`) replaced by try/finally — functionally equivalent resource
  management.
