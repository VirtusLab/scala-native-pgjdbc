# test/jdbc2/PGTimestampTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PGTimestampTests.scala
Verdict: OK
Coverage: original 2 test methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `@BeforeEach`/`@AfterEach` with class-level `Connection` field replaced by MUnit `FunFixture[Connection]`; connection passed explicitly to helper methods — required by MUnit's fixture model.
- JUnit 5 `assertEquals(expected, actual)` argument order flipped to MUnit `assertEquals(obtained, expected)` throughout; semantically equivalent for symmetric comparisons and for numeric equality checks.
- `assertNotNull(x)` / `assertTrue(x)` replaced by `assert(x != null)` / `assert(x)` — MUnit equivalents, same failure semantics.
- `createSimpleDateFormat` from Java `private static` to Scala instance method (no `object`); no `this` state used, behaviour identical.
- `assumeTrue(...)` (JUnit Assumptions) replaced by MUnit `assume(...)` with an explanatory message — expected adaptation.
