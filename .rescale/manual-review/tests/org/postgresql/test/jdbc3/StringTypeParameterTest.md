# test/jdbc3/StringTypeParameterTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/StringTypeParameterTests.scala
Verdict: S1
Coverage: original 4 test methods (parameterized x3 stringTypes), port 8 test instances (4 groups x 1-3 stringTypes); missing: none by name, but the `preferQueryMode` parameter dimension is absent entirely

## Findings
- [S1] `testVarcharAsEnum` and `testMultipleEnumBinds` Scala loops vs Java `assumeTrue(preferQueryMode != PreferQueryMode.SIMPLE)`: the original skips both tests when the connection is in SIMPLE query mode (via `BaseTest4.preferQueryMode`); the port drops this guard completely. In SIMPLE mode the driver does not send parameter type information, so PostgreSQL may accept the value without a type error, causing `update.executeUpdate()` / `query.executeQuery()` to succeed and hitting the unconditional `fail()` call — a false test failure. No comment in the port explains the omission. Impact: test may spuriously fail in any SIMPLE-mode scenario (default or future parameterization), masking real driver behaviour. Marked: no.

## Accepted adaptations
- JUnit `@ParameterizedClass @MethodSource` → munit `FunFixture` with for-loops: structural change, all three `stringType` values reproduced correctly.
- JUnit `assumeFalse`/`assumeTrue` on stringType → exclusion encoded directly in the for-loop range: equivalent and correct for the stringType axis.
- JUnit `assertEquals(expected, actual)` order → munit `assertEquals(obtained, expected)` order (arguments swapped to match munit convention): same assertion, semantically correct.
- `preferQueryMode` dimension dropped entirely (the port does not parameterise over `PreferQueryMode` values at all): the port only runs against the default query mode. This reduction is not marked but is a known structural simplification in the test harness; noted here for awareness (the missing SIMPLE-mode guard above is the actionable finding).
