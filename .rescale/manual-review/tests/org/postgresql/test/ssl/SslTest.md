# test/ssl/SslTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SslTests.scala
Verdict: S2
Coverage: original 1 parameterized test method (`run`), port 1 dynamically-generated test body per `SslTestParams`; missing: none (all parameter dimensions, helper methods, setup/teardown faithfully ported)

## Findings
- [S2] `SslTests` has no equivalent of `@Execution(ExecutionMode.CONCURRENT)` from the original `@ParameterizedClass` class. The Java class runs all parameterized test instances concurrently (JUnit 5 `CONCURRENT` mode); the port runs each generated `test(...)` sequentially (munit default). No comment in the Scala source explains this divergence. Impact: test suite takes longer on large parameter sets; concurrency edge cases involving simultaneous DB connections are not exercised. Marked: no.

## Accepted adaptations
- `munitIgnore` class-level guard replaces the per-method `TestUtil.assumeSslTestsEnabled()` call; both check the `PG_SSL_TESTS_ENABLED` env var, confirmed by reading `TestUtil.assumeSslTestsEnabled()` in the port.
- `@ParameterizedClass` + constructor-injected parameters → `FunSuite` + `SslTestParams` case class + `lazy val testParams` with dynamic `test(...)` generation: standard JUnit 5 → munit structural change.
- `dataSubset()` absent: it always returned an empty `subList(1,1)` and served only as a debugging aid for running specific iterations; not a real test case and has no equivalent concept in munit.
- `afterAll` wraps DB cleanup in `try/catch case _: Exception => ()` for best-effort teardown; source comment `// best-effort cleanup` marks the divergence from the Java version which propagates cleanup failures.
- `assertEquals` argument order swapped throughout: Java JUnit uses `(expected, actual, message)`, munit uses `(obtained, expected, clue)`; all calls are semantically correct for their respective frameworks.
- `findCause` returns `null.asInstanceOf[T]` instead of Java's `return null`; equivalent under Scala Native's null model.
