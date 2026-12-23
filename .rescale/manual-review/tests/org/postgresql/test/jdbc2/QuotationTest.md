# test/jdbc2/QuotationTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/QuotationTests.scala
Verdict: S1
Coverage: original 2 test methods (`quotedString`, `bindInTheMiddle`), port 2; missing: none (both methods ported, expanded to 2×BinaryMode runs)

## Findings

- [S1] `assert(passed > 0, ...)` (port lines 118, 142) vs no equivalent in original: The original swallows every `SQLException` silently — each parameterized test instance passes regardless of whether the SQL query succeeds, because the catch only catches `SQLException` and the `assertEquals` is not inside its own try/catch. If all cases throw `SQLException` in the original, every parameterized test instance passes. The port adds `assert(passed > 0, s"No test cases passed (errors: $errors)")` after the loop, causing the mega-test to fail if all cases fail with `SQLException`. This is a new post-loop assertion with no counterpart in the original; it tightens test semantics in a way that could produce false negatives if the driver happens to throw `SQLException` for every generated query. Marked: no.

- [S2] Loop-based execution of all test cases inside two mega-tests vs hundreds of independent JUnit parameterized instances: In the original `@ParameterizedClass` / `@MethodSource("data")` approach each `(quoteStyle, expected, expr)` triple runs as an independent test instance; failures in one do not stop others from running and are reported individually. The port collapses all cases into two `for tc <- testData` loops inside a single munit test per method (per BinaryMode). An uncaught assertion error mid-loop aborts the remaining cases. Failure attribution is degraded (the failing expr is in the message, but all subsequent cases are not attempted). This is a structural consequence of munit not supporting parameterized class tests with the same granularity as JUnit 5; no comment marks the aggregation choice. Impact: limited to failure reporting and stopping-early behaviour; per-case assertion logic is equivalent. Marked: no.

## Accepted adaptations

- `String.replaceAll("'", "''")` → `String.replace("'", "''")`: for a literal `'` pattern the two are equivalent; Scala's `replace` uses literal matching, avoiding accidental regex interpretation.
- `boundary`/`continue_` flag instead of `break` to exit the inner `for (int i = 0; i < 3; i++)` loop: the flag correctly guards the `unquoted += garbage` update and the loop exit, preserving the original control flow.
- Explicit `rs.close()` / `ps.close()` calls added in the success path: the original leaks the `ResultSet` and `PreparedStatement` on success; closing them explicitly is a correct Scala Native adaptation (no GC-driven finalization).
- `FunFixture` / `TestUtil.openDB` / `TestUtil.closeDB` replacing `BaseTest4` connection lifecycle: standard munit adaptation.
- `BinaryMode` dimension added (each test runs for both text and binary protocol modes): additive coverage expansion, not a reduction.
- `munitTimeout = 120 s` replacing `@Slow` tag: JUnit 5 `@Slow` has no munit equivalent; timeout guards against infinite hangs instead.
