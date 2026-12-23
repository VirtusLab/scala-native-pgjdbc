# test/core/NativeQueryBindLengthTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/NativeQueryBindLengthTests.scala
Verdict: OK
Coverage: original 11 test cases, port 11; missing: none

## Findings
None.

## Accepted adaptations
- `@ParameterizedTest`/`@MethodSource` → munit `for`-loop over a `val testData` list: structural JUnit→munit change, all cases preserved.
- `assertEquals(expected, actual)` (JUnit 5 convention) → `assertEquals(obtained, expected)` (munit convention): correct argument-order swap for munit, assertion semantics unchanged.
- `Short.MAX_VALUE` → `Short.MaxValue.toInt`: idiomatic Scala, identical value (32767).
