# test/util/ObjectFactoryTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/ObjectFactoryTests.scala
Verdict: S3
Coverage: original 5 test methods, port 5; missing: none

## Findings

- [S3] `assertAll` stand-in (line 31–41) vs JUnit's `assertAll`: munit has no `assertAll` equivalent, so the port runs every check but throws only the first failure (others suppressed), whereas JUnit's `assertAll` reports all failures together as `MultipleFailuresError`. The catch block therefore catches `Throwable` instead of `MultipleFailuresError`. Diagnostic completeness is reduced on failure, but the test still fails whenever any check fails — no assertion is removed or neutered. Impact: weaker failure diagnostics only. Marked: yes (comment on lines 29–30, 65).
- [S3] `BadObject` extends `PGobject` (line 113) vs plain `Object` in Java: Scala Native's reflective-instantiation registry only knows classes annotated with `@EnableReflectiveInstantiation` or their subclasses. A plain class would cause `ClassNotFoundException` instead of `ClassCastException`, breaking the `ex.getCause()` assertion. Extending `PGobject` (which the driver annotates, and which is not a `SocketFactory`/`SSLSocketFactory`/etc.) registers `BadObject` without changing any of the test's pass/fail conditions. Impact: none on test semantics. Marked: yes (detailed comment lines 104–111).
- [S3] `propsFixture` (line 26) vs JUnit's per-test class instantiation: JUnit creates a new test-class instance per test, so the `props` field starts empty each time. munit reuses the class instance, so a `FunFixture` is used to supply a fresh `Properties` to each test. The helper `testInvalidInstantiation` gains a `props` parameter accordingly. Impact: none — each test receives an empty `Properties`. Marked: yes (comment line 25).
- [S3] `intercept[ClassCastException]` (line 59) vs `assertThrows(ClassCastException.class, …, clue)`: munit's `intercept` does not accept a failure message/clue. The assertion itself is unchanged (a `ClassCastException` must be thrown when `ex.getCause()` is rethrown). Impact: weaker failure diagnostic (no custom clue text). Marked: yes (comment lines 56–57).
- [S3] `assertEquals(ex.getSQLState(), expectedSqlState.getState(), …)` (line 55) vs JUnit's `assertEquals(expected, actual, message)`: munit's `assertEquals(obtained, expected, clue)` swaps parameter roles. Both call sites verify the same equality; only the error-message labels ("expected"/"obtained") differ on failure. Impact: none on pass/fail. Marked: no, but this is a universal JUnit→munit idiom difference with no observable behavioral change.

## Accepted adaptations

- `propsFixture` for per-test `Properties` isolation (JUnit new-instance-per-test → munit fixture).
- `assertAll` reimplemented locally to run all checks before throwing (munit has no `assertAll`).
- `BadObject extends PGobject` for Scala Native reflective-instantiation registry visibility.
- `intercept[ClassCastException]` replacing `assertThrows` with no clue argument (munit API).
- `assertEquals` argument order follows munit convention (`obtained, expected`).
