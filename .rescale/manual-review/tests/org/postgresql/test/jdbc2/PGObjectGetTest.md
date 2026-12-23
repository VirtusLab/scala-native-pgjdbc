# test/jdbc2/PGObjectGetTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PGObjectGetTests.scala
Verdict: S2
Coverage: original 3 test methods × 10 data entries × 2 BinaryModes = 60 cases, port same; missing: none

## Findings
- [S2] `testGet` and `getAsString` fixture add `rs.close()` / `ps.close()` calls absent in the original (original relies on `BaseTest4` teardown). No comment explains the addition. No behavioral impact on test outcomes. Marked: no

## Accepted adaptations
- JUnit 5 `@ParameterizedClass` / `@MethodSource` → munit `FunSuite` with nested `for` loops over `BinaryMode.values` × `testDataEntries`: same 60 cases, different registration mechanism.
- `BaseTest4` connection lifecycle (field `con`) → `FunFixture[Connection]` per test: equivalent setup/teardown, expected munit pattern.
- `assertNull(rs.getObject(1), clue)` → `assertEquals(rs.getObject(1), null, clue)`: semantically identical; munit has no standalone `assertNull`.
- Argument order in `assertEquals` swapped from JUnit 5 `(expected, actual, msg)` to munit `(obtained, expected, clue)`: correct for target framework.
- `printObject` null guard: original relies on `String.valueOf(null)` falling through `instanceof` check; Scala port adds explicit `case null => "null"` arm in pattern match — equivalent result.
