# test/jdbc2/GeometricTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/GeometricTests.scala
Verdict: S2
Coverage: original 7 test methods, port 7 test methods (each run for BinaryMode.Regular + BinaryMode.Force = 14 munit cases); missing: none

## Findings

- [S2] `testPGline` — `roundTripToDatabase` boolean removed without comment: Java declares `roundTripToDatabase = TestUtil.haveMinimumServerVersion(con, ServerVersion.v9_4)` and uses it as a secondary guard inside an outer `if` that checks the identical condition, making both inner guards trivially true when reached. Scala drops the redundant variable and runs the no-arg exception check and the round-trip loop unconditionally under the same outer guard. Semantically equivalent but the simplification is unmarked. Impact: none in practice; `roundTripToDatabase` could never be false inside the outer block. Marked: no.

## Accepted adaptations

- JUnit5 `@ParameterizedClass` / `@MethodSource("data")` + constructor → munit `FunFixture` + top-level `for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)` loop; `BinaryMode` enum has exactly the same two cases so coverage is identical.
- `assertTrue(rs.next())` → `assert(rs.next())`.
- `try { … } catch (PSQLException e) { … }` with explicit `fail()` → munit `intercept[PSQLException] { … }`: same assertion, idiomatic munit.
- `assertEquals(obj, rs.getObject(1), clue)` → `assertEquals(rs.getObject(1), obj, clue)`: argument order follows munit convention `(obtained, expected)` vs JUnit5 `(expected, actual)`; equality check is symmetric so test logic is unchanged.
- `(PGobject) obj.clone()` → `obj.clone().asInstanceOf[PGobject]`: Scala cast idiom.
