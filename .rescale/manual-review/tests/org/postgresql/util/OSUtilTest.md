# util/OSUtilTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/OSUtilTests.scala
Verdict: OK
Coverage: original 1 test method (2 sub-cases: Windows, Linux), port 1 test (2 sub-cases: Windows, Linux); missing: none

## Findings
None.

## Accepted adaptations
- `@StubEnvironmentAndProperties` + `Resources.with(EnvironmentVariables(...), SystemProperties(...)).execute(...)` replaced by `SystemStubs.withEnvironmentAndProperties(env, props) { env => ... }`: system-stubs is a JVM-only library (uses reflection to swap the JDK's environment map) with no Scala Native build; the substitution is documented in OSUtilTests.scala's Scaladoc and in SystemStubs.scala, explaining the design fully.
- `OSUtil.getUserConfigRootDirectory()` replaced by `env.getUserConfigRootDirectory()`: on Native the stubbed environment is threaded through TestEnvironment rather than mutating the process environment; marked in both OSUtilTests.scala and SystemStubs.scala.
- `@Isolated` / per-test isolation handled by sequential suite execution (`Test / parallelExecution := false`), documented in SystemStubs.scala.
- munit `assertEquals(obtained, expected)` argument order is the reverse of JUnit 5's `assertEquals(expected, actual)` — idiomatic for each framework; test semantics (pass/fail outcome) are identical.
