# test/jdbc2/IntervalTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/IntervalTests.scala
Verdict: S2
Coverage: original 19 test methods (23 cases counting 5 parameterized), port 23 test cases; missing: none

## Findings
- [S2] Class-level `@Isolated("Uses Locale.setDefault")` annotation absent in port vs `@Isolated` on `IntervalTest`: the annotation prevents concurrent execution with other test classes when `getValueForSmallValueWithCommaAsDecimalSeparatorInDefaultLocale` mutates `Locale.getDefault()`. The Scala port has no equivalent guard and no comment explaining why it was dropped. In practice Scala Native / MUnit runs suites sequentially, making the omission harmless at present, but the divergence is unmarked. Impact: potential locale-state bleed if test execution model ever becomes concurrent. Marked: no

## Accepted adaptations
- Tables (`testinterval`, `testdate`) managed per-test with try/finally inside each `conn.test` block rather than via shared `@BeforeEach`/`@AfterEach`; functionally equivalent and idiomatic for the port's BaseTest DSL.
- `@ParameterizedTest` / `@ValueSource` for `edgeCaseSecondsTest` expanded into five separate `test(s"edgeCaseSecondsTest($seconds)")` entries; same values covered.
- `assertEquals(expected, actual)` JUnit 5 argument order universally swapped to `assertEquals(obtained, expected)` MUnit order throughout; semantics identical, only failure-message labels differ.
- `assertNotNull(x)` replaced by `assertNotEquals(x, null)`; equivalent.
- `private static` helpers (`makeDate`, `getStartCalendar`, `assertIntervalGetValue`, `assertPGIntervalSeconds`) become ordinary `private def`; no semantic change.
- `pstmt.setObject(2, 2)` becomes `pstmt.setObject(2, 2: Integer)` to satisfy Scala's explicit boxing; equivalent.
