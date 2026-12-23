# test/jdbc2/optional/ConnectionPoolTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ConnectionPoolTests.scala
Verdict: S2
Coverage: original 15 test methods, port 15; missing: none

## Findings

- [S2] `CountClose.clear()` absent in Scala port: The Java `CountClose` inner class has a `clear()` method (`count = errorCount = 0`) that is not present in the Scala `CountClose`. The method is never called by any test in either file, so there is no observable behavioral difference. Not marked.

- [S3] `testStatementProxy`: Java has two catch clauses — `catch (SQLException e)` (expected pass) and `catch (Exception e) { fail(...) }` (wrong exception type, explicit fail message). Scala uses `intercept[SQLException]`, which also fails the test if no exception is thrown or if a non-`SQLException` propagates; only the failure message differs. Semantically equivalent.

- [S3] Outer `catch (SQLException e) { fail(e.getMessage()); }` wrappers present in almost every Java test method are dropped in the Scala port. Letting unexpected `SQLException`s propagate rather than converting them to `fail()` calls is semantically equivalent (the test fails either way) and is the idiomatic munit pattern.

- [S3] `assertNotSame(con, con2)` → `assert(con ne con2)`: both check reference inequality. Equivalent.

- [S3] `testSerializable`: skipped on Scala Native via `assume(!TestUtil.isScalaNative, TestUtil.NoJavaSerialization)`. Marked with inline comment explaining Java object serialization is unavailable on Scala Native.

## Accepted adaptations

- Java object serialization skipped on Native with a comment (`// Scala Native: no Java object serialization, see TestUtil.NoJavaSerialization.`).
- JUnit `@Test` + `fail()`/`assertNotSame()`/`assertTrue()`/`assertFalse()` replaced by munit `dsFixture.test`, `intercept`, `assert`, `ne` — idiomatic and structurally equivalent.
- `tearDown` replaced by munit fixture teardown; also closes `con` and drops `poolingtest` table (the Java base class likely handles this via its own lifecycle hooks).
- Outer `try { ... } catch (SQLException e) { fail(e.getMessage()); }` wrappers dropped — equivalent in munit as uncaught exceptions fail the test directly.
