# test/java/org/postgresql/jdbcurlresolver/PgServiceConfParserTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbcurlresolver/PgServiceConfParserTests.scala
Verdict: OK
Coverage: original 13 test cases, port 13; missing: none

## Findings
None.

## Accepted adaptations
- `@StubEnvironmentAndProperties` + `Resources.with(new EnvironmentVariables(...), new SystemProperties(...)).execute(lambda)` → `withEnvironmentAndProperties(Seq(...), Seq(...)) { env => ... }`: JVM system-stubs library not available on Scala Native; the port's helper sets/restores the same env vars and system properties. Marked in the class-level ScalaDoc.
- `PgServiceConfParser.getServiceProperties(...)` (static call) → `env.getServiceProperties(...)` (call on the stub environment wrapper): same logic routed through the Native-compatible helper. Marked in the class-level ScalaDoc.
- `getClass().getResource("/pg_service").getPath()` / `.getFile()` → `tests.SystemStubs.pgjdbcTestResourcePath(name)`: Scala Native has no classpath resource loader; the helper resolves the same files from vendor/pgjdbc test resources. The comment notes that `getFile()` and `getPath()` are identical for `file:` URLs. Marked in the class-level ScalaDoc.
- JUnit assertions (`assertNull`, `assertNotNull`, `assertTrue`, `assertEquals(expected, actual)`) → munit `assert(...)` / `assertEquals(obtained, expected)`: argument order flip in `assertEquals` is the munit convention; semantics are identical. Marked implicitly by the framework migration comment.
- `Properties` → `Properties | Null`: Scala explicit nullable union type; guarded by `.nn` before member access. Marked in the class-level ScalaDoc.
- `Properties result;` (uninitialized local) in `pgService61` → `var result: Properties | Null = null`: Scala requires initialisation; `null` default is equivalent. Expected idiom change.
