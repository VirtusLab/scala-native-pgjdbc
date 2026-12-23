# org/postgresql/jdbcurlresolver/PgPassParserTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbcurlresolver/PgPassParserTests.scala
Verdict: S3
Coverage: original 6 test methods, port 6; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `@StubEnvironmentAndProperties` + `Resources.with(new EnvironmentVariables(...), new SystemProperties(...)).execute(...)` replaced by `tests.SystemStubs.withEnvironmentAndProperties(...)` — documented in class-level Scaladoc.
- `PgPassParser.getPassword(...)` replaced by `env.getPassword(...)` (env object injected by SystemStubs) — documented in class-level Scaladoc.
- `getClass().getResource("/pg_service...").getPath()` / `.getFile()` replaced by `tests.SystemStubs.pgjdbcTestResourcePath(...)` returning the filesystem path of the same file in vendor/pgjdbc test resources — Scala Native has no classpath resource loading; documented in class-level Scaladoc.
- `assertEquals(expected, actual)` (JUnit 5 argument order) → `assertEquals(obtained, expected)` (munit argument order); semantics of pass/fail are identical.
- `assertNull(result)` → `assert(result == null)`, `assertNotNull(x)` → `assert(x != null)`: equivalent in both JUnit and munit.
- All test case body logic, assertion values and expected passwords are reproduced verbatim.
