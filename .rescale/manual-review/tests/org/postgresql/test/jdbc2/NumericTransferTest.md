# test/jdbc2/NumericTransferTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/NumericTransferTests.scala
Verdict: S2
Coverage: original 2 test methods (receive100000, sendReceive100000) × BinaryMode values, port 2 × BinaryMode values; missing: none

## Findings

- [S2] `assert(rs.next())` present in port but absent in original — both `receive100000` and `sendReceive100000` add an explicit `assert(rs.next())` before reading from the ResultSet. The original calls `rs.next()` without asserting its return value; if no row is returned the original would fail via a `SQLException` on the subsequent `rs.getString(1)`, while the port fails via `AssertionError`. Both paths fail the test, but the error type and message differ. Technically an improvement in test clarity, but it is an unmarked divergence. Marked: no.

## Accepted adaptations

- JUnit 5 `@ParameterizedClass` / `@MethodSource("data")` replaced by munit `FunFixture[Connection]` with a for-loop over `BinaryMode.values` — standard JVM→munit structural adaptation.
- `String.format("1%0" + i + "d", 0)` simplified to `"0" * i` appended to `"1"` — mathematically identical (pads with `i` zeros), cleaner in Scala idiom.
- Argument order in `assertEquals` follows munit convention (obtained, expected) rather than JUnit 5 convention (expected, actual) — correct for the target framework.
- `con.createStatement()` / `con.prepareStatement()` resource management kept via try/finally matching original; connection lifecycle delegated to `FunFixture` setup/teardown instead of `BaseTest4`.
