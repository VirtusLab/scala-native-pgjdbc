# test/jdbc4/jdbc41/GetObjectTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/GetObjectTests.scala
Verdict: S1
Coverage: original 42 test cases/helpers, port 42; missing: none (getXml present but ignored, getMoney present but no longer disabled)

## Findings

- [S1] `table1Fixture.test("getMoney")` (Scala line 742) vs `@Disabled @Test void getMoney()` (Java line 779): The original test is explicitly annotated `@Disabled` with the doc comment "The test is ignored as it is locale-dependent." The port acknowledges this in its section comment `// getMoney (disabled — locale-dependent)` but omits `.ignore` from the test method, so the test actually executes. Impact: the test may produce false failures in non-English/non-US-dollar locales, contrary to the original's deliberate decision to disable it. Marked: no (comment notes intent but does not add `.ignore`).

## Accepted adaptations

- `getXml` changed from enabled `@Test` to `"getXml".ignore` with comment "TODO: XML is temporarily unsupported on Scala Native (see TODO.md); re-enable with the XML slice." — marked infrastructure reason, accepted.
- JUnit `@BeforeEach`/`@AfterEach` lifecycle converted to munit `FunFixture`, semantically equivalent.
- `GregorianCalendar.getInstance()` replaced by `Calendar.getInstance()` in timestamp tests — functionally identical on all supported runtimes.
- `assertEquals(expected, actual)` (JUnit) arguments consistently reversed to `assertEquals(obtained, expected)` (munit convention) throughout.
- `assertArrayEquals` replaced by `java.util.Arrays.equals`/`deepEquals` wrapped in `assert` — equivalent correctness check.
- `assertTrue(booleanValue)` for Boolean getObject replaced by `.booleanValue()` inside `assert` — equivalent.
- `assume(...)` used instead of early `return` for version guards (`getSerial`, `getLine`, `getUuid`, `getXml`) — idiomatic munit skip, equivalent semantics.
