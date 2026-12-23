# test/java/org/postgresql/core/OidValuesCorrectnessTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/OidValuesCorrectnessTests.scala
Verdict: S3
Coverage: original 1 test method (parameterized, N = number of Oid fields), port equivalent (loop-generated `conn.test` per OID); missing: none

## Findings
- [S3] Reflection-based OID discovery (`Oid.class.getFields()` + `field.getInt(null)`) replaced by compile-time macro `PublicIntConstants.of("org.postgresql.core.Oid")`. Marked with an inline comment (lines 80–82). Impact: functionally equivalent; macro enumerates the same public Int fields at compile time. Marked: yes.

## Accepted adaptations
- `@ParameterizedClass` / `@MethodSource("data")` / `@Test` converted to loop-based `conn.test(...)` calls (munit FunSuite idiom); every parameterized case is preserved.
- Static fields (`oidsToIgnore`, `oidsMinimumVersions`, `oidTypeNames`, `data()`) converted to instance `val`/`def`; semantics identical, statics not needed without JUnit parameterization machinery.
- `assertEquals(resultSet.getInt(1), oidValue, ...)` (JUnit 5: `expected, actual`) correctly transposed to `assertEquals(oidValue, resultSet.getInt(1), ...)` (munit: `obtained, expected`), preserving the same error-message semantics (DB value shown as expected, constant as obtained).
- `assertTrue(cond, () -> msg)` (lazy lambda) → `assert(cond, msg)` (Scala built-in; message parameter is by-name, so evaluation remains lazy). Equivalent.
- `assumeTrue(...)` (JUnit 5) → `assume(...)` (munit). Equivalent skip/assumption mechanism.
