# test/jdbc2/DatabaseMetaDataCacheTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/DatabaseMetaDataCacheTests.scala
Verdict: S3
Coverage: original 3 test cases, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `TestLogHandler` inlined as a local inner class (marked: `/** Inline port of TestLogHandler. */`); implementation is structurally identical to `org.postgresql.util.TestLogHandler` — same `ConcurrentLinkedQueue`, same `publish`/`flush`/`close` overrides, same `getRecordsMatching` logic.
- JUnit 5 `@BeforeEach`/`@AfterEach` lifecycle replaced by munit `FunFixture`; setup and teardown actions (open connection, attach log handler at `Level.ALL`; close connection, remove handler, restore level) are identical.
- `assertEquals(expected, actual)` JUnit argument order flipped to munit's `assertEquals(obtained, expected)` convention throughout; assertion semantics unchanged.
